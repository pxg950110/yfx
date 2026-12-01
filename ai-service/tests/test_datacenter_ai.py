"""Task 3: 全维临床实体抽取、多模态批量导入、本地流式执行器与后台 Worker 循环单元与集成测试。"""

import csv
import io
import json
from pathlib import Path
from unittest.mock import MagicMock, patch

import fitz
import httpx
import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine

from app.config import settings
from app.db import create_session_factory, get_db, init_sqlite_schema
from app.enrichment.batch_importer import MultimodalBatchImporter
from app.enrichment.comprehensive import (
    AnthropicComprehensiveExtractor,
    ComprehensiveClinicalBundle,
    ComprehensiveEnrichmentService,
    RuleBasedClinicalExtractor,
)
from app.enrichment.service import CoreServiceBridge
from app.knowledge.embeddings import LocalHashEmbeddingProvider
from app.knowledge.models import KnowledgeChunk, KnowledgeDocument
from app.main import app
from app.runtime.models import AgentRun
from app.runtime.queue import RunQueueService
from app.runtime.worker import (
    LocalClinicalDemoExecutor,
    RuntimeWorker,
    SubprocessClaudeExecutor,
    parse_stream_json_line,
)


CHINESE_DISCHARGE_SUMMARY = """
患者男性，62岁。因"多饮、多尿5年，双下肢浮肿1个月"于2026-11-20入院。
住院号：ZY2026112901，科室：内分泌科，主治医师：张医生。
入院日期：2026-11-20，出院日期：2026-11-28。
主诉：多饮多尿5年，双下肢浮肿1个月。
出院诊断：
1. 2型糖尿病性肾病 (E11.2)
2. 原发性高血压3级 (I10)
3. 慢性肾脏病3期 (N18.3)
出院用药：
1. 拜唐苹 50mg tid 口服
2. 络活喜 5mg qd 口服
3. 安博维 150mg qd 口服
4. 格华止 0.5g bid 口服
实验室检查：
糖化血红蛋白: 8.4%
空腹血糖: 9.2 mmol/L
eGFR: 42.5 mL/min/1.73m2
UACR: 350 mg/g
血压: 152/94 mmHg
"""

ENGLISH_DISCHARGE_SUMMARY = """
Patient Inpatient No: ZY2026112901, Department: Endocrinology, Doctor: Dr. Zhang.
Admission Date: 2026-11-20, Discharge Date: 2026-11-28.
Diagnoses:
1. Type 2 Diabetes Mellitus with nephropathy (E11.2)
2. Essential Hypertension (I10)
3. Chronic Kidney Disease Stage 3 (N18.3)
Medications:
1. Glucophage (Metformin) 0.5g bid
2. Norvasc (Amlodipine) 5mg qd
Labs:
HbA1c: 8.4%
FBG: 9.2 mmol/L
eGFR: 42.5 mL/min/1.73m2
UACR: 350 mg/g
BP: 152/94 mmHg
"""

SPARSE_CLINICAL_NOTE = """
患者自述偶感乏力，无明显多饮多尿，门诊随访。
"""


# ----------------------------------------------------------------------
# 1. RuleBasedClinicalExtractor 实体抽取与归一化
# ----------------------------------------------------------------------

def test_rule_based_extractor_rich_summary_extracts_all_entities():
    extractor = RuleBasedClinicalExtractor()
    bundle = extractor.extract(CHINESE_DISCHARGE_SUMMARY, disease_code="T2DM")

    assert bundle.confidence >= 0.85
    assert bundle.encounter is not None
    assert bundle.encounter["encounterNo"] == "ZY2026112901"
    assert bundle.encounter["department"] == "内分泌科"
    assert bundle.encounter["attendingDoctor"] == "张医生"
    assert bundle.encounter["encounterType"] == "INPATIENT"
    assert "2026-11-20" in bundle.encounter["visitAt"]

    # 诊断校验
    icd_codes = {d["icd10Code"] for d in bundle.diagnoses}
    assert "E11.2" in icd_codes
    assert "I10" in icd_codes
    assert "N18.3" in icd_codes

    # 药品商品名归一化至通用名
    drug_generic_map = {m["drugName"]: m["genericName"] for m in bundle.medications}
    assert drug_generic_map.get("拜唐苹") == "阿卡波糖"
    assert drug_generic_map.get("络活喜") == "氨氯地平"
    assert drug_generic_map.get("安博维") == "厄贝沙坦"
    assert drug_generic_map.get("格华止") == "二甲双胍"

    # 指标校验
    metric_map = {m["externalCode"]: m["value"] for m in bundle.metrics}
    assert metric_map.get("HbA1c") == 8.4
    assert metric_map.get("fasting_glucose") == 9.2
    assert metric_map.get("eGFR") == 42.5
    assert metric_map.get("UACR") == 350.0
    assert metric_map.get("sbp") == 152.0
    assert metric_map.get("dbp") == 94.0

    # 提交载荷转换格式校验
    payload = bundle.to_commit_payload(
        patient_id=101,
        patient_pseudo_id="PSEUDO-101",
        connector_id=1,
        batch_no="BATCH-001",
    )
    assert payload["patientId"] == 101
    assert payload["patientPseudoId"] == "PSEUDO-101"
    assert payload["connectorId"] == 1
    assert payload["batchNo"] == "BATCH-001"
    assert payload["encounter"]["encounterNo"] == "ZY2026112901"
    assert len(payload["diagnoses"]) >= 3
    assert len(payload["medications"]) >= 4
    assert len(payload["metrics"]) >= 5


def test_rule_based_extractor_sparse_note_yields_low_confidence():
    extractor = RuleBasedClinicalExtractor()
    bundle = extractor.extract(SPARSE_CLINICAL_NOTE, disease_code="T2DM")
    assert bundle.confidence < 0.85


# ----------------------------------------------------------------------
# 2. Anthropic 抽取器与其拒答处理
# ----------------------------------------------------------------------

def test_anthropic_comprehensive_extractor_normal_and_refusal():
    mock_client = MagicMock()

    # 模拟正常响应
    sample_bundle = ComprehensiveClinicalBundle(
        confidence=0.92,
        diagnoses=[{"icd10Code": "E11.9", "diseaseName": "2型糖尿病", "diagnosedAt": "2026-11-20T10:00:00"}],
        medications=[{"drugName": "格华止", "genericName": "二甲双胍", "dosage": "0.5g", "frequency": "bid", "startDate": "2026-11-20"}],
        metrics=[{"externalCode": "HbA1c", "sourceUnit": "%", "value": 7.5, "measuredAt": "2026-11-20T10:00:00"}],
    )
    mock_msg = MagicMock()
    mock_msg.stop_reason = "end_turn"
    mock_block = MagicMock()
    mock_block.type = "text"
    mock_block.text = sample_bundle.model_dump_json()
    mock_msg.content = [mock_block]
    mock_client.beta.messages.create.return_value = mock_msg

    extractor = AnthropicComprehensiveExtractor(client=mock_client)
    res = extractor.extract("糖尿病患者病历", disease_code="T2DM")
    assert res.confidence == 0.92
    assert len(res.diagnoses) == 1

    # 模拟拒答保护
    mock_refusal = MagicMock()
    mock_refusal.stop_reason = "refusal"
    mock_client.beta.messages.create.return_value = mock_refusal
    res_refusal = extractor.extract("敏感有害内容", disease_code="T2DM")
    assert res_refusal.confidence == 0.0


def test_anthropic_comprehensive_extractor_degrades_to_rules_on_api_error():
    """AI 通道故障时抽取器必须降级为规则引擎返回可解析数据包，而非让异常向上传播。"""
    import anthropic as anthropic_module

    # 1) SDK 抛出 anthropic.APIError -> 降级规则引擎
    failing_client = MagicMock()
    failing_client.beta.messages.create.side_effect = anthropic_module.APIError(
        request=MagicMock(), body=None, message="overloaded"
    )
    extractor = AnthropicComprehensiveExtractor(client=failing_client)
    res = extractor.extract(CHINESE_DISCHARGE_SUMMARY, disease_code="T2DM")

    assert isinstance(res, ComprehensiveClinicalBundle)
    assert res.confidence >= 0.85
    assert res.encounter is not None
    assert res.encounter["encounterNo"] == "ZY2026112901"
    assert len(res.diagnoses) >= 3

    # 2) 通用 Exception（网络断连等） -> 降级规则引擎
    generic_client = MagicMock()
    generic_client.beta.messages.create.side_effect = ConnectionError("network unreachable")
    extractor_generic = AnthropicComprehensiveExtractor(client=generic_client)
    res_generic = extractor_generic.extract(SPARSE_CLINICAL_NOTE, disease_code="T2DM")

    assert isinstance(res_generic, ComprehensiveClinicalBundle)
    assert res_generic.confidence < 0.85

    # 3) 响应 JSON 解析失败 -> 降级规则引擎
    bad_payload_client = MagicMock()
    bad_msg = MagicMock()
    bad_msg.stop_reason = "end_turn"
    bad_block = MagicMock()
    bad_block.type = "text"
    bad_block.text = "not-valid-json{{"
    bad_msg.content = [bad_block]
    bad_payload_client.beta.messages.create.return_value = bad_msg
    extractor_bad_payload = AnthropicComprehensiveExtractor(client=bad_payload_client)
    res_bad = extractor_bad_payload.extract(CHINESE_DISCHARGE_SUMMARY, disease_code="T2DM")

    assert isinstance(res_bad, ComprehensiveClinicalBundle)
    assert res_bad.encounter is not None


def test_comprehensive_enrichment_service_requires_patient_id_for_review_flagging():
    """低置信度数据包且未提供 patient_id 时必须抛出清晰 ValueError（400 语义），不得静默路由到审核。"""
    mock_bridge = MagicMock(spec=CoreServiceBridge)
    service = ComprehensiveEnrichmentService(extractor=RuleBasedClinicalExtractor(), bridge=mock_bridge)

    with pytest.raises(ValueError, match="patient_id"):
        service.process_bundle(
            raw_text=SPARSE_CLINICAL_NOTE,
            disease_code="T2DM",
            patient_id=None,
            patient_pseudo_id="P-UNKNOWN",
            raw_event_id=1004,
        )
    mock_bridge.flag_for_review.assert_not_called()

    # 提供 patient_id 后同文本可正常分流审核
    mock_bridge.flag_for_review.return_value = {"status": "FLAGGED", "reviewItemId": 90}
    ok_res = service.process_bundle(
        raw_text=SPARSE_CLINICAL_NOTE,
        disease_code="T2DM",
        patient_id=13,
        patient_pseudo_id="P-13",
        raw_event_id=1005,
    )
    assert ok_res["route"] == "FLAGGED_FOR_REVIEW"
    mock_bridge.flag_for_review.assert_called_once()


# ----------------------------------------------------------------------
# 3. ComprehensiveEnrichmentService 门禁与分流路由
# ----------------------------------------------------------------------

def test_comprehensive_enrichment_service_routing():
    mock_bridge = MagicMock(spec=CoreServiceBridge)
    mock_bridge.commit_clinical_bundle.return_value = {"status": "SUCCESS", "recordsSaved": 12}
    mock_bridge.flag_for_review.return_value = {"status": "FLAGGED", "reviewItemId": 88}

    extractor = RuleBasedClinicalExtractor()
    service = ComprehensiveEnrichmentService(extractor=extractor, bridge=mock_bridge)

    # 1) 高置信度 -> 自动 commit_clinical_bundle
    high_res = service.process_bundle(
        raw_text=CHINESE_DISCHARGE_SUMMARY,
        disease_code="T2DM",
        patient_id=10,
        patient_pseudo_id="P-10",
        raw_event_id=1001,
    )
    assert high_res["route"] == "AUTO_COMMITTED"
    assert high_res["confidence"] >= 0.85
    mock_bridge.commit_clinical_bundle.assert_called_once()

    # 2) 低置信度 -> flag_for_review
    mock_bridge.reset_mock()
    low_res = service.process_bundle(
        raw_text=SPARSE_CLINICAL_NOTE,
        disease_code="T2DM",
        patient_id=11,
        patient_pseudo_id="P-11",
        raw_event_id=1002,
    )
    assert low_res["route"] == "FLAGGED_FOR_REVIEW"
    assert low_res["confidence"] < 0.85
    mock_bridge.flag_for_review.assert_called_once()

    # 3) force_commit=True 强制提交
    mock_bridge.reset_mock()
    forced_res = service.process_bundle(
        raw_text=SPARSE_CLINICAL_NOTE,
        disease_code="T2DM",
        patient_id=12,
        patient_pseudo_id="P-12",
        raw_event_id=1003,
        force_commit=True,
    )
    assert forced_res["route"] == "AUTO_COMMITTED"
    mock_bridge.commit_clinical_bundle.assert_called_once()


# ----------------------------------------------------------------------
# 4. MultimodalBatchImporter 支持 CSV, JSON, PDF, TXT 与格式拒绝
# ----------------------------------------------------------------------

def test_multimodal_batch_importer_csv(tmp_path):
    mock_bridge = MagicMock(spec=CoreServiceBridge)
    mock_bridge.commit_clinical_bundle.return_value = {"status": "SUCCESS"}
    mock_bridge.flag_for_review.return_value = {"status": "FLAGGED"}
    service = ComprehensiveEnrichmentService(extractor=RuleBasedClinicalExtractor(), bridge=mock_bridge)
    importer = MultimodalBatchImporter(service=service)

    buf = io.StringIO()
    writer = csv.DictWriter(buf, fieldnames=["raw_text", "patient_id"])
    writer.writeheader()
    writer.writerow({"raw_text": CHINESE_DISCHARGE_SUMMARY.strip(), "patient_id": 101})
    writer.writerow({"raw_text": SPARSE_CLINICAL_NOTE.strip(), "patient_id": 102})
    csv_content = buf.getvalue().encode("utf-8")

    res = importer.parse_and_ingest("batch.csv", csv_content, disease_code="T2DM")
    assert res["total_records"] == 2
    assert res["auto_committed"] == 1
    assert res["flagged_review"] == 1
    assert res["failed_records"] == 0


def test_multimodal_batch_importer_json_and_fhir():
    mock_bridge = MagicMock(spec=CoreServiceBridge)
    mock_bridge.commit_clinical_bundle.return_value = {"status": "SUCCESS"}
    service = ComprehensiveEnrichmentService(extractor=RuleBasedClinicalExtractor(), bridge=mock_bridge)
    importer = MultimodalBatchImporter(service=service)

    # 列表 JSON
    json_data = json.dumps([
        {"raw_text": CHINESE_DISCHARGE_SUMMARY, "patient_id": 201},
    ]).encode("utf-8")

    res = importer.parse_and_ingest("records.json", json_data, disease_code="T2DM")
    assert res["total_records"] == 1
    assert res["auto_committed"] == 1

    # FHIR Bundle JSON 格式
    fhir_bundle = {
        "resourceType": "Bundle",
        "type": "collection",
        "entry": [
            {
                "resource": {
                    "resourceType": "Composition",
                    "section": [{"text": {"div": CHINESE_DISCHARGE_SUMMARY}}],
                }
            }
        ],
    }
    fhir_bytes = json.dumps(fhir_bundle).encode("utf-8")
    res_fhir = importer.parse_and_ingest("fhir_bundle.json", fhir_bytes, disease_code="T2DM")
    assert res_fhir["total_records"] == 1
    assert res_fhir["auto_committed"] == 1


def test_multimodal_batch_importer_pdf():
    # 使用 PyMuPDF (fitz) 生成真实的 PDF 字节流（采用标准编码文本保证跨平台提取）
    doc = fitz.open()
    page = doc.new_page()
    page.insert_text((50, 72), ENGLISH_DISCHARGE_SUMMARY)
    pdf_bytes = doc.tobytes()
    doc.close()

    mock_bridge = MagicMock(spec=CoreServiceBridge)
    mock_bridge.commit_clinical_bundle.return_value = {"status": "SUCCESS"}
    service = ComprehensiveEnrichmentService(extractor=RuleBasedClinicalExtractor(), bridge=mock_bridge)
    importer = MultimodalBatchImporter(service=service)

    res = importer.parse_and_ingest("clinical_summary.pdf", pdf_bytes, disease_code="T2DM", patient_id=301)
    assert res["total_records"] >= 1
    assert res["auto_committed"] >= 1


def test_multimodal_batch_importer_corrupted_pdf_raises_value_error():
    """损坏的 PDF 字节流必须抛出清晰的 ValueError（路由层映射为 400），而非底层异常导致 500。"""
    mock_bridge = MagicMock(spec=CoreServiceBridge)
    service = ComprehensiveEnrichmentService(extractor=RuleBasedClinicalExtractor(), bridge=mock_bridge)
    importer = MultimodalBatchImporter(service=service)

    corrupted_bytes = b"%PDF-1.4 this is not a real pdf body \x00\x01\x02 broken bytes"
    with pytest.raises(ValueError, match="无效或损坏的 PDF 文件"):
        importer.parse_and_ingest("broken.pdf", corrupted_bytes, disease_code="T2DM", patient_id=401)


def test_multimodal_batch_importer_txt():
    txt_content = f"{CHINESE_DISCHARGE_SUMMARY}\n---\n{SPARSE_CLINICAL_NOTE}".encode("utf-8")
    mock_bridge = MagicMock(spec=CoreServiceBridge)
    mock_bridge.commit_clinical_bundle.return_value = {"status": "SUCCESS"}
    mock_bridge.flag_for_review.return_value = {"status": "FLAGGED"}
    service = ComprehensiveEnrichmentService(extractor=RuleBasedClinicalExtractor(), bridge=mock_bridge)
    importer = MultimodalBatchImporter(service=service)

    # 指定默认 patient_id，低置信度记录分流审核时需归属到该患者
    res = importer.parse_and_ingest("batch.txt", txt_content, disease_code="T2DM", patient_id=555)
    assert res["total_records"] == 2
    assert res["auto_committed"] == 1
    assert res["flagged_review"] == 1


def test_multimodal_batch_importer_low_confidence_without_patient_id_records_failure():
    """低置信度记录且无 patient_id 时，审核分流不可用，该记录按失败计数返回明确错误信息。"""
    txt_content = SPARSE_CLINICAL_NOTE.encode("utf-8")
    mock_bridge = MagicMock(spec=CoreServiceBridge)
    service = ComprehensiveEnrichmentService(extractor=RuleBasedClinicalExtractor(), bridge=mock_bridge)
    importer = MultimodalBatchImporter(service=service)

    res = importer.parse_and_ingest("sparse.txt", txt_content, disease_code="T2DM", patient_id=None)
    assert res["total_records"] == 1
    assert res["failed_records"] == 1
    assert res["auto_committed"] == 0
    assert res["flagged_review"] == 0
    assert res["items"][0]["route"] == "FAILED"
    assert "patient_id" in res["items"][0]["error"]


def test_multimodal_batch_importer_unsupported_format_raises():
    importer = MultimodalBatchImporter(service=MagicMock())
    with pytest.raises(ValueError, match="Unsupported file format: .docx"):
        importer.parse_and_ingest("report.docx", b"some binary data", disease_code="T2DM")


# ----------------------------------------------------------------------
# 5. LocalClinicalDemoExecutor 与 RuntimeWorker 集成
# ----------------------------------------------------------------------

def test_local_clinical_demo_executor_generates_stream_json_with_citations(tmp_path):
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)
    embedder = LocalHashEmbeddingProvider()

    # 写入一条 T2DM 指南切片
    with Session() as db:
        doc = KnowledgeDocument(
            disease_code="T2DM",
            title="中国2型糖尿病防治指南 (2020年版)",
            doc_type="GUIDELINE",
            authority_tier=1,
            evidence_level="A",
            publish_year=2021,
            audience_scope="DOCTOR_ONLY",
            status="ACTIVE",
            content_hash="h-t2dm-guide",
            raw_content="大多数非妊娠成年2型糖尿病患者的合理HbA1c控制目标是<7.0%。空腹血糖目标在4.4-7.0mmol/L。",
        )
        db.add(doc)
        db.flush()
        chunk = KnowledgeChunk(
            document_id=doc.id,
            chunk_index=0,
            section_path="血糖控制目标",
            content="大多数非妊娠成年2型糖尿病患者的合理HbA1c控制目标是<7.0%。空腹血糖目标在4.4-7.0mmol/L。",
            page_number=18,
            embedding_model_id=embedder.model_id,
            embedding_dim=embedder.dim,
            embedding_json=json.dumps(embedder.embed("血糖控制目标 HbA1c 空腹血糖")),
        )
        db.add(chunk)
        db.commit()

        mock_bridge = MagicMock(spec=CoreServiceBridge)
        mock_bridge.get_patient_summary.return_value = {
            "pseudoId": "P-TEST-1",
            "diagnoses": ["2型糖尿病"],
            "metrics": {"HbA1c": 8.5},
        }

        executor = LocalClinicalDemoExecutor(bridge=mock_bridge, session_factory=Session)
        workspace = tmp_path / "ws_demo"
        workspace.mkdir()
        (workspace / "context.json").write_text(
            json.dumps({"patientPseudoId": "P-TEST-1", "disease_code": "T2DM", "role_profile": "DOCTOR_COPILOT"}),
            encoding="utf-8",
        )
        (workspace / "SKILL.md").write_text("# Skill", encoding="utf-8")
        mcp_cfg = workspace / "mcp.json"
        mcp_cfg.write_text("{}", encoding="utf-8")

        lines = list(executor.execute("患者HbA1c=8.5，请评估血糖控制目标", workspace, mcp_cfg))
        assert len(lines) >= 4

        events = []
        for ln in lines:
            events.extend(parse_stream_json_line(ln))

        event_types = [e[0] for e in events]
        assert "thinking" in event_types
        assert "tool_use" in event_types
        assert "text" in event_types
        assert "result" in event_types

        # 检查是否真实引用了 [chunk:1]
        all_text = " ".join(e[1].get("text", "") or e[1].get("result", "") for e in events)
        assert "[chunk:" in all_text

        # 验证 RuntimeWorker 离线驱动完整性
        q = RunQueueService()
        run = q.enqueue_run(
            db,
            role_profile="DOCTOR_COPILOT",
            disease_code="T2DM",
            prompt="患者HbA1c=8.5，制定控制目标",
            context={"patientPseudoId": "P-TEST-1"},
        )
        worker = RuntimeWorker(skills_dir=Path(__file__).resolve().parents[2] / "skills", work_root=tmp_path / "runs", executor=executor)
        done = worker.process_next_run(db, worker_id="w-demo")
        assert done is not None
        assert done.status == "COMPLETED"
        assert "[chunk:" in (done.final_output or "")


def test_runtime_worker_executor_selection():
    # 当 ANTHROPIC_API_KEY 未设置或 claude CLI 不存在时，默认使用 LocalClinicalDemoExecutor
    with patch.dict("os.environ", {}, clear=True), patch("shutil.which", return_value=None):
        worker = RuntimeWorker()
        assert isinstance(worker._executor, LocalClinicalDemoExecutor)

    # 当 ANTHROPIC_API_KEY 与 claude CLI 均具备时，选用 SubprocessClaudeExecutor
    with patch.dict("os.environ", {"ANTHROPIC_API_KEY": "sk-ant-test"}), patch("shutil.which", return_value="/usr/local/bin/claude"):
        worker_live = RuntimeWorker()
        assert isinstance(worker_live._executor, SubprocessClaudeExecutor)


# ----------------------------------------------------------------------
# 6. 数据中心 FastAPI 新增端点测试
# ----------------------------------------------------------------------

def test_datacenter_fastapi_endpoints():
    client = TestClient(app)

    # 1) /datacenter/extract-preview
    preview_resp = client.post(
        "/api/ai/v1/datacenter/extract-preview",
        json={"raw_text": CHINESE_DISCHARGE_SUMMARY, "disease_code": "T2DM"},
    )
    assert preview_resp.status_code == 200
    data = preview_resp.json()
    assert data["route_preview"] == "AUTO_COMMIT"
    assert data["confidence"] >= 0.85
    assert len(data["bundle"]["diagnoses"]) >= 3

    # 2) /datacenter/commit-extracted (高置信度自动提交)
    with patch("app.enrichment.service.CoreServiceBridge.commit_clinical_bundle") as mock_commit:
        mock_commit.return_value = {"status": "COMMITTED", "recordsSaved": 10}
        commit_resp = client.post(
            "/api/ai/v1/datacenter/commit-extracted",
            json={
                "disease_code": "T2DM",
                "patient_id": 501,
                "patient_pseudo_id": "P-501",
                "raw_text": CHINESE_DISCHARGE_SUMMARY,
            },
        )
        assert commit_resp.status_code == 200
        assert commit_resp.json()["route"] == "AUTO_COMMITTED"
        mock_commit.assert_called_once()

    # 3) /datacenter/commit-extracted 处理 Core 通信故障返回 502
    with patch("app.enrichment.service.CoreServiceBridge.commit_clinical_bundle", side_effect=httpx.ConnectError("Connection refused")):
        err_resp = client.post(
            "/api/ai/v1/datacenter/commit-extracted",
            json={
                "disease_code": "T2DM",
                "patient_id": 502,
                "raw_text": CHINESE_DISCHARGE_SUMMARY,
            },
        )
        assert err_resp.status_code == 502

    # 4) /datacenter/import-batch
    with patch("app.enrichment.service.CoreServiceBridge.commit_clinical_bundle", return_value={"status": "COMMITTED"}), \
         patch("app.enrichment.service.CoreServiceBridge.flag_for_review", return_value={"status": "FLAGGED"}):
        buf = io.StringIO()
        writer = csv.DictWriter(buf, fieldnames=["raw_text"])
        writer.writeheader()
        writer.writerow({"raw_text": CHINESE_DISCHARGE_SUMMARY.strip()})
        csv_file = io.BytesIO(buf.getvalue().encode("utf-8"))
        batch_resp = client.post(
            "/api/ai/v1/datacenter/import-batch",
            data={"disease_code": "T2DM", "patient_id": "808"},
            files={"file": ("test.csv", csv_file, "text/csv")},
        )
        assert batch_resp.status_code == 200
        batch_data = batch_resp.json()
        assert batch_data["total_records"] == 1
        assert batch_data["auto_committed"] == 1


# ----------------------------------------------------------------------
# 7. 后台 Worker 循环与离线轮询能力
# ----------------------------------------------------------------------

def test_background_worker_loop_picks_up_and_completes_run(tmp_path):
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    with Session() as db:
        q = RunQueueService()
        run = q.enqueue_run(
            db,
            role_profile="DOCTOR_COPILOT",
            disease_code="T2DM",
            prompt="测试后台Worker自动认领与流式离线回填",
            context={"actor_id": "BG-TEST"},
        )
        run_id = run.id

    with Session() as db:
        worker = RuntimeWorker(
            skills_dir=Path(__file__).resolve().parents[2] / "skills",
            work_root=tmp_path / "runs",
            executor=LocalClinicalDemoExecutor(session_factory=Session),
        )
        completed = worker.process_next_run(db, worker_id="test-bg-1")
        assert completed is not None
        assert completed.id == run_id
        assert completed.status == "COMPLETED"
        assert len(completed.final_output or "") > 0

