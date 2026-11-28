import os
from pathlib import Path
from alembic import command
from alembic.config import Config
from fastapi.testclient import TestClient
import pytest
from sqlalchemy import create_engine, inspect
from sqlalchemy.exc import IntegrityError

from app.db import build_engine, create_session_factory, init_sqlite_schema
from app.knowledge.models import (
    KnowledgeChunk,
    KnowledgeConflict,
    KnowledgeDocument,
)
from app.main import app


def test_health_and_sqlite_knowledge_schema():
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    tables = set(inspect(engine).get_table_names())
    assert {
        "knowledge_document",
        "knowledge_chunk",
        "sync_subscription",
        "sync_job_run",
        "knowledge_conflict",
    }.issubset(tables)

    client = TestClient(app)
    resp = client.get("/api/ai/v1/health")
    assert resp.status_code == 200
    assert resp.json()["status"] == "UP"


def test_cascade_persistence_and_conflict_uniqueness():
    engine = build_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    with Session() as db:
        doc = KnowledgeDocument(
            disease_code="T2DM",
            title="指南测试文档",
            doc_type="GUIDELINE",
            content_hash="hash_001",
            raw_content="指南正文内容",
        )
        chunk = KnowledgeChunk(
            chunk_index=0,
            section_path="指南测试文档 > 第一章",
            content="切片内容001",
            embedding_model_id="local-hash-384",
            embedding_dim=384,
            embedding_json="[]",
        )
        doc.chunks.append(chunk)
        db.add(doc)
        db.commit()

        doc_id = doc.id
        chunk_id = chunk.id
        assert doc_id is not None
        assert chunk_id is not None

        # 验证持久化生效
        queried_chunk = db.get(KnowledgeChunk, chunk_id)
        assert queried_chunk is not None
        assert queried_chunk.document_id == doc_id

        # 验证级联删除：删除文档后其关联切片自动删除
        db.delete(doc)
        db.commit()
        assert db.get(KnowledgeChunk, chunk_id) is None

        # 验证 uq_conflict_pair 唯一键约束
        doc1 = KnowledgeDocument(
            disease_code="T2DM",
            title="文档A",
            doc_type="GUIDELINE",
            content_hash="hash_a",
            raw_content="内容A",
        )
        doc2 = KnowledgeDocument(
            disease_code="T2DM",
            title="文档B",
            doc_type="LITERATURE",
            content_hash="hash_b",
            raw_content="内容B",
        )
        db.add_all([doc1, doc2])
        db.commit()

        conflict1 = KnowledgeConflict(
            disease_code="T2DM",
            new_document_id=doc1.id,
            existing_document_id=doc2.id,
            conflict_type="FRONTIER_ALERT",
            summary="冲突描述1",
        )
        db.add(conflict1)
        db.commit()

        conflict2 = KnowledgeConflict(
            disease_code="T2DM",
            new_document_id=doc1.id,
            existing_document_id=doc2.id,
            conflict_type="SUPERSEDE_CANDIDATE",
            summary="冲突描述2（重复对）",
        )
        db.add(conflict2)
        with pytest.raises(IntegrityError):
            db.commit()
        db.rollback()


def test_alembic_env_and_migration_specs(monkeypatch, capsys):
    # 验证 alembic/env.py 包含环境变量与动态设置支持
    env_path = Path(__file__).resolve().parent.parent / "alembic" / "env.py"
    env_text = env_path.read_text(encoding="utf-8")
    assert "YFX_AI_DATABASE_URL" in env_text
    assert "settings.database_url" in env_text

    # 验证 0001 迁移脚本包含 uq_conflict_pair 唯一键约束
    migration_path = Path(__file__).resolve().parent.parent / "alembic" / "versions" / "0001_init_knowledge_schema.py"
    migration_text = migration_path.read_text(encoding="utf-8")
    assert "uq_conflict_pair" in migration_text
    assert 'UniqueConstraint("new_document_id", "existing_document_id", name="uq_conflict_pair")' in migration_text

    # 验证 Alembic 离线模式执行成功并在生成的 DDL 中包含 uq_conflict_pair
    custom_url = "postgresql+psycopg://ci_user:ci_pass@ci_host:5432/ci_db"
    monkeypatch.setenv("YFX_AI_DATABASE_URL", custom_url)
    ini_path = str(Path(__file__).resolve().parent.parent / "alembic.ini")
    cfg = Config(ini_path)
    command.upgrade(cfg, "head", sql=True)
    captured = capsys.readouterr()
    assert "CONSTRAINT uq_conflict_pair UNIQUE (new_document_id, existing_document_id)" in captured.out
