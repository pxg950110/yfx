"""AI 服务 FastAPI 主入口模块。"""

from contextlib import asynccontextmanager
from typing import AsyncIterator

from fastapi import FastAPI

from app.config import settings
from app.db import _default_engine, init_sqlite_schema
from app.gateway.adapter import gateway_router
from app.knowledge.router import router as knowledge_router
from app.runtime.router import agent_router


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    """服务生命周期管理，仅在应用启动时初始化 SQLite 开发数据库，避免导包副作用。"""
    if settings.database_url.startswith("sqlite"):
        init_sqlite_schema(_default_engine)
    yield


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
