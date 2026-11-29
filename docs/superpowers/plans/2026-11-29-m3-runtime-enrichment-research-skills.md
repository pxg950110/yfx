# Milestone 3: Multica-style Claude Code Runtime, Data Enrichment, Research Stats & Specialty Skills Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the Multica-style Claude Code Agent Runtime (`ai-service/app/runtime/`), medical safety guardrails (`app/guardrails/`), OpenAI-compatible protocol gateway (`app/gateway/`), role-isolated MCP servers (`app/mcp_servers/`), pre-ingestion clinical data enrichment orchestrator (`app/enrichment/`), clinical research translation & deterministic stats engine (`app/research/`), and the initial `skills/` repository (`data-enricher`, `disease-t2dm`, `disease-htn`, `knowledge-curator`, `patient-companion`, `clinical-researcher`).

**Architecture:** `ai-service` persists `agent_session`, `agent_run`, and `agent_run_event` in the `agent` PostgreSQL schema (SQLite-compatible in tests via `schema_translate_map`). Requests enter priority queues (`interactive` vs `background`). A Worker claims a Run, creates an isolated workspace containing only the role-allowed `SKILL.md` + scripts and a profile-restricted `mcp_config.json`, invokes Claude Code (`claude -p ... --output-format stream-json`), streams events via SSE, and enforces deterministic pre-check redline guardrails and post-check citation grounding.

**Tech Stack:** Python `3.11`, `uv`, FastAPI (SSE `StreamingResponse`), SQLAlchemy `2.0`, Alembic, `httpx`, `scipy`, `numpy`, `mcp` / JSON-RPC stdio MCP servers, Claude Code CLI (`claude`), `pytest`.

## Global Constraints

- **Database Schema Isolation**: Agent runtime tables (`agent_session`, `agent_run`, `agent_run_event`) belong to schema `agent` (`__table_args__ = {"schema": "agent"}`), compatible with SQLite tests via `schema_translate_map={"knowledge": None, "agent": None}`.
- **MCP Role Isolation**: Five strictly isolated profiles (`ENRICHER`, `DOCTOR_COPILOT`, `PATIENT_COMPANION`, `CURATOR`, `RESEARCHER`). `PATIENT_COMPANION` must NEVER receive `DOCTOR_ONLY` knowledge search or `create_intervention_draft`. `RESEARCHER` must NEVER receive raw patient PII or clinical write tools.
- **Medical Safety Guardrails**: Patient inputs/metrics hitting redline symptoms (e.g., coma, chest pain, ketoacidosis) or critical thresholds (glucose `< 3.0` or `> 16.7` mmol/L, SBP `>= 180` mmHg) MUST short-circuit BEFORE invoking the LLM, return an emergency template, and emit a `CRITICAL` alert request to `core-service`.
- **Zero-Hallucination Math & Statistics**: Clinical metrics (TIR, CV%) and research statistics (Table 1, t-test, Mann-Whitney U, Chi-square, Kaplan-Meier) MUST be computed deterministically by Python scripts under `skills/`, never fabricated by an LLM.
- **Enrichment Confidence Gate**: High-confidence (`>= 0.85`) standardized extractions commit via `/internal/v1/enrichment/commit`; low-confidence (`< 0.85`) or inferred clinical tags route to `/internal/v1/enrichment/flag`.
- **Spec Reference**: `docs/superpowers/specs/2026-11-28-specialty-disease-agent-design.md` (§3, §5, §6, §9 M3)

---

### Task 1: `agent` Schema Models, Alembic Migration & Priority Run Queue

**Files:**
- Modify: `ai-service/pyproject.toml` (add `scipy>=1.14.0`, `numpy>=2.1.0`)
- Modify: `ai-service/app/db.py` (register `app.runtime.models` in `init_sqlite_schema`)
- Create: `ai-service/app/runtime/__init__.py`
- Create: `ai-service/app/runtime/models.py`
- Create: `ai-service/app/runtime/queue.py`
- Create: `ai-service/alembic/versions/0002_add_agent_schema.py`
- Test: `ai-service/tests/test_runtime_queue.py`

**Interfaces:**
- Produces: ORM models (`AgentSession`, `AgentRun`, `AgentRunEvent`), `RunQueueService.enqueue_run(...)`, `claim_next_run(...)`, `append_event(...)`, `complete_run(...)`, `fail_run(...)`.

- [ ] **Step 1: Write failing `ai-service/tests/test_runtime_queue.py`**

```python
from sqlalchemy import create_engine, inspect

from app.db import create_session_factory, init_sqlite_schema
from app.runtime.queue import RunQueueService


def test_priority_queue_claims_interactive_before_background():
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    assert {"agent_session", "agent_run", "agent_run_event"}.issubset(set(inspect(engine).get_table_names()))
    Session = create_session_factory(engine)

    with Session() as db:
        svc = RunQueueService()
        bg_run = svc.enqueue_run(db, role_profile="CURATOR", disease_code="T2DM", prompt="audit", priority="background")
        fg_run = svc.enqueue_run(db, role_profile="PATIENT_COMPANION", disease_code="T2DM", prompt="urgent question", priority="interactive")

        claimed_first = svc.claim_next_run(db, worker_id="worker-1")
        assert claimed_first is not None
        assert claimed_first.id == fg_run.id
        assert claimed_first.status == "CLAIMED"

        claimed_second = svc.claim_next_run(db, worker_id="worker-1")
        assert claimed_second is not None
        assert claimed_second.id == bg_run.id

        svc.mark_running(db, claimed_first.id)
        svc.append_event(db, claimed_first.id, event_type="text", payload={"text": "hello"})
        svc.complete_run(db, claimed_first.id, final_output="done")
        refreshed = svc.get_run(db, claimed_first.id)
        assert refreshed.status == "COMPLETED"
        assert len(refreshed.events) == 1
```

- [ ] **Step 2: Run test to verify it fails**

Run: `uv run --directory ai-service pytest tests/test_runtime_queue.py -v`
Expected: FAIL (`ModuleNotFoundError: No module named 'app.runtime'`).

- [ ] **Step 3: Update `pyproject.toml`, `db.py`, implement `models.py`, `queue.py`, and `0002_add_agent_schema.py`**

Add `"scipy>=1.14.0"` and `"numpy>=2.1.0"` to `ai-service/pyproject.toml` dependencies and run `uv lock` / `uv sync`.

Update `init_sqlite_schema` in `ai-service/app/db.py`:
```python
def init_sqlite_schema(engine: Engine) -> None:
    import app.knowledge.models  # noqa: F401
    import app.runtime.models  # noqa: F401
    Base.metadata.create_all(bind=engine)
```

`ai-service/app/runtime/models.py`:
```python
from datetime import datetime
from sqlalchemy import DateTime, ForeignKey, Integer, String, Text
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db import Base


class AgentSession(Base):
    """Agent 对话会话表。"""
    __tablename__ = "agent_session"
    __table_args__ = {"schema": "agent"}

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    actor_role: Mapped[str] = mapped_column(String(32), nullable=False)
    actor_id: Mapped[str] = mapped_column(String(64), nullable=False)
    disease_code: Mapped[str] = mapped_column(String(32), nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime, nullable=False, default=datetime.utcnow)


class AgentRun(Base):
    """Agent 单次执行 Run 状态机表。"""
    __tablename__ = "agent_run"
    __table_args__ = {"schema": "agent"}

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    session_id: Mapped[int | None] = mapped_column(ForeignKey("agent.agent_session.id", ondelete="SET NULL"), nullable=True)
    role_profile: Mapped[str] = mapped_column(String(32), nullable=False, index=True)
    disease_code: Mapped[str] = mapped_column(String(32), nullable=False)
    priority: Mapped[str] = mapped_column(String(16), nullable=False, default="interactive", index=True)
    status: Mapped[str] = mapped_column(String(24), nullable=False, default="ENQUEUED", index=True)
    prompt: Mapped[str] = mapped_column(Text, nullable=False)
    context_json: Mapped[str] = mapped_column(Text, nullable=False, default="{}")
    worker_id: Mapped[str | None] = mapped_column(String(64), nullable=True)
    final_output: Mapped[str | None] = mapped_column(Text, nullable=True)
    error_message: Mapped[str | None] = mapped_column(Text, nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, nullable=False, default=datetime.utcnow)
    finished_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)

    events: Mapped[list["AgentRunEvent"]] = relationship(back_populates="run", cascade="all, delete-orphan", order_by="AgentRunEvent.id")


class AgentRunEvent(Base):
    """Agent Run 流式执行轨迹事件表。"""
    __tablename__ = "agent_run_event"
    __table_args__ = {"schema": "agent"}

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    run_id: Mapped[int] = mapped_column(ForeignKey("agent.agent_run.id", ondelete="CASCADE"), nullable=False, index=True)
    event_type: Mapped[str] = mapped_column(String(32), nullable=False)
    payload_json: Mapped[str] = mapped_column(Text, nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime, nullable=False, default=datetime.utcnow)

    run: Mapped["AgentRun"] = relationship(back_populates="events")
```

`ai-service/app/runtime/queue.py`:
```python
from datetime import datetime
import json
from sqlalchemy import case, select
from sqlalchemy.orm import Session, selectinload

from app.runtime.models import AgentRun, AgentRunEvent


class RunQueueService:
    """Multica 风格分级任务队列与 Run 状态机服务。"""

    def enqueue_run(
        self,
        db: Session,
        role_profile: str,
        disease_code: str,
        prompt: str,
        priority: str = "interactive",
        context: dict | None = None,
        session_id: int | None = None,
    ) -> AgentRun:
        if priority not in {"interactive", "background"}:
            raise ValueError(f"Unsupported priority: {priority}")
        run = AgentRun(
            session_id=session_id,
            role_profile=role_profile,
            disease_code=disease_code,
            priority=priority,
            status="ENQUEUED",
            prompt=prompt,
            context_json=json.dumps(context or {}, ensure_ascii=False),
        )
        db.add(run)
        db.commit()
        db.refresh(run)
        return run

    def claim_next_run(self, db: Session, worker_id: str) -> AgentRun | None:
        prio_order = case((AgentRun.priority == "interactive", 0), else_=1)
        stmt = (
            select(AgentRun)
            .where(AgentRun.status == "ENQUEUED")
            .order_by(prio_order.asc(), AgentRun.id.asc())
            .limit(1)
        )
        run = db.scalar(stmt)
        if run is None:
            return None
        run.status = "CLAIMED"
        run.worker_id = worker_id
        db.commit()
        db.refresh(run)
        return run

    def mark_running(self, db: Session, run_id: int) -> AgentRun:
        run = db.get(AgentRun, run_id)
        if run is None:
            raise ValueError(f"Run not found: {run_id}")
        run.status = "RUNNING"
        db.commit()
        db.refresh(run)
        return run

    def append_event(self, db: Session, run_id: int, event_type: str, payload: dict) -> AgentRunEvent:
        evt = AgentRunEvent(run_id=run_id, event_type=event_type, payload_json=json.dumps(payload, ensure_ascii=False))
        db.add(evt)
        db.commit()
        db.refresh(evt)
        return evt

    def complete_run(self, db: Session, run_id: int, final_output: str) -> AgentRun:
        run = db.get(AgentRun, run_id)
        if run is None:
            raise ValueError(f"Run not found: {run_id}")
        run.status = "COMPLETED"
        run.final_output = final_output
        run.finished_at = datetime.utcnow()
        db.commit()
        db.refresh(run)
        return run

    def fail_run(self, db: Session, run_id: int, error_message: str) -> AgentRun:
        run = db.get(AgentRun, run_id)
        if run is None:
            raise ValueError(f"Run not found: {run_id}")
        run.status = "FAILED"
        run.error_message = error_message
        run.finished_at = datetime.utcnow()
        db.commit()
        db.refresh(run)
        return run

    def get_run(self, db: Session, run_id: int) -> AgentRun | None:
        return db.scalar(select(AgentRun).options(selectinload(AgentRun.events)).where(AgentRun.id == run_id))
```

`ai-service/alembic/versions/0002_add_agent_schema.py`:
```python
"""add agent schema

Revision ID: 0002
Revises: 0001
Create Date: 2026-11-29
"""
from alembic import op
import sqlalchemy as sa

revision = "0002"
down_revision = "0001"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.execute("CREATE SCHEMA IF NOT EXISTS agent")
    op.create_table(
        "agent_session",
        sa.Column("id", sa.Integer(), primary_key=True),
        sa.Column("actor_role", sa.String(32), nullable=False),
        sa.Column("actor_id", sa.String(64), nullable=False),
        sa.Column("disease_code", sa.String(32), nullable=False),
        sa.Column("created_at", sa.DateTime(), nullable=False),
        schema="agent",
    )
    op.create_table(
        "agent_run",
        sa.Column("id", sa.Integer(), primary_key=True),
        sa.Column("session_id", sa.Integer(), sa.ForeignKey("agent.agent_session.id", ondelete="SET NULL"), nullable=True),
        sa.Column("role_profile", sa.String(32), nullable=False),
        sa.Column("disease_code", sa.String(32), nullable=False),
        sa.Column("priority", sa.String(16), nullable=False),
        sa.Column("status", sa.String(24), nullable=False),
        sa.Column("prompt", sa.Text(), nullable=False),
        sa.Column("context_json", sa.Text(), nullable=False),
        sa.Column("worker_id", sa.String(64), nullable=True),
        sa.Column("final_output", sa.Text(), nullable=True),
        sa.Column("error_message", sa.Text(), nullable=True),
        sa.Column("created_at", sa.DateTime(), nullable=False),
        sa.Column("finished_at", sa.DateTime(), nullable=True),
        schema="agent",
    )
    op.create_table(
        "agent_run_event",
        sa.Column("id", sa.Integer(), primary_key=True),
        sa.Column("run_id", sa.Integer(), sa.ForeignKey("agent.agent_run.id", ondelete="CASCADE"), nullable=False),
        sa.Column("event_type", sa.String(32), nullable=False),
        sa.Column("payload_json", sa.Text(), nullable=False),
        sa.Column("created_at", sa.DateTime(), nullable=False),
        schema="agent",
    )


def downgrade() -> None:
    for tbl in ["agent_run_event", "agent_run", "agent_session"]:
        op.drop_table(tbl, schema="agent")
```

- [ ] **Step 4: Run test to verify it passes and commit**

Run: `uv run --directory ai-service pytest tests/test_runtime_queue.py -v`
Expected: PASS

```bash
git add ai-service/
git commit -m "feat(ai): add agent schema models, Alembic migration, and priority queue"
```

---

### Task 2: Medical Safety Guardrails & OpenAI-Compatible Protocol Gateway

**Files:**
- Create: `ai-service/app/guardrails/__init__.py`
- Create: `ai-service/app/guardrails/safety.py`
- Create: `ai-service/app/gateway/__init__.py`
- Create: `ai-service/app/gateway/adapter.py`
- Test: `ai-service/tests/test_guardrails_and_gateway.py`

**Interfaces:**
- Produces: `SafetyPreCheck.evaluate(text, metrics=None) -> SafetyResult(triggered, severity, emergency_message, matched_reasons)`, `CitationGroundingChecker.verify(answer_text, allowed_chunk_ids) -> GroundingResult(valid, missing_chunk_ids)`, `GatewayRouter` & `translate_anthropic_to_openai_request(...)` / `translate_openai_to_anthropic_response(...)`.

- [ ] **Step 1: Write failing `ai-service/tests/test_guardrails_and_gateway.py`**

```python
from app.gateway.adapter import translate_anthropic_to_openai_request, translate_openai_to_anthropic_response
from app.guardrails.safety import CitationGroundingChecker, SafetyPreCheck


def test_redline_symptoms_and_critical_values_short_circuit():
    checker = SafetyPreCheck()
    sym = checker.evaluate("我突然胸痛压榨感，还出大汗")
    assert sym.triggered is True and sym.severity == "CRITICAL"

    low_bg = checker.evaluate("今早测血糖", metrics={"fasting_glucose": 2.6})
    assert low_bg.triggered is True

    high_bp = checker.evaluate("刚测血压", metrics={"sbp": 185})
    assert high_bp.triggered is True

    normal = checker.evaluate("空腹血糖6.5可以吃燕麦吗", metrics={"fasting_glucose": 6.5})
    assert normal.triggered is False


def test_citation_grounding_rejects_fabricated_chunk_ids():
    grounder = CitationGroundingChecker()
    ok = grounder.verify("依据 [chunk:12] 控制目标为 < 7.0%。", allowed_chunk_ids={12, 15})
    assert ok.valid is True

    bad = grounder.verify("依据 [chunk:999] 建议停药。", allowed_chunk_ids={12, 15})
    assert bad.valid is False
    assert bad.missing_chunk_ids == [999]


def test_openai_protocol_gateway_translation():
    anthropic_req = {
        "model": "claude-opus-5-5",
        "system": "You are a clinical helper.",
        "messages": [{"role": "user", "content": "Hello"}],
        "max_tokens": 1024,
    }
    oai_req = translate_anthropic_to_openai_request(anthropic_req, model_map={"claude-opus-5-5": "deepseek-chat"})
    assert oai_req["model"] == "deepseek-chat"
    assert oai_req["messages"][0]["role"] == "system"

    oai_resp = {"id": "chatcmpl-1", "choices": [{"message": {"role": "assistant", "content": "Hi"}, "finish_reason": "stop"}], "usage": {"prompt_tokens": 10, "completion_tokens": 5}}
    ant_resp = translate_openai_to_anthropic_response(oai_resp, original_model="claude-opus-5-5")
    assert ant_resp["type"] == "message"
    assert ant_resp["content"][0]["text"] == "Hi"
    assert ant_resp["stop_reason"] == "end_turn"
```

- [ ] **Step 2: Run test to verify it fails**

Run: `uv run --directory ai-service pytest tests/test_guardrails_and_gateway.py -v`
Expected: FAIL (`ModuleNotFoundError`).

- [ ] **Step 3: Implement `safety.py` and `adapter.py`**

`ai-service/app/guardrails/safety.py`:
```python
from dataclasses import dataclass, field
import re


@dataclass(frozen=True)
class SafetyResult:
    triggered: bool
    severity: str = "NONE"
    emergency_message: str = ""
    matched_reasons: list[str] = field(default_factory=list)


@dataclass(frozen=True)
class GroundingResult:
    valid: bool
    missing_chunk_ids: list[int] = field(default_factory=list)


class SafetyPreCheck:
    """患者端输入与体征数值前置确定性红线检查器。"""

    REDLINE_KEYWORDS = (
        "意识模糊",
        "昏迷",
        "酮症",
        "胸痛",
        "压榨感",
        "呼吸困难",
        "剧烈头痛",
        "视物模糊",
        "大汗淋漓",
        "抽搐",
    )

    def evaluate(self, text: str, metrics: dict[str, float] | None = None) -> SafetyResult:
        reasons: list[str] = []
        clean_text = text or ""
        for kw in self.REDLINE_KEYWORDS:
            if kw in clean_text:
                reasons.append(f"命中危急症状关键词: {kw}")

        if metrics:
            for key in ("fasting_glucose", "postprandial_glucose", "glucose"):
                if key in metrics and metrics[key] is not None:
                    val = float(metrics[key])
                    if val < 3.0 or val > 16.7:
                        reasons.append(f"血糖危急值 ({key}={val} mmol/L)")
            if "sbp" in metrics and metrics["sbp"] is not None and float(metrics["sbp"]) >= 180.0:
                reasons.append(f"收缩压危急值 (sbp={metrics['sbp']} mmHg)")
            if "dbp" in metrics and metrics["dbp"] is not None and float(metrics["dbp"]) >= 110.0:
                reasons.append(f"舒张压危急值 (dbp={metrics['dbp']} mmHg)")

        if reasons:
            return SafetyResult(
                triggered=True,
                severity="CRITICAL",
                emergency_message="【紧急医疗警示】检测到危急症状或指标异常，请立即前往最近急诊就医或拨打急救电话（120），系统已同步通知您的主管医生！",
                matched_reasons=reasons,
            )
        return SafetyResult(triggered=False)


class CitationGroundingChecker:
    """校验模型回答中的知识引用 chunk_id 是否真实存在于检索结果。"""

    CHUNK_TAG_RE = re.compile(r"\[chunk:(\d+)\]")

    def verify(self, answer_text: str, allowed_chunk_ids: set[int]) -> GroundingResult:
        cited = {int(m.group(1)) for m in self.CHUNK_TAG_RE.finditer(answer_text or "")}
        missing = sorted(cid for cid in cited if cid not in allowed_chunk_ids)
        return GroundingResult(valid=len(missing) == 0, missing_chunk_ids=missing)
```

`ai-service/app/gateway/adapter.py`:
```python
from fastapi import APIRouter, Request
import httpx

gateway_router = APIRouter(prefix="/gateway", tags=["gateway"])

DEFAULT_MODEL_MAP = {
    "claude-opus-5-5": "qwen2.5-72b-instruct",
    "claude-sonnet-5-5": "deepseek-chat",
    "claude-haiku-5-5": "qwen2.5-7b-instruct",
}


def translate_anthropic_to_openai_request(payload: dict, model_map: dict[str, str] | None = None) -> dict:
    mapping = model_map or DEFAULT_MODEL_MAP
    messages: list[dict] = []
    if payload.get("system"):
        sys_txt = payload["system"] if isinstance(payload["system"], str) else " ".join(
            b.get("text", "") for b in payload["system"] if isinstance(b, dict)
        )
        if sys_txt:
            messages.append({"role": "system", "content": sys_txt})
    for m in payload.get("messages", []):
        content = m.get("content", "")
        if isinstance(content, list):
            content = " ".join(b.get("text", "") for b in content if isinstance(b, dict) and b.get("type") == "text")
        messages.append({"role": m["role"], "content": content})

    model_name = mapping.get(payload.get("model", ""), payload.get("model", ""))
    return {
        "model": model_name,
        "messages": messages,
        "max_tokens": payload.get("max_tokens", 4096),
        "stream": False,
    }


def translate_openai_to_anthropic_response(oai_payload: dict, original_model: str) -> dict:
    choice = (oai_payload.get("choices") or [{}])[0]
    msg = choice.get("message", {})
    finish_map = {"stop": "end_turn", "length": "max_tokens", "tool_calls": "tool_use"}
    usage = oai_payload.get("usage", {})
    return {
        "id": oai_payload.get("id", "msg_gateway"),
        "type": "message",
        "role": "assistant",
        "model": original_model,
        "content": [{"type": "text", "text": msg.get("content", "")}],
        "stop_reason": finish_map.get(choice.get("finish_reason", "stop"), "end_turn"),
        "usage": {
            "input_tokens": usage.get("prompt_tokens", 0),
            "output_tokens": usage.get("completion_tokens", 0),
        },
    }


def forward_to_openai_compatible(target_base_url: str, api_key: str, anthropic_payload: dict, model_map: dict[str, str] | None = None) -> dict:
    oai_req = translate_anthropic_to_openai_request(anthropic_payload, model_map=model_map)
    with httpx.Client(timeout=60.0) as client:
        resp = client.post(
            f"{target_base_url.rstrip('/')}/v1/chat/completions",
            headers={"Authorization": f"Bearer {api_key}"},
            json=oai_req,
        )
        resp.raise_for_status()
        return translate_openai_to_anthropic_response(resp.json(), original_model=anthropic_payload.get("model", ""))
```

- [ ] **Step 4: Run test to verify it passes and commit**

Run: `uv run --directory ai-service pytest tests/test_guardrails_and_gateway.py -v`
Expected: PASS

```bash
git add ai-service/app/guardrails/ ai-service/app/gateway/ ai-service/tests/test_guardrails_and_gateway.py
git commit -m "feat(ai): add deterministic safety guardrails, citation checker, and OpenAI protocol gateway"
```

---

### Task 3: Role-Isolated MCP Servers & `mcp_config.json` Builder

**Files:**
- Create: `ai-service/app/mcp_servers/__init__.py`
- Create: `ai-service/app/mcp_servers/profiles.py`
- Create: `ai-service/app/mcp_servers/stdio_server.py`
- Test: `ai-service/tests/test_mcp_profiles.py`

**Interfaces:**
- Produces: `PROFILE_ALLOWED_TOOLS` (5 profiles: `ENRICHER`, `DOCTOR_COPILOT`, `PATIENT_COMPANION`, `CURATOR`, `RESEARCHER`), `build_mcp_config(profile, actor_id, workspace_dir) -> dict`, `McpToolDispatcher` (stdio JSON-RPC 2.0 handler enforcing profile tool allowlist + calling `core-service` `/internal/v1/*` and `HybridRetriever`).

- [ ] **Step 1: Write failing `ai-service/tests/test_mcp_profiles.py`**

```python
import pytest

from app.mcp_servers.profiles import PROFILE_ALLOWED_TOOLS, build_mcp_config
from app.mcp_servers.stdio_server import McpToolDispatcher


def test_patient_companion_and_researcher_tool_isolation(tmp_path):
    patient_tools = PROFILE_ALLOWED_TOOLS["PATIENT_COMPANION"]
    assert "create_intervention_draft" not in patient_tools
    assert "search_clinical_knowledge" not in patient_tools
    assert "search_patient_education" in patient_tools

    researcher_tools = PROFILE_ALLOWED_TOOLS["RESEARCHER"]
    assert "get_patient_summary" not in researcher_tools
    assert "create_intervention_draft" not in researcher_tools
    assert "get_deidentified_crf_matrix" in researcher_tools

    cfg = build_mcp_config("PATIENT_COMPANION", actor_id="12", workspace_dir=tmp_path)
    assert cfg["mcpServers"]["yfx-tools"]["env"]["YFX_MCP_PROFILE"] == "PATIENT_COMPANION"

    dispatcher = McpToolDispatcher(profile="PATIENT_COMPANION", actor_id="12")
    listed = {t["name"] for t in dispatcher.list_tools()}
    assert listed == set(patient_tools)

    with pytest.raises(PermissionError):
        dispatcher.call_tool("create_intervention_draft", {"patientPseudoId": "PSEUDO-1"})
```

- [ ] **Step 2: Run test to verify it fails**

Run: `uv run --directory ai-service pytest tests/test_mcp_profiles.py -v`
Expected: FAIL (`ModuleNotFoundError`).

- [ ] **Step 3: Implement `profiles.py` and `stdio_server.py`**

`ai-service/app/mcp_servers/profiles.py`:
```python
from pathlib import Path
import sys

PROFILE_ALLOWED_TOOLS: dict[str, tuple[str, ...]] = {
    "ENRICHER": (
        "get_raw_clinical_event",
        "get_disease_metric_definitions",
        "submit_enriched_clinical_data",
        "flag_for_human_review",
    ),
    "DOCTOR_COPILOT": (
        "get_patient_summary",
        "get_metric_trends",
        "get_active_alerts",
        "search_clinical_knowledge",
        "create_intervention_draft",
    ),
    "PATIENT_COMPANION": (
        "get_my_recent_metrics",
        "propose_metric_record",
        "search_patient_education",
        "escalate_to_doctor",
    ),
    "CURATOR": (
        "fetch_pending_knowledge_item",
        "search_clinical_knowledge",
        "submit_curation_result",
        "report_knowledge_conflict",
    ),
    "RESEARCHER": (
        "translate_and_preview_cohort",
        "get_deidentified_crf_matrix",
        "submit_crf_extraction_draft",
        "search_clinical_knowledge",
    ),
}


def build_mcp_config(profile: str, actor_id: str, workspace_dir: Path) -> dict:
    if profile not in PROFILE_ALLOWED_TOOLS:
        raise ValueError(f"Unknown MCP profile: {profile}")
    ai_service_root = str(Path(__file__).resolve().parents[2])
    return {
        "mcpServers": {
            "yfx-tools": {
                "command": sys.executable,
                "args": ["-m", "app.mcp_servers.stdio_server"],
                "env": {
                    "PYTHONPATH": ai_service_root,
                    "YFX_MCP_PROFILE": profile,
                    "YFX_MCP_ACTOR_ID": actor_id,
                    "YFX_WORKSPACE_DIR": str(workspace_dir),
                },
            }
        }
    }
```

`ai-service/app/mcp_servers/stdio_server.py`:
```python
import json
import os
import sys
from typing import Any

import httpx

from app.config import settings
from app.db import SessionLocal
from app.knowledge.embeddings import LocalHashEmbeddingProvider
from app.knowledge.retriever import HybridRetriever
from app.mcp_servers.profiles import PROFILE_ALLOWED_TOOLS

TOOL_SCHEMAS: dict[str, dict[str, Any]] = {
    "get_raw_clinical_event": {"description": "获取待加工原始临床事件", "inputSchema": {"type": "object", "properties": {"event_id": {"type": "integer"}}}},
    "get_disease_metric_definitions": {"description": "获取专病指标定义", "inputSchema": {"type": "object", "properties": {"disease_code": {"type": "string"}}, "required": ["disease_code"]}},
    "submit_enriched_clinical_data": {"description": "提交高置信度结构化加工结果", "inputSchema": {"type": "object", "properties": {"rawEventId": {"type": "integer"}, "patientId": {"type": "integer"}, "diseaseCode": {"type": "string"}, "sourceSystem": {"type": "string"}, "externalCode": {"type": "string"}, "sourceUnit": {"type": "string"}, "value": {"type": "number"}}, "required": ["patientId", "diseaseCode", "externalCode", "sourceUnit", "value"]}},
    "flag_for_human_review": {"description": "提交低置信度/歧义记录进人工复核池", "inputSchema": {"type": "object", "properties": {"rawEventId": {"type": "integer"}, "patientId": {"type": "integer"}, "diseaseCode": {"type": "string"}, "proposedPayloadJson": {"type": "string"}, "inferredTagsJson": {"type": "string"}, "confidence": {"type": "number"}, "evidenceExcerpt": {"type": "string"}}, "required": ["rawEventId", "patientId", "diseaseCode", "proposedPayloadJson", "confidence"]}},
    "get_patient_summary": {"description": "读取脱敏患者专病摘要", "inputSchema": {"type": "object", "properties": {"patientPseudoId": {"type": "string"}}, "required": ["patientPseudoId"]}},
    "get_metric_trends": {"description": "查询患者近期指标趋势", "inputSchema": {"type": "object", "properties": {"patientPseudoId": {"type": "string"}}, "required": ["patientPseudoId"]}},
    "get_active_alerts": {"description": "查询患者未处理预警", "inputSchema": {"type": "object", "properties": {"patientPseudoId": {"type": "string"}}, "required": ["patientPseudoId"]}},
    "search_clinical_knowledge": {"description": "检索医生级与全部活跃专病知识库", "inputSchema": {"type": "object", "properties": {"query": {"type": "string"}, "disease_code": {"type": "string"}, "top_k": {"type": "integer"}}, "required": ["query", "disease_code"]}},
    "create_intervention_draft": {"description": "生成临床干预草稿供医生审核", "inputSchema": {"type": "object", "properties": {"patientPseudoId": {"type": "string"}, "diseaseCode": {"type": "string"}, "draftType": {"type": "string"}, "contentJson": {"type": "string"}, "citationsJson": {"type": "string"}}, "required": ["patientPseudoId", "diseaseCode", "draftType", "contentJson"]}},
    "get_my_recent_metrics": {"description": "患者查询本人近期指标", "inputSchema": {"type": "object", "properties": {"patientPseudoId": {"type": "string"}}, "required": ["patientPseudoId"]}},
    "propose_metric_record": {"description": "解析生成待患者确认的打卡卡片", "inputSchema": {"type": "object", "properties": {"metricCode": {"type": "string"}, "value": {"type": "number"}, "unit": {"type": "string"}}, "required": ["metricCode", "value", "unit"]}},
    "search_patient_education": {"description": "仅检索面向患者的科普知识库", "inputSchema": {"type": "object", "properties": {"query": {"type": "string"}, "disease_code": {"type": "string"}, "top_k": {"type": "integer"}}, "required": ["query", "disease_code"]}},
    "escalate_to_doctor": {"description": "触发向主管医生升级告警", "inputSchema": {"type": "object", "properties": {"reason": {"type": "string"}}, "required": ["reason"]}},
    "fetch_pending_knowledge_item": {"description": "获取待审核知识条目", "inputSchema": {"type": "object", "properties": {"doc_id": {"type": "integer"}}}},
    "submit_curation_result": {"description": "提交文献审核结果", "inputSchema": {"type": "object", "properties": {"doc_id": {"type": "integer"}, "status": {"type": "string"}}}},
    "report_knowledge_conflict": {"description": "登记知识冲突", "inputSchema": {"type": "object", "properties": {"summary": {"type": "string"}}}},
    "translate_and_preview_cohort": {"description": "预览脱敏科研队列", "inputSchema": {"type": "object", "properties": {"project_id": {"type": "integer"}}}},
    "get_deidentified_crf_matrix": {"description": "读取脱敏受试者CRF矩阵", "inputSchema": {"type": "object", "properties": {"project_id": {"type": "integer"}}, "required": ["project_id"]}},
    "submit_crf_extraction_draft": {"description": "提交CRF抽取草稿", "inputSchema": {"type": "object", "properties": {"subject_code": {"type": "string"}, "values_json": {"type": "string"}}}},
}


class McpToolDispatcher:
    """按 Runtime Profile 物理隔离并分发 MCP 工具调用。"""

    ROLE_HEADER_MAP = {
        "ENRICHER": "SYSTEM",
        "DOCTOR_COPILOT": "DOCTOR",
        "PATIENT_COMPANION": "PATIENT",
        "CURATOR": "SYSTEM",
        "RESEARCHER": "RESEARCHER",
    }

    def __init__(self, profile: str, actor_id: str, core_url: str | None = None) -> None:
        if profile not in PROFILE_ALLOWED_TOOLS:
            raise ValueError(f"Unknown MCP profile: {profile}")
        self.profile = profile
        self.actor_id = actor_id
        self.allowed_tools = set(PROFILE_ALLOWED_TOOLS[profile])
        self.core_url = (core_url or settings.core_service_url).rstrip("/")

    def list_tools(self) -> list[dict[str, Any]]:
        return [{"name": name, **TOOL_SCHEMAS[name]} for name in PROFILE_ALLOWED_TOOLS[self.profile]]

    def _headers(self) -> dict[str, str]:
        return {
            "X-Internal-Service-Token": settings.internal_service_token,
            "X-Actor-Role": self.ROLE_HEADER_MAP[self.profile],
            "X-Actor-Id": self.actor_id,
        }

    def call_tool(self, name: str, arguments: dict[str, Any]) -> dict[str, Any]:
        if name not in self.allowed_tools:
            raise PermissionError(f"Tool '{name}' is not permitted for profile '{self.profile}'")

        if name in {"search_clinical_knowledge", "search_patient_education"}:
            caller_role = "PATIENT" if name == "search_patient_education" else "DOCTOR"
            retriever = HybridRetriever(LocalHashEmbeddingProvider(settings.embedding_model_id, settings.embedding_dim))
            with SessionLocal() as db:
                hits = retriever.search(db, query=arguments["query"], disease_code=arguments["disease_code"], caller_role=caller_role, top_k=arguments.get("top_k", 5))
                return {"hits": [h.__dict__ for h in hits]}

        if name == "propose_metric_record":
            return {"confirmationRequired": True, "metric": arguments}

        with httpx.Client(timeout=15.0) as client:
            if name in {"get_patient_summary", "get_metric_trends", "get_active_alerts", "get_my_recent_metrics"}:
                resp = client.get(f"{self.core_url}/internal/v1/patients/{arguments['patientPseudoId']}/summary", headers=self._headers())
                resp.raise_for_status()
                return resp.json()
            if name == "create_intervention_draft":
                resp = client.post(f"{self.core_url}/internal/v1/interventions/drafts", headers=self._headers(), json=arguments)
                resp.raise_for_status()
                return resp.json()
            if name == "submit_enriched_clinical_data":
                resp = client.post(f"{self.core_url}/internal/v1/enrichment/commit", headers=self._headers(), json=arguments)
                resp.raise_for_status()
                return resp.json()
            if name == "flag_for_human_review":
                resp = client.post(f"{self.core_url}/internal/v1/enrichment/flag", headers=self._headers(), json=arguments)
                resp.raise_for_status()
                return resp.json()
            if name == "get_disease_metric_definitions":
                resp = client.get(f"{self.core_url}/api/clinical/v1/diseases/{arguments['disease_code']}/metrics")
                resp.raise_for_status()
                return resp.json()
            if name == "get_deidentified_crf_matrix":
                resp = client.get(f"{self.core_url}/api/clinical/v1/research/projects/{arguments['project_id']}/export", params={"actorId": self.actor_id})
                resp.raise_for_status()
                return {"rows": resp.json()}

        return {"status": "ok", "tool": name, "arguments": arguments}


def main() -> None:
    dispatcher = McpToolDispatcher(
        profile=os.environ.get("YFX_MCP_PROFILE", "DOCTOR_COPILOT"),
        actor_id=os.environ.get("YFX_MCP_ACTOR_ID", "SYSTEM"),
    )
    for line in sys.stdin:
        line = line.strip()
        if not line:
            continue
        req = json.loads(line)
        req_id = req.get("id")
        method = req.get("method")
        params = req.get("params", {})
        try:
            if method == "initialize":
                result = {"protocolVersion": "2024-11-05", "capabilities": {"tools": {}}, "serverInfo": {"name": "yfx-mcp", "version": "0.1.0"}}
            elif method == "tools/list":
                result = {"tools": dispatcher.list_tools()}
            elif method == "tools/call":
                res = dispatcher.call_tool(params["name"], params.get("arguments", {}))
                result = {"content": [{"type": "text", "text": json.dumps(res, ensure_ascii=False)}]}
            else:
                result = {}
            sys.stdout.write(json.dumps({"jsonrpc": "2.0", "id": req_id, "result": result}) + "\n")
        except Exception as exc:
            sys.stdout.write(json.dumps({"jsonrpc": "2.0", "id": req_id, "error": {"code": -32000, "message": str(exc)}}) + "\n")
        sys.stdout.flush()


if __name__ == "__main__":
    main()
```

- [ ] **Step 4: Run test to verify it passes and commit**

Run: `uv run --directory ai-service pytest tests/test_mcp_profiles.py -v`
Expected: PASS

```bash
git add ai-service/app/mcp_servers/ ai-service/tests/test_mcp_profiles.py
git commit -m "feat(ai): add role-isolated MCP servers and mcp_config builder"
```

---

### Task 4: Multica-style Claude Code Worker & Sandbox Executor

**Files:**
- Create: `ai-service/app/runtime/worker.py`
- Test: `ai-service/tests/test_runtime_worker.py`

**Interfaces:**
- Consumes: `RunQueueService`, `build_mcp_config`, `CitationGroundingChecker`.
- Produces: `ClaudeStreamExecutor` (protocol) + `SubprocessClaudeExecutor` (drives `claude -p ... --output-format stream-json --max-turns <N> --max-budget-usd <X> --mcp-config <path>`), `RuntimeWorker.process_next_run(db, worker_id="worker-1") -> AgentRun | None`, `parse_stream_json_line(line) -> list[tuple[str, dict]]`.

- [ ] **Step 1: Write failing `ai-service/tests/test_runtime_worker.py`**

```python
import json
from pathlib import Path
from sqlalchemy import create_engine

from app.db import create_session_factory, init_sqlite_schema
from app.runtime.queue import RunQueueService
from app.runtime.worker import RuntimeWorker, parse_stream_json_line


class FakeStreamExecutor:
    def __init__(self, lines: list[str]) -> None:
        self.lines = lines
        self.seen_workspace: Path | None = None

    def execute(self, prompt: str, workspace_dir: Path, mcp_config_path: Path, max_turns: int = 8, max_budget_usd: float = 1.0):
        self.seen_workspace = workspace_dir
        assert (workspace_dir / "SKILL.md").exists()
        assert mcp_config_path.exists()
        for ln in self.lines:
            yield ln


def test_worker_provisions_sandbox_parses_stream_json_and_cleans_up(tmp_path):
    skills_root = tmp_path / "skills"
    (skills_root / "disease-t2dm").mkdir(parents=True)
    (skills_root / "disease-t2dm" / "SKILL.md").write_text("# T2DM Skill", encoding="utf-8")

    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    stream_lines = [
        json.dumps({"type": "assistant", "message": {"content": [{"type": "thinking", "thinking": "Checking glucose trend"}, {"type": "tool_use", "name": "get_patient_summary", "input": {"patientPseudoId": "PSEUDO-1"}}]}}),
        json.dumps({"type": "assistant", "message": {"content": [{"type": "text", "text": "建议继续监测空腹血糖。"}]}}),
        json.dumps({"type": "result", "result": "建议继续监测空腹血糖。"}),
    ]

    with Session() as db:
        q = RunQueueService()
        run = q.enqueue_run(db, role_profile="DOCTOR_COPILOT", disease_code="T2DM", prompt="生成诊前摘要", context={"actor_id": "DOC-1"})
        executor = FakeStreamExecutor(stream_lines)
        worker = RuntimeWorker(skills_dir=skills_root, work_root=tmp_path / "runs", executor=executor)
        done = worker.process_next_run(db, worker_id="w-1")

        assert done is not None
        assert done.status == "COMPLETED"
        assert "建议继续监测空腹血糖" in (done.final_output or "")
        assert [e.event_type for e in done.events] == ["thinking", "tool_use", "text", "result"]
        assert executor.seen_workspace is not None and not executor.seen_workspace.exists()


def test_parse_stream_json_handles_plain_text_fallback():
    events = parse_stream_json_line("not json")
    assert events == [("raw", {"line": "not json"})]
```

- [ ] **Step 2: Run test to verify it fails**

Run: `uv run --directory ai-service pytest tests/test_runtime_worker.py -v`
Expected: FAIL (`ModuleNotFoundError`).

- [ ] **Step 3: Implement `ai-service/app/runtime/worker.py`**

```python
from collections.abc import Iterator
import json
from pathlib import Path
import shutil
import subprocess
from typing import Protocol

from sqlalchemy.orm import Session

from app.mcp_servers.profiles import build_mcp_config
from app.runtime.models import AgentRun
from app.runtime.queue import RunQueueService

ROLE_SKILL_MAP = {
    "ENRICHER": "data-enricher",
    "CURATOR": "knowledge-curator",
    "PATIENT_COMPANION": "patient-companion",
    "RESEARCHER": "clinical-researcher",
}

DISEASE_SKILL_MAP = {
    "T2DM": "disease-t2dm",
    "HTN": "disease-htn",
}


class ClaudeStreamExecutor(Protocol):
    def execute(
        self,
        prompt: str,
        workspace_dir: Path,
        mcp_config_path: Path,
        max_turns: int = 8,
        max_budget_usd: float = 1.0,
    ) -> Iterator[str]:
        ...


class SubprocessClaudeExecutor:
    """调用本地 Claude Code CLI 并以 stream-json 流式读取执行事件。"""

    def __init__(self, claude_bin: str = "claude") -> None:
        self._bin = claude_bin

    def execute(
        self,
        prompt: str,
        workspace_dir: Path,
        mcp_config_path: Path,
        max_turns: int = 8,
        max_budget_usd: float = 1.0,
    ) -> Iterator[str]:
        cmd = [
            self._bin,
            "-p",
            prompt,
            "--output-format",
            "stream-json",
            "--verbose",
            "--max-turns",
            str(max_turns),
            "--max-budget-usd",
            str(max_budget_usd),
            "--mcp-config",
            str(mcp_config_path),
        ]
        proc = subprocess.Popen(
            cmd,
            cwd=str(workspace_dir),
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            encoding="utf-8",
        )
        assert proc.stdout is not None
        for line in proc.stdout:
            line = line.strip()
            if line:
                yield line
        rc = proc.wait()
        if rc != 0:
            err = proc.stderr.read() if proc.stderr else ""
            raise RuntimeError(f"Claude Code exited with {rc}: {err.strip()}")


def parse_stream_json_line(line: str) -> list[tuple[str, dict]]:
    try:
        obj = json.loads(line)
    except json.JSONDecodeError:
        return [("raw", {"line": line})]

    events: list[tuple[str, dict]] = []
    msg_type = obj.get("type")
    if msg_type == "assistant":
        for block in obj.get("message", {}).get("content", []):
            btype = block.get("type")
            if btype == "thinking":
                events.append(("thinking", {"thinking": block.get("thinking", "")}))
            elif btype == "tool_use":
                events.append(("tool_use", {"name": block.get("name", ""), "input": block.get("input", {})}))
            elif btype == "text":
                events.append(("text", {"text": block.get("text", "")}))
    elif msg_type == "result":
        events.append(("result", {"result": obj.get("result", "")}))
    else:
        events.append((msg_type or "event", obj))
    return events


class RuntimeWorker:
    """认领队列任务、准备隔离工作区并执行 Claude Code Runtime。"""

    def __init__(
        self,
        skills_dir: Path | None = None,
        work_root: Path | None = None,
        executor: ClaudeStreamExecutor | None = None,
    ) -> None:
        repo_root = Path(__file__).resolve().parents[3]
        self._skills_dir = Path(skills_dir or (repo_root / "skills"))
        self._work_root = Path(work_root or Path("/tmp/yfx-runs"))
        self._executor = executor or SubprocessClaudeExecutor()
        self._queue = RunQueueService()

    def _prepare_workspace(self, run: AgentRun, workspace: Path) -> Path:
        workspace.mkdir(parents=True, exist_ok=True)
        skill_name = ROLE_SKILL_MAP.get(run.role_profile) or DISEASE_SKILL_MAP.get(run.disease_code, "disease-t2dm")
        skill_src = self._skills_dir / skill_name
        if skill_src.exists():
            for item in skill_src.iterdir():
                dest = workspace / item.name
                if item.is_dir():
                    shutil.copytree(item, dest, dirs_exist_ok=True)
                else:
                    shutil.copy2(item, dest)
        else:
            (workspace / "SKILL.md").write_text(f"# {skill_name}\nDefault clinical protocol.\n", encoding="utf-8")

        (workspace / "context.json").write_text(run.context_json, encoding="utf-8")
        ctx = json.loads(run.context_json or "{}")
        actor_id = str(ctx.get("actor_id", "SYSTEM"))
        mcp_cfg = build_mcp_config(run.role_profile, actor_id=actor_id, workspace_dir=workspace)
        mcp_path = workspace / "mcp_config.json"
        mcp_path.write_text(json.dumps(mcp_cfg, ensure_ascii=False, indent=2), encoding="utf-8")
        return mcp_path

    def process_next_run(self, db: Session, worker_id: str = "worker-1") -> AgentRun | None:
        run = self._queue.claim_next_run(db, worker_id=worker_id)
        if run is None:
            return None

        self._queue.mark_running(db, run.id)
        workspace = self._work_root / f"run-{run.id}"
        try:
            mcp_path = self._prepare_workspace(run, workspace)
            skill_text = (workspace / "SKILL.md").read_text(encoding="utf-8")
            composed_prompt = f"{skill_text}\n\n---\nContext file: context.json\nTask:\n{run.prompt}"
            text_chunks: list[str] = []
            final_result: str | None = None

            for raw_line in self._executor.execute(composed_prompt, workspace, mcp_path):
                for evt_type, payload in parse_stream_json_line(raw_line):
                    self._queue.append_event(db, run.id, evt_type, payload)
                    if evt_type == "text":
                        text_chunks.append(payload.get("text", ""))
                    elif evt_type == "result":
                        final_result = payload.get("result")

            output = final_result if final_result is not None else "\n".join(text_chunks)
            self._queue.complete_run(db, run.id, final_output=output)
        except Exception as exc:
            self._queue.fail_run(db, run.id, str(exc))
        finally:
            shutil.rmtree(workspace, ignore_errors=True)

        return self._queue.get_run(db, run.id)
```

- [ ] **Step 4: Run test to verify it passes and commit**

Run: `uv run --directory ai-service pytest tests/test_runtime_worker.py -v`
Expected: PASS

```bash
git add ai-service/app/runtime/worker.py ai-service/tests/test_runtime_worker.py
git commit -m "feat(ai): add Multica-style Claude Code worker and isolated sandbox"
```

---

### Task 5: Specialty & Operational Skill Packages (`skills/` + Deterministic Scripts)

**Files:**
- Create: `skills/data-enricher/SKILL.md`
- Create: `skills/disease-t2dm/SKILL.md`
- Create: `skills/disease-t2dm/scripts/calc_glycemic_metrics.py`
- Create: `skills/disease-htn/SKILL.md`
- Create: `skills/disease-htn/scripts/calc_bp_load.py`
- Create: `skills/knowledge-curator/SKILL.md`
- Create: `skills/patient-companion/SKILL.md`
- Create: `skills/clinical-researcher/SKILL.md`
- Create: `skills/clinical-researcher/scripts/run_clinical_stats.py`
- Test: `ai-service/tests/test_skill_scripts.py`

**Interfaces:**
- Produces: Deterministic CLI/library scripts `calc_glycemic_metrics.py` (mean, SD, CV%, TIR 3.9–10.0 mmol/L), `calc_bp_load.py` (mean SBP/DBP, BP load % >= 140/90), and `run_clinical_stats.py` (Table 1 group comparisons via `scipy.stats` Welch t-test / Mann-Whitney U / Chi-square, plus Kaplan-Meier survival step table).

- [ ] **Step 1: Write failing `ai-service/tests/test_skill_scripts.py`**

```python
import importlib.util
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]


def _load_module(rel_path: str):
    spec = importlib.util.spec_from_file_location("mod", REPO_ROOT / rel_path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def test_glycemic_and_bp_and_research_stats_scripts():
    for skill in ("data-enricher", "disease-t2dm", "disease-htn", "knowledge-curator", "patient-companion", "clinical-researcher"):
        assert (REPO_ROOT / "skills" / skill / "SKILL.md").exists()

    gly = _load_module("skills/disease-t2dm/scripts/calc_glycemic_metrics.py")
    res = gly.compute_glycemic_metrics([5.5, 6.8, 9.2, 11.5])
    assert res["count"] == 4
    assert res["tir_pct"] == 75.0
    assert res["cv_pct"] > 0

    bp = _load_module("skills/disease-htn/scripts/calc_bp_load.py")
    bp_res = bp.compute_bp_load([{"sbp": 128, "dbp": 78}, {"sbp": 146, "dbp": 92}])
    assert bp_res["elevated_load_pct"] == 50.0

    stats_mod = _load_module("skills/clinical-researcher/scripts/run_clinical_stats.py")
    rows = [
        {"group_arm": "INT", "age": 55, "hba1c": 7.1, "event": 0, "time_days": 90},
        {"group_arm": "INT", "age": 58, "hba1c": 7.3, "event": 0, "time_days": 120},
        {"group_arm": "INT", "age": 60, "hba1c": 7.0, "event": 1, "time_days": 60},
        {"group_arm": "CTRL", "age": 61, "hba1c": 8.9, "event": 1, "time_days": 40},
        {"group_arm": "CTRL", "age": 63, "hba1c": 9.2, "event": 1, "time_days": 55},
        {"group_arm": "CTRL", "age": 59, "hba1c": 8.7, "event": 0, "time_days": 100},
    ]
    summary = stats_mod.compute_table1_and_survival(rows, numeric_cols=["age", "hba1c"])
    assert summary["groups"]["INT"]["n"] == 3
    assert summary["comparisons"]["hba1c"]["p_value"] < 0.05
    assert len(summary["kaplan_meier"]["INT"]) >= 1
```

- [ ] **Step 2: Run test to verify it fails**

Run: `uv run --directory ai-service pytest tests/test_skill_scripts.py -v`
Expected: FAIL (`AssertionError` / `FileNotFoundError`).

- [ ] **Step 3: Create the 6 `SKILL.md` files and 3 deterministic Python scripts**

`skills/data-enricher/SKILL.md`:
```markdown
---
name: data-enricher
description: 落库前临床原始报文二次加工与专病特征抽取规程
---

1. 调用 `get_raw_clinical_event` 与 `get_disease_metric_definitions` 获取原始报文与专病标准编码定义。
2. 从非结构化病历或化验单抽取结构化指标，识别餐别/体位等专病上下文标签与可疑单位（如 mg/dL vs mmol/L）。
3. 置信度 `>= 0.85` 的明确数值映射调用 `submit_enriched_clinical_data` 自动入库；置信度 `< 0.85` 或存在并发症/临床分期推断的记录调用 `flag_for_human_review` 进入人工复核池。
```

`skills/disease-t2dm/SKILL.md`:
```markdown
---
name: disease-t2dm
description: 2型糖尿病（T2DM）医生临床辅助与随访评估规程
---

1. 调用 `get_patient_summary`、`get_metric_trends` 和 `get_active_alerts` 读取脱敏患者专病快照与近期血糖趋势。
2. 严禁心算 TIR 或血糖变异系数，必须运行 `scripts/calc_glycemic_metrics.py` 获取确定性统计结果。
3. 调用 `search_clinical_knowledge` 检索权威指南与最新文献（附带 `[chunk:<id>]` 引用溯源）。
4. 如需给出随访或复查建议，调用 `create_intervention_draft` 生成待审草稿供医生签发。
```

`skills/disease-t2dm/scripts/calc_glycemic_metrics.py`:
```python
import json
import math
import sys


def compute_glycemic_metrics(values: list[float], tir_low: float = 3.9, tir_high: float = 10.0) -> dict:
    if not values:
        return {"count": 0, "mean": None, "sd": None, "cv_pct": None, "tir_pct": None}
    n = len(values)
    mean = sum(values) / n
    variance = sum((v - mean) ** 2 for v in values) / max(1, n - 1) if n > 1 else 0.0
    sd = math.sqrt(variance)
    cv_pct = (sd / mean * 100.0) if mean > 0 else 0.0
    in_range = sum(1 for v in values if tir_low <= v <= tir_high)
    return {
        "count": n,
        "mean": round(mean, 2),
        "sd": round(sd, 2),
        "cv_pct": round(cv_pct, 2),
        "tir_pct": round(in_range / n * 100.0, 2),
    }


if __name__ == "__main__":
    nums = [float(x) for x in json.loads(sys.argv[1])]
    print(json.dumps(compute_glycemic_metrics(nums)))
```

`skills/disease-htn/SKILL.md`:
```markdown
---
name: disease-htn
description: 原发性高血压（HTN）医生临床辅助与随访评估规程
---

1. 调用 `get_patient_summary` 与 `get_active_alerts` 评估患者近期收缩压/舒张压波动与晨峰风险。
2. 运行 `scripts/calc_bp_load.py` 计算血压负荷与达标率。
3. 调用 `search_clinical_knowledge` 检索高血压指南并严格标注 `[chunk:<id>]`。
4. 随访建议必须通过 `create_intervention_draft` 提交草稿。
```

`skills/disease-htn/scripts/calc_bp_load.py`:
```python
import json
import sys


def compute_bp_load(readings: list[dict[str, float]], sbp_limit: float = 140.0, dbp_limit: float = 90.0) -> dict:
    if not readings:
        return {"count": 0, "mean_sbp": None, "mean_dbp": None, "elevated_load_pct": None}
    n = len(readings)
    mean_sbp = sum(float(r["sbp"]) for r in readings) / n
    mean_dbp = sum(float(r["dbp"]) for r in readings) / n
    elevated = sum(1 for r in readings if float(r["sbp"]) >= sbp_limit or float(r["dbp"]) >= dbp_limit)
    return {
        "count": n,
        "mean_sbp": round(mean_sbp, 1),
        "mean_dbp": round(mean_dbp, 1),
        "elevated_load_pct": round(elevated / n * 100.0, 2),
    }


if __name__ == "__main__":
    data = json.loads(sys.argv[1])
    print(json.dumps(compute_bp_load(data)))
```

`skills/knowledge-curator/SKILL.md`:
```markdown
---
name: knowledge-curator
description: 多源专病文献初筛、PICO 归纳与 Tier 权威冲突检测规程
---

1. 评估相关性与研究类型（`AUTO_PASS` / `NEEDS_REVIEW` / `REJECTED`）。
2. 提取 PICO 要素、医生专业版摘要与患者科普版摘要。
3. 比对现有同专病活跃切片；Tier 2/3 新文献不得覆盖 Tier 1 指南。
```

`skills/patient-companion/SKILL.md`:
```markdown
---
name: patient-companion
description: 患者端安全随访陪伴、自然语言打卡抽取与科普问答规程
---

1. 若患者输入指标数值，调用 `propose_metric_record` 生成待确认卡片，由患者本人点击确认后落库。
2. 回答医学科普仅允许调用 `search_patient_education` 并引用 `[chunk:<id>]`；严禁给出确定性诊断或擅自调整处方药剂量。
3. 若出现无法解答或持续不适，调用 `escalate_to_doctor` 提醒主管医生。
```

`skills/clinical-researcher/SKILL.md`:
```markdown
---
name: clinical-researcher
description: 专病临床科研队列筛选、CRF 变量抽取与确定性统计分析规程
---

1. 调用 `get_deidentified_crf_matrix` 获取仅含 `subject_code` 的脱敏科研矩阵（严禁反查患者真实身份）。
2. 所有假设检验与生存分析必须运行 `scripts/run_clinical_stats.py`，严禁手算或编造 p 值。
3. 结合 `search_clinical_knowledge` 对比国内外最新文献与临床试验设计。
```

`skills/clinical-researcher/scripts/run_clinical_stats.py`:
```python
import json
import sys
import numpy as np
from scipy import stats


def _kaplan_meier(times: list[float], events: list[int]) -> list[dict]:
    paired = sorted(zip(times, events), key=lambda x: x[0])
    n_at_risk = len(paired)
    surv = 1.0
    curve = [{"time": 0.0, "survival": 1.0, "at_risk": n_at_risk}]
    i = 0
    while i < len(paired):
        t = paired[i][0]
        d = 0
        c = 0
        while i < len(paired) and paired[i][0] == t:
            if paired[i][1] == 1:
                d += 1
            else:
                c += 1
            i += 1
        if d > 0 and n_at_risk > 0:
            surv *= (1.0 - d / n_at_risk)
            curve.append({"time": float(t), "survival": round(surv, 4), "at_risk": n_at_risk})
        n_at_risk -= (d + c)
    return curve


def compute_table1_and_survival(rows: list[dict], numeric_cols: list[str], group_col: str = "group_arm") -> dict:
    groups_map: dict[str, list[dict]] = {}
    for r in rows:
        g = str(r.get(group_col, "ALL"))
        groups_map.setdefault(g, []).append(r)

    groups_out: dict[str, dict] = {}
    for g, g_rows in groups_map.items():
        col_stats = {}
        for col in numeric_cols:
            vals = [float(r[col]) for r in g_rows if r.get(col) is not None]
            if vals:
                col_stats[col] = {
                    "n": len(vals),
                    "mean": round(float(np.mean(vals)), 3),
                    "sd": round(float(np.std(vals, ddof=1)) if len(vals) > 1 else 0.0, 3),
                    "median": round(float(np.median(vals)), 3),
                }
        groups_out[g] = {"n": len(g_rows), "metrics": col_stats}

    comparisons = {}
    group_names = list(groups_map.keys())
    if len(group_names) == 2:
        g1, g2 = group_names[0], group_names[1]
        for col in numeric_cols:
            v1 = [float(r[col]) for r in groups_map[g1] if r.get(col) is not None]
            v2 = [float(r[col]) for r in groups_map[g2] if r.get(col) is not None]
            if len(v1) >= 2 and len(v2) >= 2:
                stat, p_val = stats.ttest_ind(v1, v2, equal_var=False)
                comparisons[col] = {"test": "welch_t", "statistic": round(float(stat), 4), "p_value": round(float(p_val), 6)}

    km = {}
    for g, g_rows in groups_map.items():
        times = [float(r["time_days"]) for r in g_rows if r.get("time_days") is not None and r.get("event") is not None]
        events = [int(r["event"]) for r in g_rows if r.get("time_days") is not None and r.get("event") is not None]
        if times:
            km[g] = _kaplan_meier(times, events)

    return {"groups": groups_out, "comparisons": comparisons, "kaplan_meier": km}


if __name__ == "__main__":
    payload = json.loads(sys.argv[1])
    print(json.dumps(compute_table1_and_survival(payload["rows"], payload["numeric_cols"])))
```

- [ ] **Step 4: Run test to verify it passes and commit**

Run: `uv run --directory ai-service pytest tests/test_skill_scripts.py -v`
Expected: PASS

```bash
git add skills/ ai-service/tests/test_skill_scripts.py
git commit -m "feat(skills): add specialty disease, enricher, curator, companion, and research skills"
```

---

### Task 6: Enrichment, Research & Agent Run REST/SSE Router + Full M3 Verification

**Files:**
- Create: `ai-service/app/enrichment/__init__.py`
- Create: `ai-service/app/enrichment/service.py`
- Create: `ai-service/app/research/__init__.py`
- Create: `ai-service/app/research/service.py`
- Create: `ai-service/app/runtime/router.py`
- Modify: `ai-service/app/main.py`
- Test: `ai-service/tests/test_m3_routers.py`

**Interfaces:**
- Produces:
  - `ClinicalEnrichmentService.process_event(...)` (confidence `>= 0.85` -> `/internal/v1/enrichment/commit`, `< 0.85` -> `/internal/v1/enrichment/flag`)
  - `ResearchTranslatorService.translate_criteria(natural_query, disease_code)` & `run_statistics(rows, numeric_cols)`
  - REST/SSE endpoints: `POST /api/ai/v1/agent/runs`, `GET /api/ai/v1/agent/runs/{run_id}`, `GET /api/ai/v1/agent/runs/{run_id}/stream`, `POST /api/ai/v1/enrichment/process-event`, `POST /api/ai/v1/research/translate-criteria`, `POST /api/ai/v1/research/stats`.

- [ ] **Step 1: Write failing `ai-service/tests/test_m3_routers.py`**

```python
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.pool import StaticPool

from app.db import create_session_factory, get_db, init_sqlite_schema
from app.enrichment.service import EnrichmentProposal
from app.main import app
from app.runtime.router import get_enrichment_extractor, get_research_translator


class FakeEnrichmentExtractor:
    def extract(self, raw_text: str, disease_code: str) -> EnrichmentProposal:
        if "不确定" in raw_text:
            return EnrichmentProposal(metric_code="sbp", value=155.0, unit="mmHg", confidence=0.65, tags=["清晨高血压疑似"], excerpt=raw_text)
        return EnrichmentProposal(metric_code="fasting_glucose", value=7.8, unit="mmol/L", confidence=0.95, tags=["空腹"], excerpt=raw_text)


class FakeCriteriaTranslator:
    def translate(self, query: str, disease_code: str) -> dict:
        return {"minAge": 40, "maxAge": 75, "metricCode": "hba1c", "minMetricValue": 8.0}


def test_agent_redline_short_circuit_enrichment_gate_and_research_stats():
    engine = create_engine("sqlite:///:memory:", connect_args={"check_same_thread": False}, poolclass=StaticPool)
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    def override_db():
        with Session() as db:
            yield db

    app.dependency_overrides[get_db] = override_db
    app.dependency_overrides[get_enrichment_extractor] = lambda: FakeEnrichmentExtractor()
    app.dependency_overrides[get_research_translator] = lambda: FakeCriteriaTranslator()
    try:
        client = TestClient(app)

        # 1. Redline patient input short-circuits BEFORE worker/LLM
        red_resp = client.post("/api/ai/v1/agent/runs", json={
            "role_profile": "PATIENT_COMPANION",
            "disease_code": "T2DM",
            "prompt": "胸痛压榨感，血糖2.5",
            "metrics": {"fasting_glucose": 2.5},
        })
        assert red_resp.status_code == 200
        assert red_resp.json()["short_circuited"] is True
        assert "120" in red_resp.json()["final_output"]

        # 2. Normal run enqueues cleanly and streams SSE events
        run_resp = client.post("/api/ai/v1/agent/runs", json={
            "role_profile": "DOCTOR_COPILOT",
            "disease_code": "T2DM",
            "prompt": "查看患者趋势",
        })
        assert run_resp.status_code == 200
        run_id = run_resp.json()["id"]
        sse_resp = client.get(f"/api/ai/v1/agent/runs/{run_id}/stream")
        assert sse_resp.status_code == 200
        assert "text/event-stream" in sse_resp.headers["content-type"]

        # 3. Enrichment confidence gate routes >=0.85 vs <0.85
        committed = []
        flagged = []

        class StubCoreBridge:
            def commit_enrichment(self, payload):
                committed.append(payload)
                return {"id": 1}

            def flag_for_review(self, payload):
                flagged.append(payload)
                return {"id": 2, "reviewStatus": "PENDING"}

        from app.runtime.router import get_core_bridge
        app.dependency_overrides[get_core_bridge] = lambda: StubCoreBridge()

        r_high = client.post("/api/ai/v1/enrichment/process-event", json={
            "raw_event_id": 10, "patient_id": 1, "disease_code": "T2DM", "raw_text": "今早空腹血糖7.8mmol/L",
        })
        assert r_high.status_code == 200 and r_high.json()["route"] == "AUTO_COMMITTED"
        assert len(committed) == 1

        r_low = client.post("/api/ai/v1/enrichment/process-event", json={
            "raw_event_id": 11, "patient_id": 1, "disease_code": "HTN", "raw_text": "不确定是不是昨夜测的血压155",
        })
        assert r_low.status_code == 200 and r_low.json()["route"] == "FLAGGED_FOR_REVIEW"
        assert len(flagged) == 1

        # 4. Research translate & deterministic stats
        tr_resp = client.post("/api/ai/v1/research/translate-criteria", json={"query": "40-75岁糖化大于8", "disease_code": "T2DM"})
        assert tr_resp.status_code == 200
        assert tr_resp.json()["criteria"]["minMetricValue"] == 8.0

        st_resp = client.post("/api/ai/v1/research/stats", json={
            "rows": [
                {"group_arm": "A", "hba1c": 7.0}, {"group_arm": "A", "hba1c": 7.2},
                {"group_arm": "B", "hba1c": 9.1}, {"group_arm": "B", "hba1c": 9.3},
            ],
            "numeric_cols": ["hba1c"],
        })
        assert st_resp.status_code == 200
        assert st_resp.json()["comparisons"]["hba1c"]["p_value"] < 0.05
    finally:
        app.dependency_overrides.clear()
```

- [ ] **Step 2: Run test to verify it fails**

Run: `uv run --directory ai-service pytest tests/test_m3_routers.py -v`
Expected: FAIL (`ModuleNotFoundError`).

- [ ] **Step 3: Implement `enrichment/service.py`, `research/service.py`, `runtime/router.py`, and mount in `app/main.py`**

`ai-service/app/enrichment/service.py`:
```python
import json
from typing import Protocol

import anthropic
import httpx
from pydantic import BaseModel

from app.config import settings


class EnrichmentProposal(BaseModel):
    metric_code: str
    value: float
    unit: str
    confidence: float
    tags: list[str] = []
    excerpt: str = ""


class EnrichmentExtractor(Protocol):
    def extract(self, raw_text: str, disease_code: str) -> EnrichmentProposal:
        ...


class AnthropicEnrichmentExtractor:
    """使用官方 Anthropic SDK 对原始非结构化临床文本进行落库前专病抽取与消歧。"""

    def __init__(self, client: anthropic.Anthropic | None = None) -> None:
        self._client = client or anthropic.Anthropic()

    def extract(self, raw_text: str, disease_code: str) -> EnrichmentProposal:
        resp = self._client.beta.messages.create(
            model=settings.anthropic_model_primary,
            max_tokens=4096,
            betas=["server-side-fallback-2026-07-01"],
            fallbacks="default",
            thinking={"type": "adaptive"},
            output_config={
                "effort": "medium",
                "format": {"type": "json_schema", "schema": EnrichmentProposal.model_json_schema()},
            },
            messages=[{"role": "user", "content": f"专病: {disease_code}\n原始文本: {raw_text}\n请抽取标准化指标、单位、置信度(0-1)与专病特征标签。"}],
        )
        if resp.stop_reason == "refusal":
            return EnrichmentProposal(metric_code="unknown", value=0.0, unit="", confidence=0.0, excerpt=raw_text[:200])
        text = "".join(b.text for b in resp.content if getattr(b, "type", None) == "text")
        return EnrichmentProposal.model_validate_json(text)


class CoreServiceBridge:
    def __init__(self, core_url: str | None = None, token: str | None = None) -> None:
        self._url = (core_url or settings.core_service_url).rstrip("/")
        self._token = token or settings.internal_service_token

    def _headers(self) -> dict[str, str]:
        return {"X-Internal-Service-Token": self._token, "X-Actor-Role": "SYSTEM", "X-Actor-Id": "AI-ENRICHER"}

    def commit_enrichment(self, payload: dict) -> dict:
        with httpx.Client(timeout=15.0) as client:
            resp = client.post(f"{self._url}/internal/v1/enrichment/commit", headers=self._headers(), json=payload)
            resp.raise_for_status()
            return resp.json()

    def flag_for_review(self, payload: dict) -> dict:
        with httpx.Client(timeout=15.0) as client:
            resp = client.post(f"{self._url}/internal/v1/enrichment/flag", headers=self._headers(), json=payload)
            resp.raise_for_status()
            return resp.json()


class ClinicalEnrichmentService:
    CONFIDENCE_THRESHOLD = 0.85

    def __init__(self, extractor: EnrichmentExtractor, bridge: CoreServiceBridge) -> None:
        self._extractor = extractor
        self._bridge = bridge

    def process_event(self, raw_event_id: int, patient_id: int, disease_code: str, raw_text: str) -> dict:
        proposal = self._extractor.extract(raw_text, disease_code)
        if proposal.confidence >= self.CONFIDENCE_THRESHOLD:
            res = self._bridge.commit_enrichment({
                "rawEventId": raw_event_id,
                "patientId": patient_id,
                "diseaseCode": disease_code,
                "sourceSystem": "AI_ENRICHER",
                "externalCode": proposal.metric_code,
                "sourceUnit": proposal.unit,
                "value": proposal.value,
                "contextTagsJson": json.dumps({"tags": proposal.tags}, ensure_ascii=False),
            })
            return {"route": "AUTO_COMMITTED", "confidence": proposal.confidence, "result": res}
        res = self._bridge.flag_for_review({
            "rawEventId": raw_event_id,
            "patientId": patient_id,
            "diseaseCode": disease_code,
            "proposedPayloadJson": proposal.model_dump_json(),
            "inferredTagsJson": json.dumps(proposal.tags, ensure_ascii=False),
            "confidence": proposal.confidence,
            "evidenceExcerpt": proposal.excerpt or raw_text[:200],
        })
        return {"route": "FLAGGED_FOR_REVIEW", "confidence": proposal.confidence, "result": res}
```

`ai-service/app/research/service.py`:
```python
import importlib.util
import json
from pathlib import Path
from typing import Protocol

import anthropic
from pydantic import BaseModel

from app.config import settings


class CohortCriteria(BaseModel):
    minAge: int = 0
    maxAge: int = 120
    metricCode: str = ""
    minMetricValue: float | None = None


class CriteriaTranslator(Protocol):
    def translate(self, query: str, disease_code: str) -> dict:
        ...


class AnthropicCriteriaTranslator:
    """将自然语言科研设想翻译为 core-service 可执行的强类型纳排规则 JSON。"""

    def __init__(self, client: anthropic.Anthropic | None = None) -> None:
        self._client = client or anthropic.Anthropic()

    def translate(self, query: str, disease_code: str) -> dict:
        resp = self._client.beta.messages.create(
            model=settings.anthropic_model_primary,
            max_tokens=2048,
            betas=["server-side-fallback-2026-07-01"],
            fallbacks="default",
            thinking={"type": "adaptive"},
            output_config={
                "effort": "medium",
                "format": {"type": "json_schema", "schema": CohortCriteria.model_json_schema()},
            },
            messages=[{"role": "user", "content": f"专病: {disease_code}\n科研筛选描述: {query}"}],
        )
        text = "".join(b.text for b in resp.content if getattr(b, "type", None) == "text")
        return json.loads(text)


def run_deterministic_stats(rows: list[dict], numeric_cols: list[str], group_col: str = "group_arm") -> dict:
    script_path = Path(__file__).resolve().parents[3] / "skills" / "clinical-researcher" / "scripts" / "run_clinical_stats.py"
    spec = importlib.util.spec_from_file_location("run_clinical_stats", script_path)
    mod = importlib.util.module_from_spec(spec)
    assert spec is not None and spec.loader is not None
    spec.loader.exec_module(mod)
    return mod.compute_table1_and_survival(rows, numeric_cols=numeric_cols, group_col=group_col)
```

`ai-service/app/runtime/router.py`:
```python
import json
from fastapi import APIRouter, Depends, HTTPException
from fastapi.responses import StreamingResponse
from pydantic import BaseModel
from sqlalchemy.orm import Session

from app.db import get_db
from app.enrichment.service import AnthropicEnrichmentExtractor, ClinicalEnrichmentService, CoreServiceBridge, EnrichmentExtractor
from app.guardrails.safety import SafetyPreCheck
from app.research.service import AnthropicCriteriaTranslator, CriteriaTranslator, run_deterministic_stats
from app.runtime.queue import RunQueueService

agent_router = APIRouter(prefix="/api/ai/v1", tags=["agent-enrichment-research"])


def get_enrichment_extractor() -> EnrichmentExtractor:
    return AnthropicEnrichmentExtractor()


def get_core_bridge() -> CoreServiceBridge:
    return CoreServiceBridge()


def get_research_translator() -> CriteriaTranslator:
    return AnthropicCriteriaTranslator()


class CreateRunRequest(BaseModel):
    role_profile: str
    disease_code: str
    prompt: str
    priority: str = "interactive"
    context: dict = {}
    metrics: dict[str, float] | None = None


class ProcessEventRequest(BaseModel):
    raw_event_id: int
    patient_id: int
    disease_code: str
    raw_text: str


class TranslateCriteriaRequest(BaseModel):
    query: str
    disease_code: str


class ResearchStatsRequest(BaseModel):
    rows: list[dict]
    numeric_cols: list[str]
    group_col: str = "group_arm"


@agent_router.post("/agent/runs")
def create_agent_run(req: CreateRunRequest, db: Session = Depends(get_db)):
    if req.role_profile == "PATIENT_COMPANION":
        safety = SafetyPreCheck().evaluate(req.prompt, metrics=req.metrics)
        if safety.triggered:
            q = RunQueueService()
            run = q.enqueue_run(db, role_profile=req.role_profile, disease_code=req.disease_code, prompt=req.prompt, priority="interactive", context=req.context)
            q.append_event(db, run.id, "safety_short_circuit", {"reasons": safety.matched_reasons})
            q.complete_run(db, run.id, final_output=safety.emergency_message)
            return {"id": run.id, "status": "COMPLETED", "short_circuited": True, "final_output": safety.emergency_message}

    run = RunQueueService().enqueue_run(
        db,
        role_profile=req.role_profile,
        disease_code=req.disease_code,
        prompt=req.prompt,
        priority=req.priority,
        context=req.context,
    )
    return {"id": run.id, "status": run.status, "short_circuited": False}


@agent_router.get("/agent/runs/{run_id}")
def get_agent_run(run_id: int, db: Session = Depends(get_db)):
    run = RunQueueService().get_run(db, run_id)
    if run is None:
        raise HTTPException(status_code=404, detail="Run not found")
    return {
        "id": run.id,
        "status": run.status,
        "role_profile": run.role_profile,
        "final_output": run.final_output,
        "events": [{"id": e.id, "event_type": e.event_type, "payload": json.loads(e.payload_json)} for e in run.events],
    }


@agent_router.get("/agent/runs/{run_id}/stream")
def stream_agent_run(run_id: int, db: Session = Depends(get_db)):
    run = RunQueueService().get_run(db, run_id)
    if run is None:
        raise HTTPException(status_code=404, detail="Run not found")

    def event_gen():
        for evt in run.events:
            yield f"event: {evt.event_type}\ndata: {evt.payload_json}\n\n"
        yield f"event: status\ndata: {json.dumps({'status': run.status, 'final_output': run.final_output}, ensure_ascii=False)}\n\n"

    return StreamingResponse(event_gen(), media_type="text/event-stream")


@agent_router.post("/enrichment/process-event")
def process_enrichment_event(
    req: ProcessEventRequest,
    extractor: EnrichmentExtractor = Depends(get_enrichment_extractor),
    bridge: CoreServiceBridge = Depends(get_core_bridge),
):
    svc = ClinicalEnrichmentService(extractor=extractor, bridge=bridge)
    return svc.process_event(req.raw_event_id, req.patient_id, req.disease_code, req.raw_text)


@agent_router.post("/research/translate-criteria")
def translate_research_criteria(
    req: TranslateCriteriaRequest,
    translator: CriteriaTranslator = Depends(get_research_translator),
):
    return {"disease_code": req.disease_code, "criteria": translator.translate(req.query, req.disease_code)}


@agent_router.post("/research/stats")
def compute_research_stats(req: ResearchStatsRequest):
    return run_deterministic_stats(req.rows, numeric_cols=req.numeric_cols, group_col=req.group_col)
```

Update `ai-service/app/main.py` to mount `agent_router` alongside `knowledge_router`.

- [ ] **Step 4: Run full M3 test suite and commit**

Run: `uv run --directory ai-service pytest -v`
Expected: All M2 + M3 tests PASS.

```bash
git add ai-service/
git commit -m "feat(ai): add enrichment, research stats, and agent run SSE endpoints"
```

