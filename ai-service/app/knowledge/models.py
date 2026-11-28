"""专病知识库数据表 ORM 模型定义。"""

from datetime import datetime
from sqlalchemy import DateTime, ForeignKey, Integer, String, Text, UniqueConstraint
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db import Base


class KnowledgeDocument(Base):
    """知识文档实体表，存储临床指南、文献、患者科普等原始信息与审核摘要。"""

    __tablename__ = "knowledge_document"
    __table_args__ = {"schema": "knowledge"}

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    disease_code: Mapped[str] = mapped_column(String(32), nullable=False, index=True)
    title: Mapped[str] = mapped_column(String(512), nullable=False)
    doc_type: Mapped[str] = mapped_column(String(32), nullable=False)
    authority_tier: Mapped[int] = mapped_column(Integer, nullable=False, default=3)
    evidence_level: Mapped[str] = mapped_column(String(32), nullable=False, default="C")
    publish_year: Mapped[int] = mapped_column(Integer, nullable=False, default=2026)
    audience_scope: Mapped[str] = mapped_column(String(32), nullable=False, default="DOCTOR_ONLY")
    status: Mapped[str] = mapped_column(String(32), nullable=False, default="ACTIVE", index=True)
    source_type: Mapped[str] = mapped_column(String(32), nullable=False, default="UPLOAD")
    source_url: Mapped[str | None] = mapped_column(String(1024), nullable=True)
    pmid: Mapped[str | None] = mapped_column(String(32), nullable=True, unique=True)
    doi: Mapped[str | None] = mapped_column(String(128), nullable=True)
    content_hash: Mapped[str] = mapped_column(String(64), nullable=False, unique=True)
    raw_content: Mapped[str] = mapped_column(Text, nullable=False, default="")
    doctor_summary: Mapped[str | None] = mapped_column(Text, nullable=True)
    patient_summary: Mapped[str | None] = mapped_column(Text, nullable=True)
    pico_json: Mapped[str] = mapped_column(Text, nullable=False, default="{}")
    triage_reason: Mapped[str | None] = mapped_column(Text, nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, nullable=False, default=datetime.utcnow)

    chunks: Mapped[list["KnowledgeChunk"]] = relationship(back_populates="document", cascade="all, delete-orphan")


class KnowledgeChunk(Base):
    """知识文档切片表，存储结构化章节路径、正文内容以及向量表征。"""

    __tablename__ = "knowledge_chunk"
    __table_args__ = {"schema": "knowledge"}

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    document_id: Mapped[int] = mapped_column(ForeignKey("knowledge.knowledge_document.id", ondelete="CASCADE"), nullable=False, index=True)
    chunk_index: Mapped[int] = mapped_column(Integer, nullable=False)
    section_path: Mapped[str] = mapped_column(String(512), nullable=False, default="Root")
    page_number: Mapped[int | None] = mapped_column(Integer, nullable=True)
    content: Mapped[str] = mapped_column(Text, nullable=False)
    embedding_model_id: Mapped[str] = mapped_column(String(64), nullable=False)
    embedding_dim: Mapped[int] = mapped_column(Integer, nullable=False)
    embedding_json: Mapped[str] = mapped_column(Text, nullable=False)

    document: Mapped["KnowledgeDocument"] = relationship(back_populates="chunks")


class SyncSubscription(Base):
    """多源知识自动同步订阅配置表。"""

    __tablename__ = "sync_subscription"
    __table_args__ = {"schema": "knowledge"}

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    disease_code: Mapped[str] = mapped_column(String(32), nullable=False, index=True)
    connector_type: Mapped[str] = mapped_column(String(32), nullable=False)
    query_or_url: Mapped[str] = mapped_column(String(1024), nullable=False)
    cron_expr: Mapped[str] = mapped_column(String(64), nullable=False, default="0 2 * * 1")
    max_items: Mapped[int] = mapped_column(Integer, nullable=False, default=20)
    last_cursor: Mapped[str | None] = mapped_column(String(128), nullable=True)
    enabled: Mapped[int] = mapped_column(Integer, nullable=False, default=1)


class SyncJobRun(Base):
    """同步任务执行记录表。"""

    __tablename__ = "sync_job_run"
    __table_args__ = {"schema": "knowledge"}

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    subscription_id: Mapped[int] = mapped_column(ForeignKey("knowledge.sync_subscription.id", ondelete="CASCADE"), nullable=False)
    status: Mapped[str] = mapped_column(String(32), nullable=False, default="RUNNING")
    fetched_count: Mapped[int] = mapped_column(Integer, nullable=False, default=0)
    ingested_count: Mapped[int] = mapped_column(Integer, nullable=False, default=0)
    error_message: Mapped[str | None] = mapped_column(Text, nullable=True)
    started_at: Mapped[datetime] = mapped_column(DateTime, nullable=False, default=datetime.utcnow)
    finished_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)


class KnowledgeConflict(Base):
    """知识冲突记录表，用于捕获新入库文献与权威指南之间的意见分歧。"""

    __tablename__ = "knowledge_conflict"
    __table_args__ = (
        UniqueConstraint("new_document_id", "existing_document_id", name="uq_conflict_pair"),
        {"schema": "knowledge"},
    )

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    disease_code: Mapped[str] = mapped_column(String(32), nullable=False)
    new_document_id: Mapped[int] = mapped_column(ForeignKey("knowledge.knowledge_document.id", ondelete="CASCADE"), nullable=False)
    existing_document_id: Mapped[int] = mapped_column(ForeignKey("knowledge.knowledge_document.id", ondelete="CASCADE"), nullable=False)
    conflict_type: Mapped[str] = mapped_column(String(32), nullable=False)
    summary: Mapped[str] = mapped_column(Text, nullable=False)
    resolution_status: Mapped[str] = mapped_column(String(32), nullable=False, default="PENDING")
    created_at: Mapped[datetime] = mapped_column(DateTime, nullable=False, default=datetime.utcnow)
