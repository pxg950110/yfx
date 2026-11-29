"""知识库知识审查 Agent (Auto-Triage, PICO Synthesis & Tier Conflict) 单元测试。"""

from unittest.mock import MagicMock
import pytest
from sqlalchemy import create_engine, select

from app.config import settings
from app.curation.agent import AnthropicCurationClient, KnowledgeIngestionService
from app.curation.schemas import CurationDecision, PicoSummary
from app.db import create_session_factory, init_sqlite_schema
from app.knowledge.connectors import FetchedKnowledgeItem
from app.knowledge.embeddings import LocalHashEmbeddingProvider
from app.knowledge.models import KnowledgeConflict, KnowledgeDocument
from app.knowledge.retriever import RetrievedChunk


class StubCurationClient:
    """测试用打桩 CurationClient。"""

    def __init__(self, decision_map: dict[str, CurationDecision] | None = None) -> None:
        self._map = decision_map or {}
        self.call_count = 0

    def curate(self, item: FetchedKnowledgeItem, disease_code: str, existing_excerpts: list[str]) -> CurationDecision:
        self.call_count += 1
        if item.title in self._map:
            return self._map[item.title]
        return CurationDecision(
            triage_decision="AUTO_PASS",
            triage_reason="默认通过",
            evidence_level="B",
            doctor_summary=f"医生摘要: {item.title}",
            patient_summary=f"患者科普: {item.title}",
            pico=PicoSummary(population="患者", intervention="干预", comparison="对照", outcome="结局"),
        )


def _setup_db():
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)
    embedder = LocalHashEmbeddingProvider()
    return Session, embedder


def test_curation_triage_synthesis_and_tier_conflict_protection():
    """验证初筛分类、PICO摘要以及 Tier 2 文献对 Tier 1 指南的保护机制 (FRONTIER_ALERT)。"""
    Session, embedder = _setup_db()

    decisions = {
        "Mouse study": CurationDecision(
            triage_decision="REJECTED",
            triage_reason="基础动物实验，无人体临床参考价值",
            evidence_level="D",
            doctor_summary="",
            patient_summary="",
            pico=PicoSummary(),
        ),
        "Tier 1 T2DM Guideline": CurationDecision(
            triage_decision="AUTO_PASS",
            triage_reason="权威临床指南",
            evidence_level="A",
            doctor_summary="成人2型糖尿病一般HbA1c目标<7.0%。",
            patient_summary="大多数糖友糖化血红蛋白控制目标在7.0%以下。",
            pico=PicoSummary(population="成人T2DM", intervention="血糖管理", comparison="常规随访", outcome="HbA1c<7.0%"),
        ),
        "Tier 2 RCT contradicting HbA1c": CurationDecision(
            triage_decision="AUTO_PASS",
            triage_reason="高质量RCT研究",
            evidence_level="A",
            doctor_summary="强化降糖组目标HbA1c<6.5%可进一步减少微血管病变。",
            patient_summary="部分患者在医生评估下可考虑更严格的血糖目标。",
            pico=PicoSummary(population="新发T2DM", intervention="强化降糖<6.5%", comparison="<7.0%", outcome="微血管病变减少"),
            conflict_detected=True,
            conflict_summary="强化目标<6.5%与现行指南<7.0%存在差异",
        ),
    }

    with Session() as db:
        svc = KnowledgeIngestionService(embedder=embedder, curator=StubCurationClient(decisions))

        rejected = svc.ingest_fetched_item(
            db,
            FetchedKnowledgeItem("Mouse study", "Mice given drug X", "PUBMED", "LITERATURE", 3, "C", 2026, pmid="1"),
            disease_code="T2DM",
        )
        assert rejected.status == "REJECTED"
        assert len(rejected.chunks) == 0

        tier1 = svc.ingest_fetched_item(
            db,
            FetchedKnowledgeItem("Tier 1 T2DM Guideline", "成人2型糖尿病HbA1c目标<7.0%", "UPLOAD", "GUIDELINE", 1, "A", 2026),
            disease_code="T2DM",
        )
        assert tier1.status == "ACTIVE"
        assert len(tier1.chunks) > 0
        assert tier1.doctor_summary == "成人2型糖尿病一般HbA1c目标<7.0%。"

        tier2 = svc.ingest_fetched_item(
            db,
            FetchedKnowledgeItem("Tier 2 RCT contradicting HbA1c", "RCT comparing HbA1c <6.5% vs <7.0%", "PUBMED", "LITERATURE", 2, "A", 2026, pmid="2"),
            disease_code="T2DM",
        )
        assert tier2.status == "ACTIVE"

        # Tier 2 MUST NOT supersede Tier 1 — conflict must be FRONTIER_ALERT
        db.refresh(tier1)
        assert tier1.status == "ACTIVE"
        conflicts = db.scalars(select(KnowledgeConflict)).all()
        assert len(conflicts) == 1
        assert conflicts[0].conflict_type == "FRONTIER_ALERT"
        assert conflicts[0].existing_document_id == tier1.id
        assert conflicts[0].new_document_id == tier2.id
        assert conflicts[0].resolution_status == "PENDING"


def test_supersede_candidate_same_or_higher_tier():
    """验证同级或更高级权威更新产生 SUPERSEDE_CANDIDATE，且不自动替换现有指南。"""
    Session, embedder = _setup_db()

    decisions = {
        "2024 Tier 1 Guideline": CurationDecision(
            triage_decision="AUTO_PASS",
            triage_reason="旧版权威指南",
            evidence_level="A",
            doctor_summary="建议一线使用二甲双胍。",
            patient_summary="二甲双胍是基础降糖药。",
            pico=PicoSummary(population="T2DM", intervention="二甲双胍", comparison="安慰剂", outcome="降糖"),
        ),
        "2026 Updated Tier 1 Guideline": CurationDecision(
            triage_decision="AUTO_PASS",
            triage_reason="新版指南更新推荐意见",
            evidence_level="A",
            doctor_summary="合并心肾风险者优先一线联合SGLT2抑制剂。",
            patient_summary="有心肾风险的患者推荐优先联合使用新药。",
            pico=PicoSummary(population="T2DM合并CKD", intervention="SGLT2i", comparison="单药", outcome="心肾获益"),
            conflict_detected=True,
            conflict_summary="新指南更新一线优先用药推荐",
        ),
    }

    with Session() as db:
        svc = KnowledgeIngestionService(embedder=embedder, curator=StubCurationClient(decisions))

        old_guide = svc.ingest_fetched_item(
            db,
            FetchedKnowledgeItem("2024 Tier 1 Guideline", "建议一线使用二甲双胍降糖治疗。", "UPLOAD", "GUIDELINE", 1, "A", 2024),
            disease_code="T2DM",
        )
        assert old_guide.status == "ACTIVE"

        new_guide = svc.ingest_fetched_item(
            db,
            FetchedKnowledgeItem("2026 Updated Tier 1 Guideline", "合并心肾风险者优先一线联合SGLT2抑制剂。", "UPLOAD", "GUIDELINE", 1, "A", 2026),
            disease_code="T2DM",
        )
        assert new_guide.status == "ACTIVE"

        # Tier 1 vs Tier 1: conflict_type must be SUPERSEDE_CANDIDATE
        db.refresh(old_guide)
        assert old_guide.status == "ACTIVE"  # 必须等待医生审核，不直接覆盖或下线
        conflicts = db.scalars(select(KnowledgeConflict)).all()
        assert len(conflicts) == 1
        assert conflicts[0].conflict_type == "SUPERSEDE_CANDIDATE"
        assert conflicts[0].existing_document_id == old_guide.id
        assert conflicts[0].new_document_id == new_guide.id
        assert conflicts[0].resolution_status == "PENDING"


def test_needs_review_indexes_zero_chunks():
    """验证待审核 (NEEDS_REVIEW) 文档状态为 PENDING_REVIEW 且切片索引数量为 0。"""
    Session, embedder = _setup_db()

    decisions = {
        "Dubious Literature": CurationDecision(
            triage_decision="NEEDS_REVIEW",
            triage_reason="样本量过小，结论与常规认知有偏差，需人工复核",
            evidence_level="C",
            doctor_summary="小样本单中心研究显示某补充剂或可改善胰岛素抵抗。",
            patient_summary="尚无确切结论，请遵医嘱。",
            pico=PicoSummary(population="T2DM", intervention="补充剂X", comparison="安慰剂", outcome="HOMA-IR"),
        )
    }

    with Session() as db:
        svc = KnowledgeIngestionService(embedder=embedder, curator=StubCurationClient(decisions))

        doc = svc.ingest_fetched_item(
            db,
            FetchedKnowledgeItem("Dubious Literature", "小样本单中心研究探索补充剂X对胰岛素敏感性的影响。", "PUBMED", "LITERATURE", 2, "C", 2026, pmid="999"),
            disease_code="T2DM",
        )
        assert doc.status == "PENDING_REVIEW"
        assert doc.triage_reason == "样本量过小，结论与常规认知有偏差，需人工复核"
        assert len(doc.chunks) == 0


def test_idempotent_reingestion_by_content_hash_and_pmid():
    """验证相同 content_hash 或相同 pmid 的知识条目幂等入库，不重复解析或入库。"""
    Session, embedder = _setup_db()
    stub_curator = StubCurationClient()

    with Session() as db:
        svc = KnowledgeIngestionService(embedder=embedder, curator=stub_curator)

        item1 = FetchedKnowledgeItem("T2DM Consensus 2026", "2型糖尿病专家共识正文内容。", "UPLOAD", "GUIDELINE", 1, "A", 2026)
        doc1 = svc.ingest_fetched_item(db, item1, disease_code="T2DM")
        assert stub_curator.call_count == 1

        # 1. 相同内容再次入库 -> 命中 content_hash 幂等跳过
        doc1_again = svc.ingest_fetched_item(db, item1, disease_code="T2DM")
        assert doc1_again.id == doc1.id
        assert stub_curator.call_count == 1  # 未再次调用 curator

        # 2. 具有相同 pmid 但标题或正文有微调 -> 命中 pmid 幂等跳过
        item_with_pmid1 = FetchedKnowledgeItem("Study Alpha", "Alpha正文", "PUBMED", "LITERATURE", 2, "B", 2026, pmid="12345678")
        doc_pmid1 = svc.ingest_fetched_item(db, item_with_pmid1, disease_code="T2DM")
        assert stub_curator.call_count == 2

        item_with_same_pmid = FetchedKnowledgeItem("Study Alpha Revised Title", "Alpha正文微调", "PUBMED", "LITERATURE", 2, "B", 2026, pmid="12345678")
        doc_pmid2 = svc.ingest_fetched_item(db, item_with_same_pmid, disease_code="T2DM")
        assert doc_pmid2.id == doc_pmid1.id
        assert stub_curator.call_count == 2  # 未再次调用 curator


def test_anthropic_curation_client_refusal_handling():
    """验证 AnthropicCurationClient 在遇到模型安全拒答 (refusal) 时回退为 NEEDS_REVIEW。"""
    mock_client = MagicMock()
    mock_response = MagicMock()
    mock_response.stop_reason = "refusal"
    mock_client.beta.messages.create.return_value = mock_response

    client = AnthropicCurationClient(client=mock_client)
    item = FetchedKnowledgeItem("Controversial Medical Topic", "涉及敏感医疗争议的原文内容", "PUBMED", "LITERATURE", 2, "B", 2026)
    decision = client.curate(item, disease_code="T2DM", existing_excerpts=["[doc_id=1 Tier=1] 现行指南规范"])

    assert decision.triage_decision == "NEEDS_REVIEW"
    assert "安全策略拒绝" in decision.triage_reason


def test_anthropic_curation_client_normal_response_and_contract():
    """验证 AnthropicCurationClient 正常解析 JSON 响应及调用参数契约。"""
    mock_client = MagicMock()
    mock_block = MagicMock()
    mock_block.type = "text"
    mock_block.text = (
        '{"triage_decision":"AUTO_PASS","triage_reason":"权威真实世界研究",'
        '"evidence_level":"B","doctor_summary":"真实世界队列证实长期疗效。",'
        '"patient_summary":"长期使用安全有效。","pico":{"population":"T2DM患者",'
        '"intervention":"药物Y","comparison":"常规治疗","outcome":"心血管死亡率下降"},'
        '"conflict_detected":false,"conflict_summary":""}'
    )
    mock_response = MagicMock()
    mock_response.stop_reason = "end_turn"
    mock_response.content = [mock_block]
    mock_client.beta.messages.create.return_value = mock_response

    client = AnthropicCurationClient(client=mock_client)
    item = FetchedKnowledgeItem("Real World Evidence on Drug Y", "Large scale cohort data.", "PUBMED", "LITERATURE", 2, "B", 2026)
    decision = client.curate(item, disease_code="T2DM", existing_excerpts=["[doc_id=1 Tier=1] 指南推荐"])

    assert decision.triage_decision == "AUTO_PASS"
    assert decision.evidence_level == "B"
    assert decision.pico.population == "T2DM患者"
    assert decision.conflict_detected is False

    # 验证官方 SDK 调用参数契约
    mock_client.beta.messages.create.assert_called_once()
    kwargs = mock_client.beta.messages.create.call_args.kwargs
    assert kwargs["model"] == settings.anthropic_model_primary
    assert kwargs["max_tokens"] == 16000
    assert kwargs["betas"] == ["server-side-fallback-2026-07-01"]
    assert kwargs["fallbacks"] == "default"
    assert kwargs["thinking"] == {"type": "adaptive"}
    assert kwargs["output_config"] == {
        "effort": "high",
        "format": {"type": "json_schema", "schema": CurationDecision.model_json_schema()},
    }
    assert "budget_tokens" not in kwargs


def test_conflict_target_selection_prioritizes_highest_authority_tier():
    """验证当检索命中列表中首位为 Tier 2、次位为 Tier 1 时，新入库 Tier 2 优先锁定 Tier 1 判定为 FRONTIER_ALERT。"""
    Session, embedder = _setup_db()

    decisions = {
        "New Tier 2 Study": CurationDecision(
            triage_decision="AUTO_PASS",
            triage_reason="高质量临床研究",
            evidence_level="B",
            doctor_summary="新研究建议更激进的用药。",
            patient_summary="新药用法。",
            pico=PicoSummary(population="T2DM", intervention="药物Z", comparison="对照", outcome="效果"),
            conflict_detected=True,
            conflict_summary="推荐意见与权威指南有冲突",
            conflicting_doc_id=None,
        )
    }

    mock_retriever = MagicMock()
    hit_tier2 = RetrievedChunk(
        chunk_id=10,
        document_id=101,
        title="Existing Tier 2 Literature",
        section_path="Main",
        page_number=1,
        content="Tier 2 内容",
        authority_tier=2,
        evidence_level="B",
        publish_year=2025,
        audience_scope="BOTH",
        pmid=None,
        source_url=None,
        score=0.95,
    )
    hit_tier1 = RetrievedChunk(
        chunk_id=20,
        document_id=102,
        title="Existing Tier 1 Guideline",
        section_path="Main",
        page_number=1,
        content="Tier 1 权威指南",
        authority_tier=1,
        evidence_level="A",
        publish_year=2024,
        audience_scope="BOTH",
        pmid=None,
        source_url=None,
        score=0.85,
    )
    mock_retriever.search.return_value = [hit_tier2, hit_tier1]

    with Session() as db:
        doc_tier2 = KnowledgeDocument(
            id=101,
            disease_code="T2DM",
            title="Existing Tier 2 Literature",
            doc_type="LITERATURE",
            authority_tier=2,
            evidence_level="B",
            publish_year=2025,
            content_hash="mock_hash_101",
            raw_content="Tier 2 内容",
            status="ACTIVE",
        )
        doc_tier1 = KnowledgeDocument(
            id=102,
            disease_code="T2DM",
            title="Existing Tier 1 Guideline",
            doc_type="GUIDELINE",
            authority_tier=1,
            evidence_level="A",
            publish_year=2024,
            content_hash="mock_hash_102",
            raw_content="Tier 1 权威指南",
            status="ACTIVE",
        )
        db.add_all([doc_tier2, doc_tier1])
        db.flush()

        svc = KnowledgeIngestionService(
            embedder=embedder,
            curator=StubCurationClient(decisions),
            retriever=mock_retriever,
        )

        incoming_tier2 = FetchedKnowledgeItem(
            "New Tier 2 Study",
            "新研究关于药物Z在T2DM中的临床试验。",
            "PUBMED",
            "LITERATURE",
            2,
            "B",
            2026,
            pmid="777888",
        )
        doc = svc.ingest_fetched_item(db, incoming_tier2, disease_code="T2DM")
        assert doc.status == "ACTIVE"

        conflicts = db.scalars(select(KnowledgeConflict)).all()
        assert len(conflicts) == 1
        conflict = conflicts[0]
        # 必须锁定 Tier 1 权威指南 (doc_id=102)，类型必须为 FRONTIER_ALERT，绝不可标记为 SUPERSEDE_CANDIDATE
        assert conflict.existing_document_id == 102
        assert conflict.conflict_type == "FRONTIER_ALERT"
        assert conflict.new_document_id == doc.id


def test_conflict_target_selection_respects_explicit_conflicting_doc_id():
    """验证当模型明确指出 conflicting_doc_id 时，优先锁定指定的目标文档。"""
    Session, embedder = _setup_db()

    decisions = {
        "New Tier 2 Study Specific": CurationDecision(
            triage_decision="AUTO_PASS",
            triage_reason="高质量临床研究",
            evidence_level="B",
            doctor_summary="新研究建议更激进的用药。",
            patient_summary="新药用法。",
            pico=PicoSummary(population="T2DM", intervention="药物Z", comparison="对照", outcome="效果"),
            conflict_detected=True,
            conflict_summary="明确推翻既往同级文献研究结论",
            conflicting_doc_id=201,  # 显式指定与 Tier 2 文献冲突
        )
    }

    mock_retriever = MagicMock()
    hit_tier2 = RetrievedChunk(
        chunk_id=30,
        document_id=201,
        title="Specific Tier 2 Literature",
        section_path="Main",
        page_number=1,
        content="既往同级文献结论",
        authority_tier=2,
        evidence_level="B",
        publish_year=2025,
        audience_scope="BOTH",
        pmid=None,
        source_url=None,
        score=0.92,
    )
    hit_tier1 = RetrievedChunk(
        chunk_id=40,
        document_id=202,
        title="Unrelated Tier 1 Guideline",
        section_path="Main",
        page_number=1,
        content="不冲突的指南",
        authority_tier=1,
        evidence_level="A",
        publish_year=2024,
        audience_scope="BOTH",
        pmid=None,
        source_url=None,
        score=0.88,
    )
    mock_retriever.search.return_value = [hit_tier2, hit_tier1]

    with Session() as db:
        doc_tier2 = KnowledgeDocument(
            id=201,
            disease_code="T2DM",
            title="Specific Tier 2 Literature",
            doc_type="LITERATURE",
            authority_tier=2,
            evidence_level="B",
            publish_year=2025,
            content_hash="mock_hash_201",
            raw_content="既往同级文献结论",
            status="ACTIVE",
        )
        doc_tier1 = KnowledgeDocument(
            id=202,
            disease_code="T2DM",
            title="Unrelated Tier 1 Guideline",
            doc_type="GUIDELINE",
            authority_tier=1,
            evidence_level="A",
            publish_year=2024,
            content_hash="mock_hash_202",
            raw_content="不冲突的指南",
            status="ACTIVE",
        )
        db.add_all([doc_tier2, doc_tier1])
        db.flush()

        svc = KnowledgeIngestionService(
            embedder=embedder,
            curator=StubCurationClient(decisions),
            retriever=mock_retriever,
        )

        incoming_tier2 = FetchedKnowledgeItem(
            "New Tier 2 Study Specific",
            "新研究关于药物Z在T2DM中的临床试验。",
            "PUBMED",
            "LITERATURE",
            2,
            "B",
            2026,
            pmid="999888",
        )
        doc = svc.ingest_fetched_item(db, incoming_tier2, disease_code="T2DM")
        assert doc.status == "ACTIVE"

        conflicts = db.scalars(select(KnowledgeConflict)).all()
        assert len(conflicts) == 1
        conflict = conflicts[0]
        # 显式指定的目标文档 201 (Tier 2)，同级更新判定为 SUPERSEDE_CANDIDATE
        assert conflict.existing_document_id == 201
        assert conflict.conflict_type == "SUPERSEDE_CANDIDATE"
        assert conflict.new_document_id == doc.id

