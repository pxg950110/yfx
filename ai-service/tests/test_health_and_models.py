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
