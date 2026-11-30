"""AI 服务 FastAPI 主入口模块。"""

import asyncio
from contextlib import asynccontextmanager
import logging
from typing import AsyncIterator

from fastapi import FastAPI

from app.config import settings
from app.db import _default_engine, init_sqlite_schema
from app.gateway.adapter import gateway_router
from app.knowledge.router import router as knowledge_router
from app.runtime.router import agent_router

logger = logging.getLogger(__name__)


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    """服务生命周期管理，初始化数据库表并挂载受控的后台任务轮询循环。"""
    if settings.database_url.startswith("sqlite"):
        init_sqlite_schema(_default_engine)

    worker_task = None
    if settings.enable_background_worker:
        async def _background_worker_loop() -> None:
            from app.db import SessionLocal
            from app.runtime.worker import RuntimeWorker

            def _poll_once():
                with SessionLocal() as db:
                    worker = RuntimeWorker()
                    return worker.process_next_run(db, worker_id="bg-worker-1")

            while True:
                try:
                    run = await asyncio.to_thread(_poll_once)
                    if run is None:
                        await asyncio.sleep(settings.worker_poll_interval_sec)
                except asyncio.CancelledError:
                    break
                except Exception as exc:
                    logger.warning("Background worker loop encountered error: %s", exc)
                    await asyncio.sleep(settings.worker_poll_interval_sec)

        worker_task = asyncio.create_task(_background_worker_loop())

    try:
        yield
    finally:
        if worker_task is not None:
            worker_task.cancel()
            try:
                await worker_task
            except asyncio.CancelledError:
                pass


app = FastAPI(
    title="YFX AI & Knowledge Service",
    version="0.1.0",
    lifespan=lifespan,
)

app.include_router(knowledge_router)
app.include_router(gateway_router)
app.include_router(agent_router)


@app.get("/api/ai/v1/health")
def health() -> dict[str, str]:
    """健康检查探针接口。"""
    return {"status": "UP", "service": "ai-service"}
