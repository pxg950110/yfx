import json
import pytest
from sqlalchemy import create_engine

from app.db import create_session_factory, init_sqlite_schema
from app.knowledge.embeddings import LocalHashEmbeddingProvider, cosine_similarity
from app.knowledge.models import KnowledgeChunk, KnowledgeDocument
from app.knowledge.retriever import HybridRetriever, RetrievedChunk


def test_patient_retrieval_excludes_doctor_only_and_prioritizes_tier1():
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)
    embedder = LocalHashEmbeddingProvider()

    with Session() as db:
        doc_doc = KnowledgeDocument(
            disease_code="T2DM",
            title="医生专享指南",
            doc_type="GUIDELINE",
            authority_tier=1,
            evidence_level="A",
            publish_year=2026,
            audience_scope="DOCTOR_ONLY",
            status="ACTIVE",
            source_type="UPLOAD",
            content_hash="h1",
            raw_content="SGLT2抑制剂一线联合方案",
        )
        doc_pat = KnowledgeDocument(
            disease_code="T2DM",
            title="患者低血糖科普",
            doc_type="PATIENT_EDUCATION",
            authority_tier=2,
            evidence_level="B",
            publish_year=2026,
            audience_scope="PATIENT_FRIENDLY",
            status="ACTIVE",
            source_type="UPLOAD",
            content_hash="h2",
            raw_content="低血糖发生时应立即口服15克葡萄糖。",
        )
        doc_inactive = KnowledgeDocument(
            disease_code="T2DM",
            title="待审文献",
            doc_type="LITERATURE",
            authority_tier=3,
            evidence_level="C",
            publish_year=2026,
            audience_scope="BOTH",
            status="PENDING_REVIEW",
            source_type="PUBMED",
            content_hash="h3",
            raw_content="低血糖机制研究。",
        )
        db.add_all([doc_doc, doc_pat, doc_inactive])
        db.flush()

        for d, txt in [
            (doc_doc, "SGLT2抑制剂联合用药与低血糖管理"),
            (doc_pat, "低血糖发生时立即口服15克葡萄糖"),
            (doc_inactive, "低血糖待审内容"),
        ]:
            vec = embedder.embed(txt)
            db.add(
                KnowledgeChunk(
                    document_id=d.id,
                    chunk_index=0,
                    section_path=d.title,
                    content=txt,
                    embedding_model_id=embedder.model_id,
                    embedding_dim=embedder.dim,
                    embedding_json=json.dumps(vec),
                )
            )
        db.commit()

        retriever = HybridRetriever(embedder)
        patient_hits = retriever.search(db, "低血糖怎么办", disease_code="T2DM", caller_role="PATIENT", top_k=5)
        assert len(patient_hits) == 1
        assert patient_hits[0].document_id == doc_pat.id
        assert patient_hits[0].audience_scope == "PATIENT_FRIENDLY"

        # Case-insensitivity & whitespace tolerance for caller_role
        patient_hits_lower = retriever.search(db, "低血糖怎么办", disease_code="T2DM", caller_role="  patient  ", top_k=5)
        assert len(patient_hits_lower) == 1
        assert patient_hits_lower[0].document_id == doc_pat.id

        doctor_hits = retriever.search(db, "低血糖 SGLT2", disease_code="T2DM", caller_role="DOCTOR", top_k=5)
        assert {h.document_id for h in doctor_hits} == {doc_doc.id, doc_pat.id}
        assert doctor_hits[0].authority_tier == 1


def test_top_k_validation_and_edge_cases():
    embedder = LocalHashEmbeddingProvider()
    retriever = HybridRetriever(embedder)
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    with Session() as db:
        with pytest.raises(ValueError, match="top_k"):
            retriever.search(db, "query", disease_code="T2DM", top_k=0)

        with pytest.raises(ValueError, match="top_k"):
            retriever.search(db, "query", disease_code="T2DM", top_k=-1)

        empty_results = retriever.search(db, "query", disease_code="NONEXISTENT", top_k=5)
        assert empty_results == []


def test_local_hash_embedding_provider_properties():
    embedder = LocalHashEmbeddingProvider(dim=128)
    assert embedder.dim == 128
    assert embedder.model_id == "local-hash-384"

    # Empty text returns zero vector
    zero_vec = embedder.embed("")
    assert len(zero_vec) == 128
    assert all(v == 0.0 for v in zero_vec)

    # Whitespace/punctuation without matching tokens
    punct_vec = embedder.embed("   ... ??? ")
    assert all(v == 0.0 for v in punct_vec)

    # Deterministic output
    v1 = embedder.embed("二甲双胍降糖治疗指南")
    v2 = embedder.embed("二甲双胍降糖治疗指南")
    assert v1 == v2
    assert len(v1) == 128

    # L2 normalized vector length approximately 1.0
    norm = sum(x * x for x in v1) ** 0.5
    assert abs(norm - 1.0) < 1e-3


def test_cosine_similarity_edge_cases():
    assert cosine_similarity([], []) == 0.0
    assert cosine_similarity([1.0, 0.0], [1.0]) == 0.0
    assert cosine_similarity([0.0, 0.0], [0.0, 0.0]) == 0.0

    v1 = [1.0, 0.0, 0.0]
    v2 = [1.0, 0.0, 0.0]
    assert abs(cosine_similarity(v1, v2) - 1.0) < 1e-5

    v_ortho = [0.0, 1.0, 0.0]
    assert abs(cosine_similarity(v1, v_ortho)) < 1e-5


def test_non_active_and_cross_disease_exclusion():
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)
    embedder = LocalHashEmbeddingProvider()

    with Session() as db:
        # Document with REJECTED status
        doc_rejected = KnowledgeDocument(
            disease_code="T2DM",
            title="被拒绝文档",
            doc_type="GUIDELINE",
            authority_tier=1,
            evidence_level="A",
            publish_year=2026,
            audience_scope="BOTH",
            status="REJECTED",
            source_type="UPLOAD",
            content_hash="rej1",
            raw_content="错误信息",
        )
        # Document for another disease (HTN)
        doc_htn = KnowledgeDocument(
            disease_code="HTN",
            title="高血压治疗指南",
            doc_type="GUIDELINE",
            authority_tier=1,
            evidence_level="A",
            publish_year=2026,
            audience_scope="BOTH",
            status="ACTIVE",
            source_type="UPLOAD",
            content_hash="htn1",
            raw_content="降压药一线用药",
        )
        db.add_all([doc_rejected, doc_htn])
        db.flush()

        for d, txt in [(doc_rejected, "错误信息正文"), (doc_htn, "降压药一线联合治疗")]:
            vec = embedder.embed(txt)
            db.add(
                KnowledgeChunk(
                    document_id=d.id,
                    chunk_index=0,
                    section_path=d.title,
                    content=txt,
                    embedding_model_id=embedder.model_id,
                    embedding_dim=embedder.dim,
                    embedding_json=json.dumps(vec),
                )
            )
        db.commit()

        retriever = HybridRetriever(embedder)
        # Searching for T2DM should find neither rejected nor HTN
        hits = retriever.search(db, "降压药 错误", disease_code="T2DM", caller_role="DOCTOR", top_k=5)
        assert hits == []

        # Searching for HTN finds the active HTN doc
        htn_hits = retriever.search(db, "降压药", disease_code="HTN", caller_role="DOCTOR", top_k=5)
        assert len(htn_hits) == 1
        assert htn_hits[0].document_id == doc_htn.id


def test_knowledge_package_exports_retriever_and_embeddings():
    import app.knowledge as pkg

    assert hasattr(pkg, "EmbeddingProvider")
    assert hasattr(pkg, "LocalHashEmbeddingProvider")
    assert hasattr(pkg, "cosine_similarity")
    assert hasattr(pkg, "RetrievedChunk")
    assert hasattr(pkg, "HybridRetriever")

