# Milestone 2: Multi-Source Knowledge Pipeline & Knowledge Curation Agent Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the Python FastAPI `ai-service` knowledge pipeline (`ai-service/app/knowledge/` & `ai-service/app/curation/`), covering `knowledge` schema models & Alembic migrations, multi-format document parsing & section-aware chunking, multi-source connectors (PubMed/PMC, RSS/Web watcher, ClinicalTrials/ChiCTR/regulatory, watch folder, URL & template importer), `authority_tier`-weighted hybrid retrieval with strict audience isolation, and the Knowledge Curation Agent (Auto-Triage, PICO synthesis, Tier-aware conflict detection).

**Architecture:** `ai-service` owns the `knowledge` PostgreSQL schema (via Alembic) and exposes FastAPI endpoints under `/api/ai/v1/knowledge/*`. Local tests run offline against SQLite + mocked HTTP (`respx` / `httpx.MockTransport`) + deterministic embedding/LLM test doubles, while production connects to PostgreSQL 16 (`pgvector` + `tsvector`) and Anthropic Claude (`claude-opus-5-5`).

**Tech Stack:** Python `3.11`, `uv`, FastAPI, SQLAlchemy `2.0`, Alembic, Pydantic `v2`, `httpx` (for PubMed/RSS/URL connectors), `pymupdf` (`fitz`), `python-docx`, `openpyxl`, `anthropic>=1.0.0`, `pgvector`, `pytest`.

## Global Constraints

- **Database Schema Isolation**: All knowledge tables belong to `knowledge` schema (`knowledge_document`, `knowledge_chunk`, `sync_subscription`, `sync_job_run`, `knowledge_conflict`). SQLAlchemy models support both PostgreSQL (`schema="knowledge"`) and SQLite test databases via `schema_translate_map={"knowledge": None}`.
- **Audience & Authority Rules**: Every document carries `authority_tier` (`1`, `2`, `3`), `audience_scope` (`DOCTOR_ONLY`, `PATIENT_FRIENDLY`, `BOTH`), and `status` (`ACTIVE`, `PENDING_REVIEW`, `REJECTED`, `SUPERSEDED`). Patient-scoped retrieval MUST strictly exclude `DOCTOR_ONLY` and non-`ACTIVE` documents.
- **Tier Conflict Rule**: Tier 2/3 new literature conflicting with an active Tier 1 guideline creates a `FRONTIER_ALERT` conflict record and MUST NEVER auto-supersede the Tier 1 guideline. Same-or-higher Tier updates create a `SUPERSEDE_CANDIDATE` awaiting doctor confirmation.
- **Claude SDK Rule**: Native Anthropic calls must use official `anthropic` SDK (`claude-opus-5-5`, `thinking={"type": "adaptive"}`, `output_config={"effort": "high"}`, refusal handling + `fallbacks="default"` via `client.beta.messages.create(..., betas=["server-side-fallback-2026-07-01"], fallbacks="default")`). Never use `budget_tokens` or assistant prefill.
- **Spec Reference**: `docs/superpowers/specs/2026-11-28-specialty-disease-agent-design.md` (§4 & §9 M2)

---

### Task 1: `ai-service` Skeleton, Settings & `knowledge` Schema Models / Alembic

**Files:**
- Create: `ai-service/pyproject.toml`
- Create: `ai-service/app/__init__.py`
- Create: `ai-service/app/config.py`
- Create: `ai-service/app/db.py`
- Create: `ai-service/app/main.py`
- Create: `ai-service/app/knowledge/__init__.py`
- Create: `ai-service/app/knowledge/models.py`
- Create: `ai-service/alembic.ini`
- Create: `ai-service/alembic/env.py`
- Create: `ai-service/alembic/versions/0001_init_knowledge_schema.py`
- Test: `ai-service/tests/test_health_and_models.py`

**Interfaces:**
- Produces: `Settings`, `get_db`, `create_session_factory`, ORM models (`KnowledgeDocument`, `KnowledgeChunk`, `SyncSubscription`, `SyncJobRun`, `KnowledgeConflict`), FastAPI `app`, `/api/ai/v1/health`.

- [ ] **Step 1: Write `ai-service/pyproject.toml`**

```toml
[project]
name = "yfx-ai-service"
version = "0.1.0"
requires-python = ">=3.11"
dependencies = [
    "fastapi>=0.115.0",
    "uvicorn[standard]>=0.32.0",
    "sqlalchemy>=2.0.35",
    "alembic>=1.13.3",
    "pydantic>=2.9.0",
    "pydantic-settings>=2.5.0",
    "httpx>=0.27.2",
    "pymupdf>=1.24.10",
    "python-docx>=1.1.2",
    "openpyxl>=3.1.5",
    "anthropic>=1.0.0",
    "pgvector>=0.3.5",
    "psycopg[binary]>=3.2.0",
    "python-multipart>=0.0.12",
]

[dependency-groups]
dev = [
    "pytest>=8.3.0",
]

[tool.pytest.ini_options]
pythonpath = ["."]
testpaths = ["tests"]
```

- [ ] **Step 2: Write failing test `ai-service/tests/test_health_and_models.py`**

```python
from fastapi.testclient import TestClient
from sqlalchemy import create_engine, inspect

from app.db import init_sqlite_schema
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
```

- [ ] **Step 3: Run test to verify it fails**

Run: `uv run --directory ai-service pytest tests/test_health_and_models.py -v`
Expected: FAIL (`ModuleNotFoundError: No module named 'app'`).

- [ ] **Step 4: Implement `config.py`, `db.py`, `models.py`, `main.py`, and Alembic migration**

`ai-service/app/config.py`:
```python
from pydantic_settings import BaseSettings


class Settings(BaseSettings):
    database_url: str = "sqlite:///./yfx_ai_dev.db"
    core_service_url: str = "http://localhost:8081"
    internal_service_token: str = "dev-internal-token-change-me"
    anthropic_model_primary: str = "claude-opus-5-5"
    anthropic_model_fast: str = "claude-haiku-5-5"
    embedding_model_id: str = "local-hash-384"
    embedding_dim: int = 384
    watch_folder_dir: str = "./watch_inbox"
    ncbi_api_key: str | None = None

    model_config = {"env_prefix": "YFX_AI_"}


settings = Settings()
```

`ai-service/app/db.py`:
```python
from collections.abc import Generator
from sqlalchemy import create_engine, event
from sqlalchemy.engine import Engine
from sqlalchemy.orm import DeclarativeBase, Session, sessionmaker

from app.config import settings


class Base(DeclarativeBase):
    pass


def build_engine(database_url: str | None = None) -> Engine:
    url = database_url or settings.database_url
    is_sqlite = url.startswith("sqlite")
    connect_args = {"check_same_thread": False} if is_sqlite else {}
    engine = create_engine(url, connect_args=connect_args, future=True)
    if is_sqlite:
        engine = engine.execution_options(schema_translate_map={"knowledge": None, "agent": None})
        @event.listens_for(engine, "connect")
        def _fk_pragma(dbapi_conn, _record):
            dbapi_conn.execute("PRAGMA foreign_keys=ON")
    return engine


def init_sqlite_schema(engine: Engine) -> None:
    import app.knowledge.models  # noqa: F401
    Base.metadata.create_all(bind=engine)


def create_session_factory(engine: Engine) -> sessionmaker[Session]:
    return sessionmaker(bind=engine, autoflush=False, autocommit=False, expire_on_commit=False)


_default_engine = build_engine()
SessionLocal = create_session_factory(_default_engine)


def get_db() -> Generator[Session, None, None]:
    db = SessionLocal()
    try:
        yield db
    finally:
        db.close()
```

`ai-service/app/knowledge/models.py`:
```python
from datetime import datetime
from sqlalchemy import DateTime, ForeignKey, Integer, String, Text, UniqueConstraint
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db import Base


class KnowledgeDocument(Base):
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
```

`ai-service/app/main.py`:
```python
from fastapi import FastAPI
from app.db import _default_engine, init_sqlite_schema
from app.config import settings

app = FastAPI(title="YFX AI & Knowledge Service", version="0.1.0")

if settings.database_url.startswith("sqlite"):
    init_sqlite_schema(_default_engine)


@app.get("/api/ai/v1/health")
def health() -> dict[str, str]:
    return {"status": "UP", "service": "ai-service"}
```

`ai-service/alembic.ini` & `ai-service/alembic/env.py` & `0001_init_knowledge_schema.py`:
```ini
# ai-service/alembic.ini
[alembic]
script_location = alembic
sqlalchemy.url = postgresql+psycopg://yfx:yfx_dev_pass@localhost:5432/yfx_platform
```

```python
# ai-service/alembic/env.py
from alembic import context
from sqlalchemy import engine_from_config, pool
from app.db import Base
import app.knowledge.models  # noqa: F401

config = context.config
target_metadata = Base.metadata


def run_migrations_offline() -> None:
    context.configure(url=config.get_main_option("sqlalchemy.url"), target_metadata=target_metadata, literal_binds=True, include_schemas=True)
    with context.begin_transaction():
        context.run_migrations()


def run_migrations_online() -> None:
    connectable = engine_from_config(config.get_section(config.config_ini_section, {}), prefix="sqlalchemy.", poolclass=pool.NullPool)
    with connectable.connect() as connection:
        context.configure(connection=connection, target_metadata=target_metadata, include_schemas=True, version_table_schema="knowledge")
        with context.begin_transaction():
            context.run_migrations()


if context.is_offline_mode():
    run_migrations_offline()
else:
    run_migrations_online()
```

```python
# ai-service/alembic/versions/0001_init_knowledge_schema.py
"""init knowledge schema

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
        schema="knowledge",
    )


def downgrade() -> None:
    for tbl in ["knowledge_conflict", "sync_job_run", "sync_subscription", "knowledge_chunk", "knowledge_document"]:
        op.drop_table(tbl, schema="knowledge")
```

- [ ] **Step 5: Run test to verify it passes and commit**

Run: `uv run --directory ai-service pytest tests/test_health_and_models.py -v`
Expected: PASS

```bash
git add ai-service/
git commit -m "feat(ai): bootstrap ai-service skeleton and knowledge schema models"
```

---

### Task 2: Document Parsers, Template Importer & Section-Aware Chunker

**Files:**
- Create: `ai-service/app/knowledge/parser.py`
- Create: `ai-service/app/knowledge/chunker.py`
- Test: `ai-service/tests/test_parser_and_chunker.py`

**Interfaces:**
- Produces: `ParsedDocument(title, sections: list[ParsedSection], raw_text, content_hash)`, `parse_bytes(filename, content) -> ParsedDocument`, `parse_qa_excel(content) -> list[dict]`, `chunk_document(parsed, max_tokens=600, overlap_tokens=80) -> list[ChunkPayload]`.

- [ ] **Step 1: Write failing `ai-service/tests/test_parser_and_chunker.py`**

```python
import io
import docx
import fitz
import openpyxl

from app.knowledge.chunker import chunk_document
from app.knowledge.parser import parse_bytes, parse_qa_excel


def test_markdown_section_path_and_chunking():
    md = "# 2型糖尿病指南\n## 血糖控制目标\n" + ("空腹血糖目标为4.4-7.0mmol/L。" * 80) + "\n### 老年患者\n适当放宽HbA1c目标至7.5%-8.0%。"
    parsed = parse_bytes("t2dm.md", md.encode("utf-8"))
    assert len(parsed.sections) >= 2
    chunks = chunk_document(parsed, max_words=120, overlap_words=20)
    assert len(chunks) >= 2
    assert any("2型糖尿病指南 > 血糖控制目标" in c.section_path for c in chunks)
    assert any("老年患者" in c.section_path for c in chunks)


def test_pdf_and_docx_and_excel_template_parsing():
    pdf_doc = fitz.open()
    page = pdf_doc.new_page()
    page.insert_text((72, 72), "Hypertension Guideline 2026\nTarget BP < 130/80 mmHg")
    pdf_bytes = pdf_doc.tobytes()
    parsed_pdf = parse_bytes("htn.pdf", pdf_bytes)
    assert "Target BP < 130/80 mmHg" in parsed_pdf.raw_text
    assert parsed_pdf.sections[0].page_number == 1

    word_doc = docx.Document()
    word_doc.add_heading("随访规范", level=1)
    word_doc.add_paragraph("每日监测晨起血压。")
    buf = io.BytesIO()
    word_doc.save(buf)
    parsed_docx = parse_bytes("guide.docx", buf.getvalue())
    assert "每日监测晨起血压" in parsed_docx.raw_text

    wb = openpyxl.Workbook()
    ws = wb.active
    ws.append(["disease_code", "audience_scope", "question", "answer"])
    ws.append(["T2DM", "PATIENT_FRIENDLY", "低血糖怎么办", "立即补充15g快速升糖碳水并在15分钟后复测血糖。"])
    xbuf = io.BytesIO()
    wb.save(xbuf)
    qa_rows = parse_qa_excel(xbuf.getvalue())
    assert len(qa_rows) == 1
    assert qa_rows[0]["disease_code"] == "T2DM"
```

- [ ] **Step 2: Run test to verify it fails**

Run: `uv run --directory ai-service pytest tests/test_parser_and_chunker.py -v`
Expected: FAIL (`ModuleNotFoundError`).

- [ ] **Step 3: Implement `parser.py` and `chunker.py`**

`ai-service/app/knowledge/parser.py`:
```python
import hashlib
import io
import re
from dataclasses import dataclass
from pathlib import Path

import docx
import fitz
import openpyxl


@dataclass(frozen=True)
class ParsedSection:
    section_path: str
    content: str
    page_number: int | None = None


@dataclass(frozen=True)
class ParsedDocument:
    title: str
    sections: list[ParsedSection]
    raw_text: str
    content_hash: str


def compute_sha256(text: str) -> str:
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def _parse_markdown(text: str, default_title: str) -> ParsedDocument:
    stack: list[tuple[int, str]] = []
    sections: list[ParsedSection] = []
    buf: list[str] = []
    current_path = default_title

    for line in text.splitlines():
        m = re.match(r"^(#{1,6})\s+(.+)$", line.strip())
        if m:
            if buf:
                body = "\n".join(buf).strip()
                if body:
                    sections.append(ParsedSection(section_path=current_path, content=body))
                buf.clear()
            level = len(m.group(1))
            heading = m.group(2).strip()
            stack = [item for item in stack if item[0] < level]
            stack.append((level, heading))
            current_path = " > ".join(h for _, h in stack)
        else:
            buf.append(line)

    if buf:
        body = "\n".join(buf).strip()
        if body:
            sections.append(ParsedSection(section_path=current_path, content=body))

    if not sections and text.strip():
        sections.append(ParsedSection(section_path=default_title, content=text.strip()))

    title = stack[0][1] if stack else default_title
    return ParsedDocument(title=title, sections=sections, raw_text=text, content_hash=compute_sha256(text))


def _parse_pdf(data: bytes, default_title: str) -> ParsedDocument:
    doc = fitz.open(stream=data, filetype="pdf")
    sections: list[ParsedSection] = []
    all_pages: list[str] = []
    for idx, page in enumerate(doc, start=1):
        txt = page.get_text("text").strip()
        if txt:
            all_pages.append(txt)
            sections.append(ParsedSection(section_path=f"{default_title} > Page {idx}", content=txt, page_number=idx))
    raw = "\n\n".join(all_pages)
    return ParsedDocument(title=default_title, sections=sections, raw_text=raw, content_hash=compute_sha256(raw))


def _parse_docx(data: bytes, default_title: str) -> ParsedDocument:
    word_doc = docx.Document(io.BytesIO(data))
    sections: list[ParsedSection] = []
    current_path = default_title
    buf: list[str] = []
    all_lines: list[str] = []
    for para in word_doc.paragraphs:
        txt = para.text.strip()
        if not txt:
            continue
        all_lines.append(txt)
        style_name = para.style.name if para.style else ""
        if style_name.startswith("Heading"):
            if buf:
                sections.append(ParsedSection(section_path=current_path, content="\n".join(buf)))
                buf.clear()
            current_path = f"{default_title} > {txt}"
        else:
            buf.append(txt)
    if buf:
        sections.append(ParsedSection(section_path=current_path, content="\n".join(buf)))
    raw = "\n".join(all_lines)
    return ParsedDocument(title=default_title, sections=sections, raw_text=raw, content_hash=compute_sha256(raw))


def parse_bytes(filename: str, content: bytes) -> ParsedDocument:
    ext = Path(filename).suffix.lower()
    stem = Path(filename).stem
    if ext in {".md", ".markdown", ".txt"}:
        return _parse_markdown(content.decode("utf-8", errors="replace"), stem)
    if ext == ".pdf":
        return _parse_pdf(content, stem)
    if ext == ".docx":
        return _parse_docx(content, stem)
    raise ValueError(f"Unsupported knowledge file format: {ext}")


def parse_qa_excel(content: bytes) -> list[dict[str, str]]:
    wb = openpyxl.load_workbook(io.BytesIO(content), read_only=True, data_only=True)
    ws = wb.active
    rows = list(ws.iter_rows(values_only=True))
    if not rows:
        return []
    headers = [str(h).strip() if h is not None else "" for h in rows[0]]
    items: list[dict[str, str]] = []
    for row in rows[1:]:
        if not any(row):
            continue
        record = {headers[i]: (str(row[i]).strip() if i < len(row) and row[i] is not None else "") for i in range(len(headers))}
        if record.get("question") and record.get("answer"):
            items.append(record)
    return items
```

`ai-service/app/knowledge/chunker.py`:
```python
from dataclasses import dataclass
import re

from app.knowledge.parser import ParsedDocument


@dataclass(frozen=True)
class ChunkPayload:
    chunk_index: int
    section_path: str
    page_number: int | None
    content: str


def _tokenize_units(text: str) -> list[str]:
    # Split cleanly for both English words and CJK characters/clauses
    return re.findall(r"[A-Za-z0-9_.\-%/]+|[一-鿿]|[^\sA-Za-z0-9_一-鿿]+", text)


def chunk_document(parsed: ParsedDocument, max_words: int = 500, overlap_words: int = 80) -> list[ChunkPayload]:
    chunks: list[ChunkPayload] = []
    idx = 0
    step = max(1, max_words - overlap_words)
    for sec in parsed.sections:
        units = _tokenize_units(sec.content)
        if not units:
            continue
        if len(units) <= max_words:
            chunks.append(ChunkPayload(idx, sec.section_path, sec.page_number, sec.content))
            idx += 1
            continue
        pos = 0
        while pos < len(units):
            window = "".join(
                f" {u}" if (i > 0 and re.match(r"^[A-Za-z0-9]", u) and re.match(r"^[A-Za-z0-9]", units[pos + i - 1])) else u
                for i, u in enumerate(units[pos : pos + max_words])
            ).strip()
            if window:
                chunks.append(ChunkPayload(idx, sec.section_path, sec.page_number, window))
                idx += 1
            if pos + max_words >= len(units):
                break
            pos += step
    return chunks
```

- [ ] **Step 4: Run test to verify it passes and commit**

Run: `uv run --directory ai-service pytest tests/test_parser_and_chunker.py -v`
Expected: PASS

```bash
git add ai-service/app/knowledge/parser.py ai-service/app/knowledge/chunker.py ai-service/tests/test_parser_and_chunker.py
git commit -m "feat(ai): add multi-format knowledge parser, Excel QA importer, and section chunker"
```

---

### Task 3: Multi-Source Connectors (PubMed/PMC, RSS/Web, ClinicalTrials, Watch Folder, URL Importer)

**Files:**
- Create: `ai-service/app/knowledge/connectors.py`
- Test: `ai-service/tests/test_connectors.py`

**Interfaces:**
- Produces: `FetchedKnowledgeItem(title, raw_content, source_type, doc_type, authority_tier, evidence_level, publish_year, source_url, pmid, doi)`, `PubMedConnector.fetch_recent(...)`, `RssWebWatcher.fetch_feed(...)`, `ClinicalTrialsConnector.fetch_trials(...)`, `WatchFolderScanner.scan(...)`, `UrlImporter.fetch_url(...)`.

- [ ] **Step 1: Write failing `ai-service/tests/test_connectors.py`**

```python
import httpx

from app.knowledge.connectors import (
    ClinicalTrialsConnector,
    PubMedConnector,
    RssWebWatcher,
    UrlImporter,
    WatchFolderScanner,
)


def test_pubmed_connector_parses_esearch_and_efetch_xml():
    esearch_json = {"esearchresult": {"idlist": ["39000001"]}}
    efetch_xml = """<?xml version="1.0"?>
    <PubmedArticleSet>
      <PubmedArticle>
        <MedlineCitation>
          <PMID>39000001</PMID>
          <Article>
            <Journal><JournalIssue><PubDate><Year>2026</Year></PubDate></JournalIssue></Journal>
            <ArticleTitle>SGLT2 inhibitors in T2DM with CKD</ArticleTitle>
            <Abstract><AbstractText>Randomized trial showing 30% reduction in progression.</AbstractText></Abstract>
            <PublicationTypeList><PublicationType>Randomized Controlled Trial</PublicationType></PublicationTypeList>
          </Article>
        </MedlineCitation>
        <PubmedData><ArticleIdList><ArticleId IdType="doi">10.1000/test</ArticleId></ArticleIdList></PubmedData>
      </PubmedArticle>
    </PubmedArticleSet>"""

    def handler(req: httpx.Request) -> httpx.Response:
        if "esearch.fcgi" in str(req.url):
            return httpx.Response(200, json=esearch_json)
        if "efetch.fcgi" in str(req.url):
            return httpx.Response(200, text=efetch_xml)
        return httpx.Response(404)

    client = httpx.Client(transport=httpx.MockTransport(handler))
    items = PubMedConnector(http_client=client).fetch_recent("Type 2 Diabetes", max_items=5)
    assert len(items) == 1
    assert items[0].pmid == "39000001"
    assert items[0].authority_tier == 2
    assert "30% reduction" in items[0].raw_content


def test_rss_watcher_trials_url_importer_and_watch_folder(tmp_path):
    rss_xml = """<?xml version="1.0"?><rss><channel><item>
      <title>ADA 2026 Standards Update</title>
      <link>https://diabetesjournals.org/ada-2026</link>
      <description>Updated HbA1c targets for elderly adults.</description>
    </item></channel></rss>"""
    trials_json = {"studies": [{"protocolSection": {"identificationModule": {"nctId": "NCT06000001", "briefTitle": "Novel GLP-1 Trial"}, "statusModule": {"overallStatus": "RECRUITING"}, "descriptionModule": {"briefSummary": "Phase 3 study in T2DM."}}}]}

    def handler(req: httpx.Request) -> httpx.Response:
        url = str(req.url)
        if "rss" in url:
            return httpx.Response(200, text=rss_xml)
        if "clinicaltrials.gov" in url:
            return httpx.Response(200, json=trials_json)
        if "guide.html" in url:
            return httpx.Response(200, text="<html><title>ESC HTN</title><body><p>BP target &lt; 130/80.</p></body></html>", headers={"content-type": "text/html"})
        return httpx.Response(404)

    client = httpx.Client(transport=httpx.MockTransport(handler))
    rss_items = RssWebWatcher(http_client=client).fetch_feed("https://example.org/rss")
    assert len(rss_items) == 1 and rss_items[0].authority_tier == 1

    trial_items = ClinicalTrialsConnector(http_client=client).fetch_trials("Diabetes", max_items=3)
    assert len(trial_items) == 1 and "NCT06000001" in trial_items[0].title

    url_item = UrlImporter(http_client=client).fetch_url("https://example.org/guide.html", disease_code="HTN", authority_tier=1)
    assert "BP target" in url_item.raw_content

    (tmp_path / "local_guide.md").write_text("# 本地高血压指南\n建议限盐<5g/日。", encoding="utf-8")
    folder_items = WatchFolderScanner(tmp_path).scan()
    assert len(folder_items) == 1
```

- [ ] **Step 2: Run test to verify it fails**

Run: `uv run --directory ai-service pytest tests/test_connectors.py -v`
Expected: FAIL (`ModuleNotFoundError`).

- [ ] **Step 3: Implement `ai-service/app/knowledge/connectors.py`**

```python
from dataclasses import dataclass
from html import unescape
from pathlib import Path
import re
import xml.etree.ElementTree as ET

import httpx

from app.knowledge.parser import parse_bytes


@dataclass(frozen=True)
class FetchedKnowledgeItem:
    title: str
    raw_content: str
    source_type: str
    doc_type: str
    authority_tier: int
    evidence_level: str
    publish_year: int
    source_url: str | None = None
    pmid: str | None = None
    doi: str | None = None


class PubMedConnector:
    ESEARCH_URL = "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esearch.fcgi"
    EFETCH_URL = "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/efetch.fcgi"

    def __init__(self, http_client: httpx.Client | None = None, api_key: str | None = None) -> None:
        self._client = http_client or httpx.Client(timeout=20.0)
        self._api_key = api_key

    def fetch_recent(self, query: str, max_items: int = 10) -> list[FetchedKnowledgeItem]:
        params: dict[str, str | int] = {"db": "pubmed", "term": query, "retmax": max_items, "retmode": "json", "sort": "pub date"}
        if self._api_key:
            params["api_key"] = self._api_key
        search_resp = self._client.get(self.ESEARCH_URL, params=params)
        search_resp.raise_for_status()
        id_list = search_resp.json().get("esearchresult", {}).get("idlist", [])
        if not id_list:
            return []

        fetch_params: dict[str, str] = {"db": "pubmed", "id": ",".join(id_list), "retmode": "xml"}
        if self._api_key:
            fetch_params["api_key"] = self._api_key
        fetch_resp = self._client.get(self.EFETCH_URL, params=fetch_params)
        fetch_resp.raise_for_status()
        return self._parse_pubmed_xml(fetch_resp.text)

    @staticmethod
    def _parse_pubmed_xml(xml_text: str) -> list[FetchedKnowledgeItem]:
        root = ET.fromstring(xml_text)
        items: list[FetchedKnowledgeItem] = []
        for article in root.findall(".//PubmedArticle"):
            pmid = (article.findtext(".//MedlineCitation/PMID") or "").strip()
            title = "".join(article.find(".//ArticleTitle").itertext()).strip() if article.find(".//ArticleTitle") is not None else "Untitled"
            abstract_parts = ["".join(ab.itertext()).strip() for ab in article.findall(".//AbstractText")]
            abstract = "\n".join(p for p in abstract_parts if p)
            year_txt = article.findtext(".//PubDate/Year") or "2026"
            year = int(year_txt) if year_txt.isdigit() else 2026
            pub_types = [pt.text or "" for pt in article.findall(".//PublicationType")]
            doi = None
            for aid in article.findall(".//ArticleId"):
                if aid.attrib.get("IdType") == "doi" and aid.text:
                    doi = aid.text.strip()
            is_guideline = any("Guideline" in t for t in pub_types)
            is_rct_or_meta = any(k in t for t in pub_types for k in ("Randomized Controlled Trial", "Meta-Analysis"))
            tier = 1 if is_guideline else (2 if is_rct_or_meta else 3)
            ev = "A" if (is_guideline or is_rct_or_meta) else "B"
            items.append(
                FetchedKnowledgeItem(
                    title=title,
                    raw_content=f"{title}\n\n{abstract}".strip(),
                    source_type="PUBMED",
                    doc_type="GUIDELINE" if is_guideline else "LITERATURE",
                    authority_tier=tier,
                    evidence_level=ev,
                    publish_year=year,
                    source_url=f"https://pubmed.ncbi.nlm.nih.gov/{pmid}/" if pmid else None,
                    pmid=pmid or None,
                    doi=doi,
                )
            )
        return items


class RssWebWatcher:
    def __init__(self, http_client: httpx.Client | None = None) -> None:
        self._client = http_client or httpx.Client(timeout=20.0)

    def fetch_feed(self, feed_url: str) -> list[FetchedKnowledgeItem]:
        resp = self._client.get(feed_url)
        resp.raise_for_status()
        root = ET.fromstring(resp.text)
        items: list[FetchedKnowledgeItem] = []
        for entry in root.findall(".//item"):
            title = (entry.findtext("title") or "Guideline Update").strip()
            link = (entry.findtext("link") or feed_url).strip()
            desc = re.sub(r"<[^>]+>", " ", unescape(entry.findtext("description") or "")).strip()
            items.append(
                FetchedKnowledgeItem(
                    title=title,
                    raw_content=f"{title}\n\n{desc}".strip(),
                    source_type="RSS_WATCHER",
                    doc_type="GUIDELINE",
                    authority_tier=1,
                    evidence_level="A",
                    publish_year=2026,
                    source_url=link,
                )
            )
        return items


class ClinicalTrialsConnector:
    API_URL = "https://clinicaltrials.gov/api/v2/studies"

    def __init__(self, http_client: httpx.Client | None = None) -> None:
        self._client = http_client or httpx.Client(timeout=20.0)

    def fetch_trials(self, condition: str, max_items: int = 10) -> list[FetchedKnowledgeItem]:
        resp = self._client.get(self.API_URL, params={"query.cond": condition, "pageSize": max_items})
        resp.raise_for_status()
        items: list[FetchedKnowledgeItem] = []
        for study in resp.json().get("studies", []):
            ps = study.get("protocolSection", {})
            ident = ps.get("identificationModule", {})
            nct = ident.get("nctId", "")
            title = f"[{nct}] {ident.get('briefTitle', 'Clinical Trial')}".strip()
            summary = ps.get("descriptionModule", {}).get("briefSummary", "")
            status = ps.get("statusModule", {}).get("overallStatus", "")
            items.append(
                FetchedKnowledgeItem(
                    title=title,
                    raw_content=f"{title}\nStatus: {status}\n\n{summary}".strip(),
                    source_type="CLINICAL_TRIAL",
                    doc_type="TRIAL",
                    authority_tier=3,
                    evidence_level="B",
                    publish_year=2026,
                    source_url=f"https://clinicaltrials.gov/study/{nct}" if nct else None,
                )
            )
        return items


class UrlImporter:
    def __init__(self, http_client: httpx.Client | None = None) -> None:
        self._client = http_client or httpx.Client(timeout=20.0, follow_redirects=True)

    def fetch_url(self, url: str, disease_code: str, authority_tier: int = 1) -> FetchedKnowledgeItem:
        resp = self._client.get(url)
        resp.raise_for_status()
        ctype = resp.headers.get("content-type", "").lower()
        if "pdf" in ctype or url.lower().endswith(".pdf"):
            parsed = parse_bytes("imported.pdf", resp.content)
            return FetchedKnowledgeItem(
                title=parsed.title,
                raw_content=parsed.raw_content,
                source_type="URL_IMPORT",
                doc_type="GUIDELINE",
                authority_tier=authority_tier,
                evidence_level="A" if authority_tier == 1 else "B",
                publish_year=2026,
                source_url=url,
            )
        title_match = re.search(r"<title[^>]*>(.*?)</title>", resp.text, re.IGNORECASE | re.DOTALL)
        title = unescape(title_match.group(1)).strip() if title_match else f"{disease_code} Guideline"
        text = re.sub(r"<[^>]+>", " ", unescape(resp.text))
        text = re.sub(r"\s+", " ", text).strip()
        return FetchedKnowledgeItem(
            title=title,
            raw_content=text,
            source_type="URL_IMPORT",
            doc_type="GUIDELINE",
            authority_tier=authority_tier,
            evidence_level="A" if authority_tier == 1 else "B",
            publish_year=2026,
            source_url=url,
        )


class WatchFolderScanner:
    SUPPORTED_EXTS = {".pdf", ".md", ".markdown", ".txt", ".docx"}

    def __init__(self, folder: Path) -> None:
        self._folder = Path(folder)

    def scan(self) -> list[FetchedKnowledgeItem]:
        if not self._folder.exists():
            return []
        results: list[FetchedKnowledgeItem] = []
        for path in sorted(self._folder.iterdir()):
            if path.is_file() and path.suffix.lower() in self.SUPPORTED_EXTS:
                parsed = parse_bytes(path.name, path.read_bytes())
                results.append(
                    FetchedKnowledgeItem(
                        title=parsed.title,
                        raw_content=parsed.raw_content,
                        source_type="WATCH_FOLDER",
                        doc_type="GUIDELINE",
                        authority_tier=1,
                        evidence_level="A",
                        publish_year=2026,
                        source_url=str(path),
                    )
                )
        return results
```

- [ ] **Step 4: Run test to verify it passes and commit**

Run: `uv run --directory ai-service pytest tests/test_connectors.py -v`
Expected: PASS

```bash
git add ai-service/app/knowledge/connectors.py ai-service/tests/test_connectors.py
git commit -m "feat(ai): add PubMed, RSS/Web, ClinicalTrials, URL, and watch-folder connectors"
```

---

### Task 4: Embedding Provider Abstraction & Tier-Weighted Hybrid Retrieval

**Files:**
- Create: `ai-service/app/knowledge/embeddings.py`
- Create: `ai-service/app/knowledge/retriever.py`
- Test: `ai-service/tests/test_retriever.py`

**Interfaces:**
- Produces: `EmbeddingProvider` (protocol) + `LocalHashEmbeddingProvider(model_id="local-hash-384", dim=384)`, `HybridRetriever.search(db, query, disease_code, caller_role="DOCTOR", top_k=5) -> list[RetrievedChunk]`.

- [ ] **Step 1: Write failing `ai-service/tests/test_retriever.py`**

```python
import json
from sqlalchemy import create_engine

from app.db import create_session_factory, init_sqlite_schema
from app.knowledge.embeddings import LocalHashEmbeddingProvider
from app.knowledge.models import KnowledgeChunk, KnowledgeDocument
from app.knowledge.retriever import HybridRetriever


def test_patient_retrieval_excludes_doctor_only_and_prioritizes_tier1():
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)
    embedder = LocalHashEmbeddingProvider()

    with Session() as db:
        doc_doc = KnowledgeDocument(
            disease_code="T2DM", title="医生专享指南", doc_type="GUIDELINE",
            authority_tier=1, evidence_level="A", publish_year=2026,
            audience_scope="DOCTOR_ONLY", status="ACTIVE", source_type="UPLOAD",
            content_hash="h1", raw_content="SGLT2抑制剂一线联合方案",
        )
        doc_pat = KnowledgeDocument(
            disease_code="T2DM", title="患者低血糖科普", doc_type="PATIENT_EDUCATION",
            authority_tier=2, evidence_level="B", publish_year=2026,
            audience_scope="PATIENT_FRIENDLY", status="ACTIVE", source_type="UPLOAD",
            content_hash="h2", raw_content="低血糖发生时应立即口服15克葡萄糖。",
        )
        doc_inactive = KnowledgeDocument(
            disease_code="T2DM", title="待审文献", doc_type="LITERATURE",
            authority_tier=3, evidence_level="C", publish_year=2026,
            audience_scope="BOTH", status="PENDING_REVIEW", source_type="PUBMED",
            content_hash="h3", raw_content="低血糖机制研究。",
        )
        db.add_all([doc_doc, doc_pat, doc_inactive])
        db.flush()

        for d, txt in [(doc_doc, "SGLT2抑制剂联合用药与低血糖管理"), (doc_pat, "低血糖发生时立即口服15克葡萄糖"), (doc_inactive, "低血糖待审内容")]:
            vec = embedder.embed(txt)
            db.add(KnowledgeChunk(
                document_id=d.id, chunk_index=0, section_path=d.title,
                content=txt, embedding_model_id=embedder.model_id,
                embedding_dim=embedder.dim, embedding_json=json.dumps(vec),
            ))
        db.commit()

        retriever = HybridRetriever(embedder)
        patient_hits = retriever.search(db, "低血糖怎么办", disease_code="T2DM", caller_role="PATIENT", top_k=5)
        assert len(patient_hits) == 1
        assert patient_hits[0].document_id == doc_pat.id
        assert patient_hits[0].audience_scope == "PATIENT_FRIENDLY"

        doctor_hits = retriever.search(db, "低血糖 SGLT2", disease_code="T2DM", caller_role="DOCTOR", top_k=5)
        assert {h.document_id for h in doctor_hits} == {doc_doc.id, doc_pat.id}
        assert doctor_hits[0].authority_tier == 1
```

- [ ] **Step 2: Run test to verify it fails**

Run: `uv run --directory ai-service pytest tests/test_retriever.py -v`
Expected: FAIL (`ModuleNotFoundError`).

- [ ] **Step 3: Implement `embeddings.py` and `retriever.py`**

`ai-service/app/knowledge/embeddings.py`:
```python
import hashlib
import math
import re
from typing import Protocol


class EmbeddingProvider(Protocol):
    model_id: str
    dim: int

    def embed(self, text: str) -> list[float]:
        ...


class LocalHashEmbeddingProvider:
    """Deterministic n-gram hash embedding for offline testing & zero-dependency local dev."""

    def __init__(self, model_id: str = "local-hash-384", dim: int = 384) -> None:
        self.model_id = model_id
        self.dim = dim

    def embed(self, text: str) -> list[float]:
        vec = [0.0] * self.dim
        tokens = re.findall(r"[A-Za-z0-9_]+|[一-鿿]", text.lower())
        if not tokens:
            return vec
        # Add unigrams + character bigrams for CJK/English overlap
        features = list(tokens) + [tokens[i] + tokens[i + 1] for i in range(len(tokens) - 1)]
        for feat in features:
            digest = hashlib.blake2b(feat.encode("utf-8"), digest_size=8).digest()
            idx = int.from_bytes(digest[:4], "little") % self.dim
            sign = 1.0 if (digest[4] & 1) == 0 else -1.0
            vec[idx] += sign
        norm = math.sqrt(sum(v * v for v in vec)) or 1.0
        return [round(v / norm, 6) for v in vec]


def cosine_similarity(a: list[float], b: list[float]) -> float:
    if len(a) != len(b) or not a:
        return 0.0
    dot = sum(x * y for x, y in zip(a, b))
    na = math.sqrt(sum(x * x for x in a))
    nb = math.sqrt(sum(y * y for y in b))
    if na == 0.0 or nb == 0.0:
        return 0.0
    return dot / (na * nb)
```

`ai-service/app/knowledge/retriever.py`:
```python
from dataclasses import dataclass
import json
import re

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.knowledge.embeddings import EmbeddingProvider, cosine_similarity
from app.knowledge.models import KnowledgeChunk, KnowledgeDocument


@dataclass(frozen=True)
class RetrievedChunk:
    chunk_id: int
    document_id: int
    title: str
    section_path: str
    page_number: int | None
    content: str
    authority_tier: int
    evidence_level: str
    publish_year: int
    audience_scope: str
    pmid: str | None
    source_url: str | None
    score: float


class HybridRetriever:
    TIER_BONUS = {1: 0.35, 2: 0.15, 3: 0.0}
    RRF_K = 60

    def __init__(self, embedder: EmbeddingProvider) -> None:
        self._embedder = embedder

    def search(
        self,
        db: Session,
        query: str,
        disease_code: str,
        caller_role: str = "DOCTOR",
        top_k: int = 5,
    ) -> list[RetrievedChunk]:
        allowed_scopes = ("PATIENT_FRIENDLY", "BOTH") if caller_role.upper() == "PATIENT" else ("DOCTOR_ONLY", "PATIENT_FRIENDLY", "BOTH")
        stmt = (
            select(KnowledgeChunk, KnowledgeDocument)
            .join(KnowledgeDocument, KnowledgeChunk.document_id == KnowledgeDocument.id)
            .where(
                KnowledgeDocument.disease_code == disease_code,
                KnowledgeDocument.status == "ACTIVE",
                KnowledgeDocument.audience_scope.in_(allowed_scopes),
                KnowledgeChunk.embedding_model_id == self._embedder.model_id,
            )
        )
        rows = db.execute(stmt).all()
        if not rows:
            return []

        q_vec = self._embedder.embed(query)
        q_terms = set(re.findall(r"[A-Za-z0-9_]+|[一-鿿]", query.lower()))

        vec_scored: list[tuple[int, float]] = []
        kw_scored: list[tuple[int, float]] = []
        meta_map: dict[int, tuple[KnowledgeChunk, KnowledgeDocument]] = {}

        for chunk, doc in rows:
            meta_map[chunk.id] = (chunk, doc)
            c_vec = json.loads(chunk.embedding_json)
            vec_scored.append((chunk.id, cosine_similarity(q_vec, c_vec)))

            c_terms = set(re.findall(r"[A-Za-z0-9_]+|[一-鿿]", f"{doc.title} {chunk.content}".lower()))
            overlap = len(q_terms & c_terms) / max(1, len(q_terms))
            kw_scored.append((chunk.id, overlap))

        vec_scored.sort(key=lambda x: x[1], reverse=True)
        kw_scored.sort(key=lambda x: x[1], reverse=True)

        rrf_scores: dict[int, float] = {cid: 0.0 for cid in meta_map}
        for rank, (cid, _) in enumerate(vec_scored, start=1):
            rrf_scores[cid] += 1.0 / (self.RRF_K + rank)
        for rank, (cid, _) in enumerate(kw_scored, start=1):
            rrf_scores[cid] += 1.0 / (self.RRF_K + rank)

        results: list[RetrievedChunk] = []
        for cid, base_rrf in rrf_scores.items():
            chunk, doc = meta_map[cid]
            tier_boost = self.TIER_BONUS.get(doc.authority_tier, 0.0)
            year_boost = max(0, doc.publish_year - 2020) * 0.005
            final_score = round(base_rrf * 10.0 + tier_boost + year_boost, 6)
            results.append(
                RetrievedChunk(
                    chunk_id=chunk.id,
                    document_id=doc.id,
                    title=doc.title,
                    section_path=chunk.section_path,
                    page_number=chunk.page_number,
                    content=chunk.content,
                    authority_tier=doc.authority_tier,
                    evidence_level=doc.evidence_level,
                    publish_year=doc.publish_year,
                    audience_scope=doc.audience_scope,
                    pmid=doc.pmid,
                    source_url=doc.source_url,
                    score=final_score,
                )
            )

        results.sort(key=lambda r: r.score, reverse=True)
        return results[:top_k]
```

- [ ] **Step 4: Run test to verify it passes and commit**

Run: `uv run --directory ai-service pytest tests/test_retriever.py -v`
Expected: PASS

```bash
git add ai-service/app/knowledge/embeddings.py ai-service/app/knowledge/retriever.py ai-service/tests/test_retriever.py
git commit -m "feat(ai): add embedding abstraction and tier-weighted hybrid retriever"
```

---

### Task 5: Knowledge Curation Agent (Auto-Triage, PICO Synthesis & Tier-Aware Conflict Check)

**Files:**
- Create: `ai-service/app/curation/__init__.py`
- Create: `ai-service/app/curation/schemas.py`
- Create: `ai-service/app/curation/agent.py`
- Test: `ai-service/tests/test_curation_agent.py`

**Interfaces:**
- Consumes: `FetchedKnowledgeItem`, `KnowledgeDocument`, `KnowledgeChunk`, `KnowledgeConflict`, `HybridRetriever`, `EmbeddingProvider`.
- Produces: `CurationDecision` (`triage_decision`, `doctor_summary`, `patient_summary`, `pico`, `conflict_detected`, `conflict_summary`), `AnthropicCurationClient` (using `anthropic.Anthropic`), `KnowledgeIngestionService.ingest_fetched_item(...)`.

- [ ] **Step 1: Write failing `ai-service/tests/test_curation_agent.py`**

```python
from sqlalchemy import create_engine, select

from app.curation.agent import KnowledgeIngestionService
from app.curation.schemas import CurationDecision, PicoSummary
from app.db import create_session_factory, init_sqlite_schema
from app.knowledge.connectors import FetchedKnowledgeItem
from app.knowledge.embeddings import LocalHashEmbeddingProvider
from app.knowledge.models import KnowledgeConflict, KnowledgeDocument


class StubCurationClient:
    def __init__(self, decision_map: dict[str, CurationDecision]) -> None:
        self._map = decision_map

    def curate(self, item: FetchedKnowledgeItem, disease_code: str, existing_excerpts: list[str]) -> CurationDecision:
        return self._map[item.title]


def test_curation_triage_synthesis_and_tier_conflict_protection():
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)
    embedder = LocalHashEmbeddingProvider()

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
```

- [ ] **Step 2: Run test to verify it fails**

Run: `uv run --directory ai-service pytest tests/test_curation_agent.py -v`
Expected: FAIL (`ModuleNotFoundError`).

- [ ] **Step 3: Implement `ai-service/app/curation/schemas.py` and `ai-service/app/curation/agent.py`**

`ai-service/app/curation/schemas.py`:
```python
from typing import Literal
from pydantic import BaseModel, Field


class PicoSummary(BaseModel):
    population: str = ""
    intervention: str = ""
    comparison: str = ""
    outcome: str = ""


class CurationDecision(BaseModel):
    triage_decision: Literal["AUTO_PASS", "NEEDS_REVIEW", "REJECTED"]
    triage_reason: str = Field(default="")
    evidence_level: Literal["A", "B", "C", "D"] = "B"
    doctor_summary: str = ""
    patient_summary: str = ""
    pico: PicoSummary = Field(default_factory=PicoSummary)
    conflict_detected: bool = False
    conflict_summary: str = ""
```

`ai-service/app/curation/agent.py`:
```python
import json
from typing import Protocol

import anthropic
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.config import settings
from app.curation.schemas import CurationDecision
from app.knowledge.chunker import chunk_document
from app.knowledge.connectors import FetchedKnowledgeItem
from app.knowledge.embeddings import EmbeddingProvider
from app.knowledge.models import KnowledgeChunk, KnowledgeConflict, KnowledgeDocument
from app.knowledge.parser import ParsedDocument, ParsedSection, compute_sha256
from app.knowledge.retriever import HybridRetriever


class CurationClient(Protocol):
    def curate(self, item: FetchedKnowledgeItem, disease_code: str, existing_excerpts: list[str]) -> CurationDecision:
        ...


class AnthropicCurationClient:
    """Knowledge Curation Agent powered by official Anthropic SDK (claude-opus-5-5 + adaptive thinking + fallback)."""

    def __init__(self, client: anthropic.Anthropic | None = None, model: str | None = None) -> None:
        self._client = client or anthropic.Anthropic()
        self._model = model or settings.anthropic_model_primary

    def curate(self, item: FetchedKnowledgeItem, disease_code: str, existing_excerpts: list[str]) -> CurationDecision:
        excerpts_block = "\n---\n".join(existing_excerpts) if existing_excerpts else "（当前知识库暂无同类活跃条目）"
        prompt = (
            f"专病编码: {disease_code}\n"
            f"标题: {item.title}\n"
            f"来源类型: {item.source_type} | 权威层级: Tier {item.authority_tier}\n"
            f"原文内容:\n{item.raw_content}\n\n"
            f"现有同专病参考片段:\n{excerpts_block}\n\n"
            "请严格输出 JSON（符合给定 schema）："
            "1) 初筛 triage_decision (AUTO_PASS / NEEDS_REVIEW / REJECTED)；"
            "2) PICO 要素与医生专业版摘要 doctor_summary + 患者科普版摘要 patient_summary；"
            "3) 与现有参考片段是否存在核心目标值/一线用药冲突 conflict_detected 与 conflict_summary。"
        )
        response = self._client.beta.messages.create(
            model=self._model,
            max_tokens=16000,
            betas=["server-side-fallback-2026-07-01"],
            fallbacks="default",
            thinking={"type": "adaptive"},
            output_config={
                "effort": "high",
                "format": {"type": "json_schema", "schema": CurationDecision.model_json_schema()},
            },
            messages=[{"role": "user", "content": prompt}],
        )
        if response.stop_reason == "refusal":
            return CurationDecision(
                triage_decision="NEEDS_REVIEW",
                triage_reason="模型安全策略拒绝自动审核，已转人工复核",
            )
        text = "".join(b.text for b in response.content if b.type == "text")
        return CurationDecision.model_validate_json(text)


class KnowledgeIngestionService:
    def __init__(self, embedder: EmbeddingProvider, curator: CurationClient) -> None:
        self._embedder = embedder
        self._curator = curator
        self._retriever = HybridRetriever(embedder)

    def ingest_fetched_item(
        self,
        db: Session,
        item: FetchedKnowledgeItem,
        disease_code: str,
        audience_scope: str = "BOTH",
    ) -> KnowledgeDocument:
        content_hash = compute_sha256(f"{disease_code}:{item.title}:{item.raw_content}")
        existing = db.scalar(select(KnowledgeDocument).where(KnowledgeDocument.content_hash == content_hash))
        if existing is not None:
            return existing
        if item.pmid:
            by_pmid = db.scalar(select(KnowledgeDocument).where(KnowledgeDocument.pmid == item.pmid))
            if by_pmid is not None:
                return by_pmid

        prior_hits = self._retriever.search(db, item.title + " " + item.raw_content[:300], disease_code=disease_code, caller_role="DOCTOR", top_k=3)
        existing_excerpts = [f"[doc_id={h.document_id} Tier={h.authority_tier}] {h.content}" for h in prior_hits]

        decision = self._curator.curate(item, disease_code, existing_excerpts)
        status_map = {"AUTO_PASS": "ACTIVE", "NEEDS_REVIEW": "PENDING_REVIEW", "REJECTED": "REJECTED"}
        doc_status = status_map[decision.triage_decision]

        doc = KnowledgeDocument(
            disease_code=disease_code,
            title=item.title,
            doc_type=item.doc_type,
            authority_tier=item.authority_tier,
            evidence_level=decision.evidence_level or item.evidence_level,
            publish_year=item.publish_year,
            audience_scope=audience_scope,
            status=doc_status,
            source_type=item.source_type,
            source_url=item.source_url,
            pmid=item.pmid,
            doi=item.doi,
            content_hash=content_hash,
            raw_content=item.raw_content,
            doctor_summary=decision.doctor_summary,
            patient_summary=decision.patient_summary,
            pico_json=decision.pico.model_dump_json(),
            triage_reason=decision.triage_reason,
        )
        db.add(doc)
        db.flush()

        if doc_status == "ACTIVE":
            parsed = ParsedDocument(
                title=item.title,
                sections=[ParsedSection(section_path=item.title, content=item.raw_content)],
                raw_text=item.raw_content,
                content_hash=content_hash,
            )
            for c in chunk_document(parsed):
                vec = self._embedder.embed(c.content)
                db.add(
                    KnowledgeChunk(
                        document_id=doc.id,
                        chunk_index=c.chunk_index,
                        section_path=c.section_path,
                        page_number=c.page_number,
                        content=c.content,
                        embedding_model_id=self._embedder.model_id,
                        embedding_dim=self._embedder.dim,
                        embedding_json=json.dumps(vec),
                    )
                )

        if decision.conflict_detected and prior_hits and doc_status in {"ACTIVE", "PENDING_REVIEW"}:
            top_existing = prior_hits[0]
            # Tier 2/3 new literature can never auto-supersede a Tier 1 guideline
            conflict_type = "SUPERSEDE_CANDIDATE" if item.authority_tier <= top_existing.authority_tier else "FRONTIER_ALERT"
            db.add(
                KnowledgeConflict(
                    disease_code=disease_code,
                    new_document_id=doc.id,
                    existing_document_id=top_existing.document_id,
                    conflict_type=conflict_type,
                    summary=decision.conflict_summary or "检测到核心推荐意见差异",
                    resolution_status="PENDING",
                )
            )

        db.commit()
        db.refresh(doc)
        return doc
```

- [ ] **Step 4: Run test to verify it passes and commit**

Run: `uv run --directory ai-service pytest tests/test_curation_agent.py -v`
Expected: PASS

```bash
git add ai-service/app/curation/ ai-service/tests/test_curation_agent.py
git commit -m "feat(ai): add Knowledge Curation Agent with triage, PICO synthesis, and tier conflict rules"
```

---

### Task 6: Knowledge & Curation REST Router + Full M2 Verification

**Files:**
- Create: `ai-service/app/knowledge/router.py`
- Modify: `ai-service/app/main.py`
- Test: `ai-service/tests/test_knowledge_router.py`

**Interfaces:**
- Produces: `/api/ai/v1/knowledge/upload`, `/api/ai/v1/knowledge/search`, `/api/ai/v1/knowledge/subscriptions`, `/api/ai/v1/knowledge/subscriptions/{id}/sync`, `/api/ai/v1/knowledge/curation/pending`, `/api/ai/v1/knowledge/curation/{doc_id}/approve`, `/api/ai/v1/knowledge/conflicts`.

- [ ] **Step 1: Write failing `ai-service/tests/test_knowledge_router.py`**

```python
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.pool import StaticPool

from app.curation.schemas import CurationDecision, PicoSummary
from app.db import create_session_factory, get_db, init_sqlite_schema
from app.knowledge.router import get_curation_client
from app.main import app


class FakeRouterCurator:
    def curate(self, item, disease_code, existing_excerpts):
        return CurationDecision(
            triage_decision="AUTO_PASS",
            triage_reason="指南文档",
            evidence_level="A",
            doctor_summary="控制空腹血糖4.4-7.0mmol/L",
            patient_summary="空腹血糖建议保持在4.4到7.0之间",
            pico=PicoSummary(population="T2DM", intervention="血糖控制", outcome="达标"),
        )


def test_upload_and_search_knowledge_end_to_end():
    engine = create_engine("sqlite:///:memory:", connect_args={"check_same_thread": False}, poolclass=StaticPool)
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    def override_db():
        with Session() as db:
            yield db

    app.dependency_overrides[get_db] = override_db
    app.dependency_overrides[get_curation_client] = lambda: FakeRouterCurator()
    try:
        client = TestClient(app)
        resp = client.post(
            "/api/ai/v1/knowledge/upload",
            data={"disease_code": "T2DM", "doc_type": "GUIDELINE", "authority_tier": "1", "audience_scope": "BOTH"},
            files={"file": ("guide.md", "# T2DM\n空腹血糖控制目标为4.4-7.0 mmol/L。".encode("utf-8"), "text/markdown")},
        )
        assert resp.status_code == 200
        assert resp.json()["status"] == "ACTIVE"

        search_resp = client.get("/api/ai/v1/knowledge/search", params={"q": "空腹血糖目标", "disease_code": "T2DM", "caller_role": "PATIENT"})
        assert search_resp.status_code == 200
        hits = search_resp.json()["hits"]
        assert len(hits) == 1
        assert hits[0]["authority_tier"] == 1
    finally:
        app.dependency_overrides.clear()
```

- [ ] **Step 2: Run test to verify it fails**

Run: `uv run --directory ai-service pytest tests/test_knowledge_router.py -v`
Expected: FAIL (`ModuleNotFoundError: No module named 'app.knowledge.router'`).

- [ ] **Step 3: Implement `ai-service/app/knowledge/router.py` and mount in `app/main.py`**

`ai-service/app/knowledge/router.py`:
```python
from datetime import datetime
import json
from fastapi import APIRouter, Depends, File, Form, HTTPException, UploadFile
from pydantic import BaseModel
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.config import settings
from app.curation.agent import AnthropicCurationClient, CurationClient, KnowledgeIngestionService
from app.db import get_db
from app.knowledge.chunker import chunk_document
from app.knowledge.connectors import ClinicalTrialsConnector, FetchedKnowledgeItem, PubMedConnector, RssWebWatcher, UrlImporter
from app.knowledge.embeddings import LocalHashEmbeddingProvider
from app.knowledge.models import KnowledgeChunk, KnowledgeConflict, KnowledgeDocument, SyncJobRun, SyncSubscription
from app.knowledge.parser import ParsedDocument, ParsedSection, parse_bytes
from app.knowledge.retriever import HybridRetriever

router = APIRouter(prefix="/api/ai/v1/knowledge", tags=["knowledge"])


def get_embedder() -> LocalHashEmbeddingProvider:
    return LocalHashEmbeddingProvider(model_id=settings.embedding_model_id, dim=settings.embedding_dim)


def get_curation_client() -> CurationClient:
    return AnthropicCurationClient()


class SubscriptionCreate(BaseModel):
    disease_code: str
    connector_type: str
    query_or_url: str
    cron_expr: str = "0 2 * * 1"
    max_items: int = 10


class UrlImportRequest(BaseModel):
    url: str
    disease_code: str
    authority_tier: int = 1
    audience_scope: str = "DOCTOR_ONLY"


@router.post("/upload")
async def upload_document(
    disease_code: str = Form(...),
    doc_type: str = Form("GUIDELINE"),
    authority_tier: int = Form(1),
    audience_scope: str = Form("DOCTOR_ONLY"),
    file: UploadFile = File(...),
    db: Session = Depends(get_db),
    curator: CurationClient = Depends(get_curation_client),
):
    data = await file.read()
    parsed = parse_bytes(file.filename or "upload.md", data)
    item = FetchedKnowledgeItem(
        title=parsed.title,
        raw_content=parsed.raw_content,
        source_type="UPLOAD",
        doc_type=doc_type,
        authority_tier=authority_tier,
        evidence_level="A" if authority_tier == 1 else "B",
        publish_year=2026,
    )
    svc = KnowledgeIngestionService(embedder=get_embedder(), curator=curator)
    doc = svc.ingest_fetched_item(db, item, disease_code=disease_code, audience_scope=audience_scope)
    return {"id": doc.id, "title": doc.title, "status": doc.status, "authority_tier": doc.authority_tier}


@router.post("/import-url")
def import_from_url(
    req: UrlImportRequest,
    db: Session = Depends(get_db),
    curator: CurationClient = Depends(get_curation_client),
):
    item = UrlImporter().fetch_url(req.url, disease_code=req.disease_code, authority_tier=req.authority_tier)
    svc = KnowledgeIngestionService(embedder=get_embedder(), curator=curator)
    doc = svc.ingest_fetched_item(db, item, disease_code=req.disease_code, audience_scope=req.audience_scope)
    return {"id": doc.id, "title": doc.title, "status": doc.status}


@router.get("/search")
def search_knowledge(
    q: str,
    disease_code: str,
    caller_role: str = "DOCTOR",
    top_k: int = 5,
    db: Session = Depends(get_db),
):
    retriever = HybridRetriever(get_embedder())
    hits = retriever.search(db, query=q, disease_code=disease_code, caller_role=caller_role, top_k=top_k)
    return {"hits": [h.__dict__ for h in hits]}


@router.post("/subscriptions")
def create_subscription(req: SubscriptionCreate, db: Session = Depends(get_db)):
    sub = SyncSubscription(**req.model_dump())
    db.add(sub)
    db.commit()
    db.refresh(sub)
    return {"id": sub.id, "disease_code": sub.disease_code, "connector_type": sub.connector_type}


@router.post("/subscriptions/{sub_id}/sync")
def trigger_sync(
    sub_id: int,
    db: Session = Depends(get_db),
    curator: CurationClient = Depends(get_curation_client),
):
    sub = db.get(SyncSubscription, sub_id)
    if sub is None:
        raise HTTPException(status_code=404, detail="Subscription not found")
    job = SyncJobRun(subscription_id=sub.id, status="RUNNING")
    db.add(job)
    db.flush()

    if sub.connector_type == "PUBMED":
        items = PubMedConnector(api_key=settings.ncbi_api_key).fetch_recent(sub.query_or_url, max_items=sub.max_items)
    elif sub.connector_type == "RSS":
        items = RssWebWatcher().fetch_feed(sub.query_or_url)
    elif sub.connector_type == "TRIAL":
        items = ClinicalTrialsConnector().fetch_trials(sub.query_or_url, max_items=sub.max_items)
    else:
        raise HTTPException(status_code=400, detail=f"Unsupported connector_type: {sub.connector_type}")

    svc = KnowledgeIngestionService(embedder=get_embedder(), curator=curator)
    for item in items:
        svc.ingest_fetched_item(db, item, disease_code=sub.disease_code, audience_scope="DOCTOR_ONLY")
    job.status = "COMPLETED"
    job.fetched_count = len(items)
    job.ingested_count = len(items)
    job.finished_at = datetime.utcnow()
    db.commit()
    return {"job_id": job.id, "fetched": job.fetched_count, "status": job.status}


@router.get("/curation/pending")
def list_pending_curation(db: Session = Depends(get_db)):
    docs = db.scalars(select(KnowledgeDocument).where(KnowledgeDocument.status == "PENDING_REVIEW")).all()
    return [{"id": d.id, "title": d.title, "disease_code": d.disease_code, "triage_reason": d.triage_reason} for d in docs]


@router.post("/curation/{doc_id}/approve")
def approve_pending_document(doc_id: int, db: Session = Depends(get_db)):
    doc = db.get(KnowledgeDocument, doc_id)
    if doc is None:
        raise HTTPException(status_code=404, detail="Document not found")
    doc.status = "ACTIVE"
    embedder = get_embedder()
    if not doc.chunks:
        parsed = ParsedDocument(
            title=doc.title,
            sections=[ParsedSection(section_path=doc.title, content=doc.raw_content)],
            raw_text=doc.raw_content,
            content_hash=doc.content_hash,
        )
        for c in chunk_document(parsed):
            db.add(
                KnowledgeChunk(
                    document_id=doc.id,
                    chunk_index=c.chunk_index,
                    section_path=c.section_path,
                    page_number=c.page_number,
                    content=c.content,
                    embedding_model_id=embedder.model_id,
                    embedding_dim=embedder.dim,
                    embedding_json=json.dumps(embedder.embed(c.content)),
                )
            )
    db.commit()
    return {"id": doc.id, "status": doc.status}


@router.get("/conflicts")
def list_conflicts(db: Session = Depends(get_db)):
    rows = db.scalars(select(KnowledgeConflict).where(KnowledgeConflict.resolution_status == "PENDING")).all()
    return [
        {
            "id": r.id,
            "disease_code": r.disease_code,
            "new_document_id": r.new_document_id,
            "existing_document_id": r.existing_document_id,
            "conflict_type": r.conflict_type,
            "summary": r.summary,
        }
        for r in rows
    ]
```

Update `ai-service/app/main.py` to include `router`:
```python
from fastapi import FastAPI
from app.config import settings
from app.db import _default_engine, init_sqlite_schema
from app.knowledge.router import router as knowledge_router

app = FastAPI(title="YFX AI & Knowledge Service", version="0.1.0")

if settings.database_url.startswith("sqlite"):
    init_sqlite_schema(_default_engine)

app.include_router(knowledge_router)


@app.get("/api/ai/v1/health")
def health() -> dict[str, str]:
    return {"status": "UP", "service": "ai-service"}
```

- [ ] **Step 4: Run full M2 test suite and commit**

Run: `uv run --directory ai-service pytest -v`
Expected: All M2 tests PASS.

```bash
git add ai-service/
git commit -m "feat(ai): add knowledge and curation REST router"
```

