"""初始化 knowledge 专病知识库 schema 及数据表。

Revision ID: 0001
Revises:
Create Date: 2026-11-29
"""
from alembic import op
import sqlalchemy as sa

revision = "0001"
down_revision = None
branch_labels = None
depends_on = None


def upgrade() -> None:
    """升级数据库结构，创建 knowledge schema 与表。"""
    op.execute("CREATE SCHEMA IF NOT EXISTS knowledge")
    op.execute("CREATE EXTENSION IF NOT EXISTS vector")
    op.create_table(
        "knowledge_document",
        sa.Column("id", sa.Integer(), primary_key=True),
        sa.Column("disease_code", sa.String(32), nullable=False),
        sa.Column("title", sa.String(512), nullable=False),
        sa.Column("doc_type", sa.String(32), nullable=False),
        sa.Column("authority_tier", sa.Integer(), nullable=False),
        sa.Column("evidence_level", sa.String(32), nullable=False),
        sa.Column("publish_year", sa.Integer(), nullable=False),
        sa.Column("audience_scope", sa.String(32), nullable=False),
        sa.Column("status", sa.String(32), nullable=False),
        sa.Column("source_type", sa.String(32), nullable=False),
        sa.Column("source_url", sa.String(1024), nullable=True),
        sa.Column("pmid", sa.String(32), nullable=True, unique=True),
        sa.Column("doi", sa.String(128), nullable=True),
        sa.Column("content_hash", sa.String(64), nullable=False, unique=True),
        sa.Column("raw_content", sa.Text(), nullable=False),
        sa.Column("doctor_summary", sa.Text(), nullable=True),
        sa.Column("patient_summary", sa.Text(), nullable=True),
        sa.Column("pico_json", sa.Text(), nullable=False),
        sa.Column("triage_reason", sa.Text(), nullable=True),
        sa.Column("created_at", sa.DateTime(), nullable=False),
        schema="knowledge",
    )
    op.create_table(
        "knowledge_chunk",
        sa.Column("id", sa.Integer(), primary_key=True),
        sa.Column("document_id", sa.Integer(), sa.ForeignKey("knowledge.knowledge_document.id", ondelete="CASCADE"), nullable=False),
        sa.Column("chunk_index", sa.Integer(), nullable=False),
        sa.Column("section_path", sa.String(512), nullable=False),
        sa.Column("page_number", sa.Integer(), nullable=True),
        sa.Column("content", sa.Text(), nullable=False),
        sa.Column("embedding_model_id", sa.String(64), nullable=False),
        sa.Column("embedding_dim", sa.Integer(), nullable=False),
        sa.Column("embedding_json", sa.Text(), nullable=False),
        schema="knowledge",
    )
    op.create_table(
        "sync_subscription",
        sa.Column("id", sa.Integer(), primary_key=True),
        sa.Column("disease_code", sa.String(32), nullable=False),
        sa.Column("connector_type", sa.String(32), nullable=False),
        sa.Column("query_or_url", sa.String(1024), nullable=False),
        sa.Column("cron_expr", sa.String(64), nullable=False),
        sa.Column("max_items", sa.Integer(), nullable=False),
        sa.Column("last_cursor", sa.String(128), nullable=True),
        sa.Column("enabled", sa.Integer(), nullable=False),
        schema="knowledge",
    )
    op.create_table(
        "sync_job_run",
        sa.Column("id", sa.Integer(), primary_key=True),
        sa.Column("subscription_id", sa.Integer(), sa.ForeignKey("knowledge.sync_subscription.id", ondelete="CASCADE"), nullable=False),
        sa.Column("status", sa.String(32), nullable=False),
        sa.Column("fetched_count", sa.Integer(), nullable=False),
        sa.Column("ingested_count", sa.Integer(), nullable=False),
        sa.Column("error_message", sa.Text(), nullable=True),
        sa.Column("started_at", sa.DateTime(), nullable=False),
        sa.Column("finished_at", sa.DateTime(), nullable=True),
        schema="knowledge",
    )
    op.create_table(
        "knowledge_conflict",
        sa.Column("id", sa.Integer(), primary_key=True),
        sa.Column("disease_code", sa.String(32), nullable=False),
        sa.Column("new_document_id", sa.Integer(), sa.ForeignKey("knowledge.knowledge_document.id", ondelete="CASCADE"), nullable=False),
        sa.Column("existing_document_id", sa.Integer(), sa.ForeignKey("knowledge.knowledge_document.id", ondelete="CASCADE"), nullable=False),
        sa.Column("conflict_type", sa.String(32), nullable=False),
        sa.Column("summary", sa.Text(), nullable=False),
        sa.Column("resolution_status", sa.String(32), nullable=False),
        sa.Column("created_at", sa.DateTime(), nullable=False),
        sa.UniqueConstraint("new_document_id", "existing_document_id", name="uq_conflict_pair"),
        schema="knowledge",
    )


def downgrade() -> None:
    """回滚数据库结构。"""
    for tbl in ["knowledge_conflict", "sync_job_run", "sync_subscription", "knowledge_chunk", "knowledge_document"]:
        op.drop_table(tbl, schema="knowledge")
