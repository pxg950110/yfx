"""MCP 角色隔离、配置生成与工具分发测试模块。"""

import io
import json
import os
from unittest.mock import patch
import httpx
import pytest
from sqlalchemy import create_engine

from app.db import create_session_factory, init_sqlite_schema
from app.knowledge.embeddings import LocalHashEmbeddingProvider
from app.knowledge.models import KnowledgeChunk, KnowledgeDocument
from app.mcp_servers.profiles import PROFILE_ALLOWED_TOOLS, build_mcp_config
from app.mcp_servers.stdio_server import McpToolDispatcher, main as stdio_main


def test_patient_companion_and_researcher_tool_isolation(tmp_path):
    """验证患者与科研人员角色工具物理隔离与配置生成。"""
    patient_tools = PROFILE_ALLOWED_TOOLS["PATIENT_COMPANION"]
    assert "create_intervention_draft" not in patient_tools
    assert "search_clinical_knowledge" not in patient_tools
    assert "search_patient_education" in patient_tools
    assert "escalate_to_doctor" in patient_tools

    researcher_tools = PROFILE_ALLOWED_TOOLS["RESEARCHER"]
    assert "get_patient_summary" not in researcher_tools
    assert "create_intervention_draft" not in researcher_tools
    assert "get_deidentified_crf_matrix" in researcher_tools
    assert "translate_and_preview_cohort" in researcher_tools

    doctor_tools = PROFILE_ALLOWED_TOOLS["DOCTOR_COPILOT"]
    assert "create_intervention_draft" in doctor_tools
    assert "search_clinical_knowledge" in doctor_tools
    assert "search_patient_education" not in doctor_tools

    enricher_tools = PROFILE_ALLOWED_TOOLS["ENRICHER"]
    assert "submit_enriched_clinical_data" in enricher_tools
    assert "get_patient_summary" not in enricher_tools

    curator_tools = PROFILE_ALLOWED_TOOLS["CURATOR"]
    assert "fetch_pending_knowledge_item" in curator_tools
    assert "create_intervention_draft" not in curator_tools

    cfg = build_mcp_config("PATIENT_COMPANION", actor_id="12", workspace_dir=tmp_path)
    assert cfg["mcpServers"]["yfx-tools"]["env"]["YFX_MCP_PROFILE"] == "PATIENT_COMPANION"
    assert cfg["mcpServers"]["yfx-tools"]["env"]["YFX_MCP_ACTOR_ID"] == "12"
    assert cfg["mcpServers"]["yfx-tools"]["env"]["YFX_WORKSPACE_DIR"] == str(tmp_path)

    with pytest.raises(ValueError, match="Unknown MCP profile"):
        build_mcp_config("HACKER", actor_id="99", workspace_dir=tmp_path)

    with pytest.raises(ValueError, match="Unknown MCP profile"):
        McpToolDispatcher(profile="INVALID_ROLE", actor_id="1")

    dispatcher = McpToolDispatcher(profile="PATIENT_COMPANION", actor_id="12")
    listed = {t["name"] for t in dispatcher.list_tools()}
    assert listed == set(patient_tools)

    with pytest.raises(PermissionError):
        dispatcher.call_tool("create_intervention_draft", {"patientPseudoId": "PSEUDO-1"})

    with pytest.raises(PermissionError):
        dispatcher.call_tool("search_clinical_knowledge", {"query": "指南", "disease_code": "T2DM"})


def test_http_tool_dispatch_with_mock_transport():
    """验证 HTTP 工具分发路由、请求头与参数转发（使用 MockTransport）。"""
    captured_requests = []

    def mock_handler(request: httpx.Request) -> httpx.Response:
        captured_requests.append(request)
        if request.url.path == "/internal/v1/interventions/drafts":
            body = json.loads(request.content.decode("utf-8"))
            return httpx.Response(200, json={"draftId": "DRAFT-101", "status": "PENDING_APPROVAL", **body})
        if request.url.path == "/internal/v1/patients/PSEUDO-99/summary":
            return httpx.Response(200, json={"patientPseudoId": "PSEUDO-99", "riskLevel": "HIGH"})
        if request.url.path == "/internal/v1/enrichment/commit":
            return httpx.Response(200, json={"commitStatus": "SUCCESS"})
        if request.url.path == "/internal/v1/enrichment/flag":
            return httpx.Response(200, json={"flagStatus": "POOLED"})
        if request.url.path == "/api/clinical/v1/diseases/T2DM/metrics":
            return httpx.Response(200, json=[{"code": "HbA1c", "unit": "%"}])
        if request.url.path == "/api/clinical/v1/research/projects/55/export":
            return httpx.Response(200, json=[{"sub_code": "S01", "age": 55}])
        return httpx.Response(404, json={"detail": "Not found"})

    mock_client = httpx.Client(transport=httpx.MockTransport(mock_handler))

    # 1. DOCTOR_COPILOT -> create_intervention_draft
    doc_dispatcher = McpToolDispatcher(
        profile="DOCTOR_COPILOT",
        actor_id="DOC-42",
        core_url="http://mock-core",
        http_client=mock_client,
    )
    draft_res = doc_dispatcher.call_tool(
        "create_intervention_draft",
        {
            "patientPseudoId": "PSEUDO-99",
            "diseaseCode": "T2DM",
            "draftType": "MEDICATION_ADJUSTMENT",
            "contentJson": json.dumps({"action": "adjust_dose"}),
        },
    )
    assert draft_res["draftId"] == "DRAFT-101"
    last_req = captured_requests[-1]
    assert last_req.headers["X-Actor-Role"] == "DOCTOR"
    assert last_req.headers["X-Actor-Id"] == "DOC-42"
    assert last_req.headers["X-Internal-Service-Token"]

    # 2. DOCTOR_COPILOT -> get_patient_summary
    summary_res = doc_dispatcher.call_tool("get_patient_summary", {"patientPseudoId": "PSEUDO-99"})
    assert summary_res["riskLevel"] == "HIGH"
    last_req = captured_requests[-1]
    assert last_req.url.path == "/internal/v1/patients/PSEUDO-99/summary"

    # 3. ENRICHER -> submit_enriched_clinical_data & flag_for_human_review
    enricher_dispatcher = McpToolDispatcher(
        profile="ENRICHER",
        actor_id="SYS-1",
        core_url="http://mock-core",
        http_client=mock_client,
    )
    commit_res = enricher_dispatcher.call_tool(
        "submit_enriched_clinical_data",
        {
            "rawEventId": 1,
            "patientId": 10,
            "diseaseCode": "T2DM",
            "externalCode": "GLU",
            "sourceUnit": "mmol/L",
            "value": 6.8,
        },
    )
    assert commit_res["commitStatus"] == "SUCCESS"
    assert captured_requests[-1].headers["X-Actor-Role"] == "SYSTEM"

    flag_res = enricher_dispatcher.call_tool(
        "flag_for_human_review",
        {
            "rawEventId": 2,
            "patientId": 10,
            "diseaseCode": "T2DM",
            "proposedPayloadJson": "{}",
            "confidence": 0.45,
        },
    )
    assert flag_res["flagStatus"] == "POOLED"

    metric_def_res = enricher_dispatcher.call_tool(
        "get_disease_metric_definitions",
        {"disease_code": "T2DM"},
    )
    assert metric_def_res == [{"code": "HbA1c", "unit": "%"}]

    # 4. RESEARCHER -> get_deidentified_crf_matrix
    researcher_dispatcher = McpToolDispatcher(
        profile="RESEARCHER",
        actor_id="RES-007",
        core_url="http://mock-core",
        http_client=mock_client,
    )
    crf_res = researcher_dispatcher.call_tool("get_deidentified_crf_matrix", {"project_id": 55})
    assert crf_res == {"rows": [{"sub_code": "S01", "age": 55}]}
    assert captured_requests[-1].url.params["actorId"] == "RES-007"

    # 5. PATIENT_COMPANION -> propose_metric_record (本地卡片，不发 HTTP)
    pat_dispatcher = McpToolDispatcher(
        profile="PATIENT_COMPANION",
        actor_id="PAT-1",
        core_url="http://mock-core",
        http_client=mock_client,
    )
    prop_res = pat_dispatcher.call_tool("propose_metric_record", {"metricCode": "GLU_FASTING", "value": 5.9, "unit": "mmol/L"})
    assert prop_res["confirmationRequired"] is True
    assert prop_res["metric"]["metricCode"] == "GLU_FASTING"

    # 6. Fallback default handler (e.g. escalate_to_doctor)
    esc_res = pat_dispatcher.call_tool("escalate_to_doctor", {"reason": "连续3天血糖偏高"})
    assert esc_res["status"] == "ok"
    assert esc_res["tool"] == "escalate_to_doctor"


def test_knowledge_search_tool_dispatch_with_sqlite():
    """验证知识检索工具（患者科普 vs 医生专业）的分角色查询与 SQLite 隔离。"""
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    session_factory = create_session_factory(engine)
    embedder = LocalHashEmbeddingProvider()

    with session_factory() as db:
        doc_doctor = KnowledgeDocument(
            disease_code="T2DM",
            title="SGLT2抑制剂多中心临床指南",
            doc_type="GUIDELINE",
            authority_tier=1,
            evidence_level="A",
            publish_year=2026,
            audience_scope="DOCTOR_ONLY",
            status="ACTIVE",
            source_type="UPLOAD",
            content_hash="h_doc",
            raw_content="SGLT2 抑制剂肾脏保护靶点研究指南",
        )
        doc_patient = KnowledgeDocument(
            disease_code="T2DM",
            title="糖友日常饮食与低血糖急救",
            doc_type="PATIENT_EDUCATION",
            authority_tier=2,
            evidence_level="B",
            publish_year=2026,
            audience_scope="PATIENT_FRIENDLY",
            status="ACTIVE",
            source_type="UPLOAD",
            content_hash="h_pat",
            raw_content="低血糖急救需要随身携带水果糖或葡萄糖水",
        )
        db.add_all([doc_doctor, doc_patient])
        db.flush()

        chunk_doc = KnowledgeChunk(
            document_id=doc_doctor.id,
            chunk_index=0,
            section_path="1. 概述",
            content="SGLT2 抑制剂肾脏保护靶点研究指南",
            embedding_model_id=embedder.model_id,
            embedding_dim=embedder.dim,
            embedding_json=json.dumps(embedder.embed("SGLT2 抑制剂肾脏保护靶点研究指南")),
        )
        chunk_pat = KnowledgeChunk(
            document_id=doc_patient.id,
            chunk_index=0,
            section_path="1. 急救科普",
            content="低血糖急救需要随身携带水果糖或葡萄糖水",
            embedding_model_id=embedder.model_id,
            embedding_dim=embedder.dim,
            embedding_json=json.dumps(embedder.embed("低血糖急救需要随身携带水果糖或葡萄糖水")),
        )
        db.add_all([chunk_doc, chunk_pat])
        db.commit()

    # 患者端检索：通过 PATIENT_COMPANION -> search_patient_education
    patient_dispatcher = McpToolDispatcher(
        profile="PATIENT_COMPANION",
        actor_id="PAT-01",
        session_factory=session_factory,
    )
    pat_res = patient_dispatcher.call_tool(
        "search_patient_education",
        {"query": "低血糖急救", "disease_code": "T2DM"},
    )
    assert "hits" in pat_res
    assert len(pat_res["hits"]) > 0
    # 严格不可包含 DOCTOR_ONLY 的文档
    for hit in pat_res["hits"]:
        assert hit["audience_scope"] != "DOCTOR_ONLY"
        assert "水果糖" in hit["content"]

    # 医生端检索：通过 DOCTOR_COPILOT -> search_clinical_knowledge
    doc_dispatcher = McpToolDispatcher(
        profile="DOCTOR_COPILOT",
        actor_id="DOC-01",
        session_factory=session_factory,
    )
    doc_res = doc_dispatcher.call_tool(
        "search_clinical_knowledge",
        {"query": "SGLT2 靶点指南", "disease_code": "T2DM"},
    )
    assert "hits" in doc_res
    assert any("SGLT2" in h["content"] for h in doc_res["hits"])


def test_stdio_server_json_rpc_loop():
    """验证 stdio_server 的 JSON-RPC 2.0 循环、错误码及格式异常保护。"""
    input_lines = [
        # 1. initialize
        json.dumps({"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {}}),
        # 2. tools/list
        json.dumps({"jsonrpc": "2.0", "id": 2, "method": "tools/list", "params": {}}),
        # 3. tools/call (合法调用)
        json.dumps({
            "jsonrpc": "2.0",
            "id": 3,
            "method": "tools/call",
            "params": {"name": "propose_metric_record", "arguments": {"metricCode": "GLU", "value": 5.5, "unit": "mmol/L"}},
        }),
        # 4. tools/call (非法调用，未授权工具)
        json.dumps({
            "jsonrpc": "2.0",
            "id": 4,
            "method": "tools/call",
            "params": {"name": "create_intervention_draft", "arguments": {}},
        }),
        # 5. 损坏的 JSON 格式
        "{ this is invalid json ]",
        # 6. 未知 method
        json.dumps({"jsonrpc": "2.0", "id": 6, "method": "unknown/method", "params": {}}),
    ]

    stdin_stream = io.StringIO("\n".join(input_lines) + "\n")
    stdout_stream = io.StringIO()

    with patch.dict(os.environ, {"YFX_MCP_PROFILE": "PATIENT_COMPANION", "YFX_MCP_ACTOR_ID": "PAT-777"}):
        with patch("sys.stdin", stdin_stream), patch("sys.stdout", stdout_stream):
            stdio_main()

    stdout_stream.seek(0)
    output_lines = [line.strip() for line in stdout_stream.readlines() if line.strip()]
    assert len(output_lines) == 6

    # 1. initialize response
    resp1 = json.loads(output_lines[0])
    assert resp1["id"] == 1
    assert resp1["result"]["serverInfo"]["name"] == "yfx-mcp"

    # 2. tools/list response
    resp2 = json.loads(output_lines[1])
    assert resp2["id"] == 2
    tool_names = {t["name"] for t in resp2["result"]["tools"]}
    assert tool_names == set(PROFILE_ALLOWED_TOOLS["PATIENT_COMPANION"])

    # 3. tools/call (propose_metric_record)
    resp3 = json.loads(output_lines[2])
    assert resp3["id"] == 3
    content_text = json.loads(resp3["result"]["content"][0]["text"])
    assert content_text["confirmationRequired"] is True

    # 4. tools/call (unauthorized tool) -> error -32000
    resp4 = json.loads(output_lines[3])
    assert resp4["id"] == 4
    assert "error" in resp4
    assert resp4["error"]["code"] == -32000
    assert "not permitted" in resp4["error"]["message"]

    # 5. JSONDecodeError -> error -32700
    resp5 = json.loads(output_lines[4])
    assert resp5["id"] is None
    assert "error" in resp5
    assert resp5["error"]["code"] == -32700
    assert "Parse error" in resp5["error"]["message"]

    # 6. unknown method -> empty result
    resp6 = json.loads(output_lines[5])
    assert resp6["id"] == 6
    assert resp6["result"] == {}
