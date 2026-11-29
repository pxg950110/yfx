"""Agent 运行编排、富集分流与科研纳排 REST 及 SSE 路由模块。"""

import json
import time
from typing import Literal

from fastapi import APIRouter, Depends, HTTPException, Query
from fastapi.responses import StreamingResponse
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session

from app.db import get_db
from app.enrichment.service import (
    AnthropicEnrichmentExtractor,
    ClinicalEnrichmentService,
    CoreServiceBridge,
    EnrichmentExtractor,
)
from app.guardrails.safety import SafetyPreCheck
from app.mcp_servers.profiles import PROFILE_ALLOWED_TOOLS
from app.research.service import (
    AnthropicCriteriaTranslator,
    CriteriaTranslator,
    run_deterministic_stats,
)
from app.runtime.queue import RunQueueService

agent_router = APIRouter(prefix="/api/ai/v1", tags=["agent-enrichment-research"])


def get_enrichment_extractor() -> EnrichmentExtractor:
    """获取富集抽取器依赖。"""
    return AnthropicEnrichmentExtractor()


def get_core_bridge() -> CoreServiceBridge:
    """获取 Core 服务桥接器依赖。"""
    return CoreServiceBridge()


def get_research_translator() -> CriteriaTranslator:
    """获取科研纳排规则翻译器依赖。"""
    return AnthropicCriteriaTranslator()


class CreateRunRequest(BaseModel):
    """创建 Agent 执行请求体。"""

    role_profile: str
    disease_code: str
    prompt: str
    priority: Literal["interactive", "background"] = "interactive"
    context: dict = Field(default_factory=dict)
    metrics: dict[str, float] | None = None


class ProcessEventRequest(BaseModel):
    """临床事件富集请求体。"""

    raw_event_id: int
    patient_id: int
    disease_code: str
    raw_text: str


class TranslateCriteriaRequest(BaseModel):
    """科研纳排自然语言转译请求体。"""

    query: str
    disease_code: str


class ResearchStatsRequest(BaseModel):
    """科研确定性统计计算请求体。"""

    rows: list[dict]
    numeric_cols: list[str]
    group_col: str = "group_arm"


@agent_router.post("/agent/runs")
def create_agent_run(req: CreateRunRequest, db: Session = Depends(get_db)):
    """创建并提交 Agent 执行任务，包含角色白名单校验与患者端红线安全熔断。"""
    if req.role_profile not in PROFILE_ALLOWED_TOOLS:
        raise HTTPException(
            status_code=400,
            detail=f"Invalid role profile: {req.role_profile}. Allowed profiles: {list(PROFILE_ALLOWED_TOOLS.keys())}",
        )

    if req.role_profile == "PATIENT_COMPANION":
        safety = SafetyPreCheck().evaluate(req.prompt, metrics=req.metrics)
        if safety.triggered:
            q = RunQueueService()
            run = q.enqueue_run(
                db,
                role_profile=req.role_profile,
                disease_code=req.disease_code,
                prompt=req.prompt,
                priority="interactive",
                context=req.context,
            )
            q.mark_running(db, run.id)
            q.append_event(db, run.id, "safety_short_circuit", {"reasons": safety.matched_reasons})
            q.complete_run(db, run.id, final_output=safety.emergency_message)
            return {
                "id": run.id,
                "status": "COMPLETED",
                "short_circuited": True,
                "final_output": safety.emergency_message,
            }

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
    """获取指定 Run 的当前状态、最终输出与执行事件轨迹。"""
    run = RunQueueService().get_run(db, run_id)
    if run is None:
        raise HTTPException(status_code=404, detail="Run not found")
    return {
        "id": run.id,
        "status": run.status,
        "role_profile": run.role_profile,
        "final_output": run.final_output,
        "events": [
            {"id": e.id, "event_type": e.event_type, "payload": json.loads(e.payload_json)}
            for e in run.events
        ],
    }


@agent_router.get("/agent/runs/{run_id}/stream")
def stream_agent_run(
    run_id: int,
    poll_interval: float = Query(0.2, gt=0),
    max_wait_seconds: float = Query(30.0, ge=0),
    db: Session = Depends(get_db),
):
    """通过 SSE 持续向客户端推送 Run 的执行事件轨迹与完成状态。"""
    q = RunQueueService()
    run = q.get_run(db, run_id)
    if run is None:
        raise HTTPException(status_code=404, detail="Run not found")

    def event_gen():
        start_time = time.time()
        last_event_id = 0
        current_run = run

        for evt in current_run.events:
            if evt.id > last_event_id:
                last_event_id = evt.id
                yield f"event: {evt.event_type}\ndata: {evt.payload_json}\n\n"

        while (
            current_run.status not in {"COMPLETED", "FAILED", "CANCELLED"}
            and (time.time() - start_time) < max_wait_seconds
        ):
            time.sleep(poll_interval)
            db.expire_all()
            refreshed = q.get_run(db, run_id)
            if refreshed is None:
                break
            current_run = refreshed
            for evt in current_run.events:
                if evt.id > last_event_id:
                    last_event_id = evt.id
                    yield f"event: {evt.event_type}\ndata: {evt.payload_json}\n\n"

        yield f"event: status\ndata: {json.dumps({'status': current_run.status, 'final_output': current_run.final_output}, ensure_ascii=False)}\n\n"

    return StreamingResponse(event_gen(), media_type="text/event-stream")


@agent_router.post("/enrichment/process-event")
def process_enrichment_event(
    req: ProcessEventRequest,
    extractor: EnrichmentExtractor = Depends(get_enrichment_extractor),
    bridge: CoreServiceBridge = Depends(get_core_bridge),
):
    """处理单条非结构化临床事件，按 0.85 置信度门禁分流落库或标记人工审核。"""
    svc = ClinicalEnrichmentService(extractor=extractor, bridge=bridge)
    return svc.process_event(req.raw_event_id, req.patient_id, req.disease_code, req.raw_text)


@agent_router.post("/research/translate-criteria")
def translate_research_criteria(
    req: TranslateCriteriaRequest,
    translator: CriteriaTranslator = Depends(get_research_translator),
):
    """将自然语言科研设想转化为机器可执行的入排条件 JSON。"""
    return {
        "disease_code": req.disease_code,
        "criteria": translator.translate(req.query, req.disease_code),
    }


@agent_router.post("/research/stats")
def compute_research_stats(req: ResearchStatsRequest):
    """执行科研基线表 (Table 1) 及生存分析等确定性统计推断。"""
    return run_deterministic_stats(req.rows, numeric_cols=req.numeric_cols, group_col=req.group_col)
