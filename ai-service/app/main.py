"""AI 服务 FastAPI 主入口模块。"""

from fastapi import FastAPI
from app.db import _default_engine, init_sqlite_schema
from app.config import settings

app = FastAPI(title="YFX AI & Knowledge Service", version="0.1.0")

if settings.database_url.startswith("sqlite"):
    init_sqlite_schema(_default_engine)


@app.get("/api/ai/v1/health")
def health() -> dict[str, str]:
    """健康检查探针接口。"""
    return {"status": "UP", "service": "ai-service"}
