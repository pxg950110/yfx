import threading
import time
from unittest.mock import MagicMock
from fastapi.testclient import TestClient
import httpx
import pytest
from sqlalchemy import create_engine
from sqlalchemy.pool import StaticPool

from app.db import create_session_factory, get_db, init_sqlite_schema
from app.enrichment.service import (
    AnthropicEnrichmentExtractor,
    CoreServiceBridge,
    EnrichmentProposal,
)
from app.main import app
from app.research.service import AnthropicCriteriaTranslator, CohortCriteria
from app.runtime.queue import RunQueueService
from app.runtime.router import (
    get_core_bridge,
    get_enrichment_extractor,
    get_research_translator,
)


class FakeEnrichmentExtractor:
    def extract(self, raw_text: str, disease_code: str) -> EnrichmentProposal:
        if "不确定" in raw_text:
            return EnrichmentProposal(
                metric_code="sbp",
                value=155.0,
                unit="mmHg",
                confidence=0.65,
                tags=["清晨高血压疑似"],
                excerpt=raw_text,
            )
        return EnrichmentProposal(
            metric_code="fasting_glucose",
            value=7.8,
            unit="mmol/L",
            confidence=0.95,
            tags=["空腹"],
            excerpt=raw_text,
        )


class FakeCriteriaTranslator:
    def translate(self, query: str, disease_code: str) -> dict:
        return {"minAge": 40, "maxAge": 75, "metricCode": "hba1c", "minMetricValue": 8.0}


def test_agent_redline_short_circuit_enrichment_gate_and_research_stats():
    """验证 Agent 红线熔断、普通执行流式入队、富集置信度门禁分流与科研纳排翻译及统计。"""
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

        # 1. 患者端红线文本输入在 Worker/LLM 前触发安全熔断短路
        red_resp = client.post("/api/ai/v1/agent/runs", json={
            "role_profile": "PATIENT_COMPANION",
            "disease_code": "T2DM",
            "prompt": "胸痛压榨感，血糖2.5",
            "metrics": {"fasting_glucose": 2.5},
        })
        assert red_resp.status_code == 200
        data = red_resp.json()
        assert data["short_circuited"] is True
        assert data["status"] == "COMPLETED"
        assert "120" in data["final_output"]

        # 2. 医生端正常任务正常排队入队，并支持 SSE 流式消费
        run_resp = client.post("/api/ai/v1/agent/runs", json={
            "role_profile": "DOCTOR_COPILOT",
            "disease_code": "T2DM",
            "prompt": "查看患者趋势",
        })
        assert run_resp.status_code == 200
        normal_data = run_resp.json()
        assert normal_data["short_circuited"] is False
        assert normal_data["status"] == "ENQUEUED"
        run_id = normal_data["id"]

        sse_resp = client.get(f"/api/ai/v1/agent/runs/{run_id}/stream", params={"max_wait_seconds": 0})
        assert sse_resp.status_code == 200
        assert "text/event-stream" in sse_resp.headers["content-type"]
        assert "status" in sse_resp.text

        # 3. 富集置信度门禁分流：>=0.85 自动落库 vs <0.85 转人工复核
        committed = []
        flagged = []

        class StubCoreBridge:
            def commit_enrichment(self, payload):
                committed.append(payload)
                return {"id": 1}

            def flag_for_review(self, payload):
                flagged.append(payload)
                return {"id": 2, "reviewStatus": "PENDING"}

        app.dependency_overrides[get_core_bridge] = lambda: StubCoreBridge()

        r_high = client.post("/api/ai/v1/enrichment/process-event", json={
            "raw_event_id": 10,
            "patient_id": 1,
            "disease_code": "T2DM",
            "raw_text": "今早空腹血糖7.8mmol/L",
        })
        assert r_high.status_code == 200
        assert r_high.json()["route"] == "AUTO_COMMITTED"
        assert len(committed) == 1
        assert committed[0]["externalCode"] == "fasting_glucose"

        r_low = client.post("/api/ai/v1/enrichment/process-event", json={
            "raw_event_id": 11,
            "patient_id": 1,
            "disease_code": "HTN",
            "raw_text": "不确定是不是昨夜测的血压155",
        })
        assert r_low.status_code == 200
        assert r_low.json()["route"] == "FLAGGED_FOR_REVIEW"
        assert len(flagged) == 1
        assert "proposedPayloadJson" in flagged[0]

        # 4. 科研纳排规则翻译与确定性统计
        tr_resp = client.post("/api/ai/v1/research/translate-criteria", json={
            "query": "40-75岁糖化大于8",
            "disease_code": "T2DM",
        })
        assert tr_resp.status_code == 200
        assert tr_resp.json()["disease_code"] == "T2DM"
        assert tr_resp.json()["criteria"]["minMetricValue"] == 8.0

        st_resp = client.post("/api/ai/v1/research/stats", json={
            "rows": [
                {"group_arm": "A", "hba1c": 7.0},
                {"group_arm": "A", "hba1c": 7.2},
                {"group_arm": "B", "hba1c": 9.1},
                {"group_arm": "B", "hba1c": 9.3},
            ],
            "numeric_cols": ["hba1c"],
        })
        assert st_resp.status_code == 200
        assert st_resp.json()["comparisons"]["hba1c"]["p_value"] < 0.05
    finally:
        app.dependency_overrides.clear()


def test_invalid_role_profile_returns_400():
    """验证非法 role_profile 传参返回 HTTP 400。"""
    engine = create_engine("sqlite:///:memory:", connect_args={"check_same_thread": False}, poolclass=StaticPool)
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    def override_db():
        with Session() as db:
            yield db

    app.dependency_overrides[get_db] = override_db
    try:
        client = TestClient(app)
        resp = client.post("/api/ai/v1/agent/runs", json={
            "role_profile": "INVALID_ROLE",
            "disease_code": "T2DM",
            "prompt": "测试非法角色",
        })
        assert resp.status_code == 400
        assert "Invalid role profile" in resp.json()["detail"]
    finally:
        app.dependency_overrides.clear()


def test_invalid_priority_returns_422():
    """验证非法 priority 传参由 Pydantic 校验返回 HTTP 422。"""
    engine = create_engine("sqlite:///:memory:", connect_args={"check_same_thread": False}, poolclass=StaticPool)
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    def override_db():
        with Session() as db:
            yield db

    app.dependency_overrides[get_db] = override_db
    try:
        client = TestClient(app)
        resp = client.post("/api/ai/v1/agent/runs", json={
            "role_profile": "DOCTOR_COPILOT",
            "disease_code": "T2DM",
            "prompt": "测试非法优先级",
            "priority": "super_urgent",
        })
        assert resp.status_code == 422
    finally:
        app.dependency_overrides.clear()


def test_agent_run_sse_live_streaming_incremental_events():
    """验证在 SSE 连接保持开启期间，异步注入的执行事件能够增量消费并在完成时返回最终状态。"""
    engine = create_engine("sqlite:///:memory:", connect_args={"check_same_thread": False}, poolclass=StaticPool)
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    def override_db():
        with Session() as db:
            yield db

    app.dependency_overrides[get_db] = override_db
    try:
        client = TestClient(app)
        run_resp = client.post("/api/ai/v1/agent/runs", json={
            "role_profile": "DOCTOR_COPILOT",
            "disease_code": "T2DM",
            "prompt": "流式测试任务",
        })
        assert run_resp.status_code == 200
        run_id = run_resp.json()["id"]

        def background_worker():
            time.sleep(0.05)
            with Session() as bg_db:
                q = RunQueueService()
                q.mark_running(bg_db, run_id)
                q.append_event(bg_db, run_id, "tool_call", {"tool": "get_patient_summary"})
                time.sleep(0.05)
                q.append_event(bg_db, run_id, "text", {"chunk": "已获取病历"})
                time.sleep(0.05)
                q.complete_run(bg_db, run_id, final_output="分析完成")

        worker_thread = threading.Thread(target=background_worker)
        worker_thread.start()

        sse_resp = client.get(
            f"/api/ai/v1/agent/runs/{run_id}/stream",
            params={"poll_interval": 0.02, "max_wait_seconds": 3.0},
        )
        worker_thread.join()

        assert sse_resp.status_code == 200
        text = sse_resp.text
        assert "event: tool_call" in text
        assert "get_patient_summary" in text
        assert "event: text" in text
        assert "已获取病历" in text
        assert "event: status" in text
        assert "COMPLETED" in text
        assert "分析完成" in text
    finally:
        app.dependency_overrides.clear()


def test_agent_run_get_and_stream_not_found_404():
    """验证查询或流式监听不存在的 Run ID 返回 404，存在时返回详情。"""
    engine = create_engine("sqlite:///:memory:", connect_args={"check_same_thread": False}, poolclass=StaticPool)
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    def override_db():
        with Session() as db:
            yield db

    app.dependency_overrides[get_db] = override_db
    try:
        client = TestClient(app)
        resp_404 = client.get("/api/ai/v1/agent/runs/99999")
        assert resp_404.status_code == 404

        stream_404 = client.get("/api/ai/v1/agent/runs/99999/stream")
        assert stream_404.status_code == 404

        # 创建正常 Run 并获取详情
        run_resp = client.post("/api/ai/v1/agent/runs", json={
            "role_profile": "RESEARCHER",
            "disease_code": "T2DM",
            "prompt": "科研队列统计分析",
        })
        assert run_resp.status_code == 200
        run_id = run_resp.json()["id"]

        get_resp = client.get(f"/api/ai/v1/agent/runs/{run_id}")
        assert get_resp.status_code == 200
        info = get_resp.json()
        assert info["id"] == run_id
        assert info["role_profile"] == "RESEARCHER"
        assert info["status"] == "ENQUEUED"
        assert isinstance(info["events"], list)
    finally:
        app.dependency_overrides.clear()


def test_anthropic_enrichment_extractor_refusal_and_normal():
    """验证 AnthropicEnrichmentExtractor 在遇到模型拒答时不崩溃并返回置信度为0的未知结果，正常时解析模型结构体。"""
    mock_client = MagicMock()
    mock_resp_refusal = MagicMock()
    mock_resp_refusal.stop_reason = "refusal"
    mock_client.beta.messages.create.return_value = mock_resp_refusal

    extractor = AnthropicEnrichmentExtractor(client=mock_client)
    res_refusal = extractor.extract("患者描述敏感危险药物配方", "T2DM")
    assert res_refusal.metric_code == "unknown"
    assert res_refusal.confidence == 0.0
    assert res_refusal.value == 0.0

    # 验证正常响应与官方 SDK 调用参数契约
    mock_block = MagicMock()
    mock_block.type = "text"
    mock_block.text = (
        '{"metric_code":"fasting_glucose","value":7.5,"unit":"mmol/L",'
        '"confidence":0.92,"tags":["空腹"],"excerpt":"今晨空腹血糖7.5"}'
    )
    mock_resp_normal = MagicMock()
    mock_resp_normal.stop_reason = "end_turn"
    mock_resp_normal.content = [mock_block]
    mock_client.beta.messages.create.return_value = mock_resp_normal

    res_normal = extractor.extract("今晨空腹血糖7.5", "T2DM")
    assert res_normal.metric_code == "fasting_glucose"
    assert res_normal.value == 7.5
    assert res_normal.confidence == 0.92
    assert "空腹" in res_normal.tags

    # 校验 SDK 调用参数规范
    kwargs = mock_client.beta.messages.create.call_args.kwargs
    assert kwargs["betas"] == ["server-side-fallback-2026-07-01"]
    assert kwargs["fallbacks"] == "default"
    assert kwargs["thinking"] == {"type": "adaptive"}
    assert kwargs["output_config"]["effort"] == "medium"
    assert "schema" in kwargs["output_config"]["format"]
    assert "budget_tokens" not in kwargs


def test_anthropic_criteria_translator_refusal_and_normal():
    """验证 AnthropicCriteriaTranslator 拒答回退与正常纳排 JSON 结构体生成。"""
    mock_client = MagicMock()
    mock_resp_refusal = MagicMock()
    mock_resp_refusal.stop_reason = "refusal"
    mock_client.beta.messages.create.return_value = mock_resp_refusal

    translator = AnthropicCriteriaTranslator(client=mock_client)
    res_refusal = translator.translate("非法违规筛选", "T2DM")
    assert res_refusal == CohortCriteria().model_dump()

    # 正常响应
    mock_block = MagicMock()
    mock_block.type = "text"
    mock_block.text = '{"minAge":18,"maxAge":65,"metricCode":"sbp","minMetricValue":140.0}'
    mock_resp_normal = MagicMock()
    mock_resp_normal.stop_reason = "end_turn"
    mock_resp_normal.content = [mock_block]
    mock_client.beta.messages.create.return_value = mock_resp_normal

    res_normal = translator.translate("18-65岁收缩压>=140", "HTN")
    assert res_normal["minAge"] == 18
    assert res_normal["maxAge"] == 65
    assert res_normal["metricCode"] == "sbp"
    assert res_normal["minMetricValue"] == 140.0

    # 验证模型返回非合法 JSON 时优雅降级返回默认结构字典
    mock_block_malformed = MagicMock()
    mock_block_malformed.type = "text"
    mock_block_malformed.text = "This is not valid json at all!"
    mock_resp_malformed = MagicMock()
    mock_resp_malformed.stop_reason = "end_turn"
    mock_resp_malformed.content = [mock_block_malformed]
    mock_client.beta.messages.create.return_value = mock_resp_malformed

    res_malformed = translator.translate("破损输出解析", "T2DM")
    assert res_malformed == CohortCriteria().model_dump()

    # 校验 SDK 参数
    kwargs = mock_client.beta.messages.create.call_args.kwargs
    assert kwargs["betas"] == ["server-side-fallback-2026-07-01"]
    assert kwargs["fallbacks"] == "default"
    assert kwargs["thinking"] == {"type": "adaptive"}
    assert kwargs["output_config"]["effort"] == "medium"
    assert "schema" in kwargs["output_config"]["format"]
    assert "budget_tokens" not in kwargs


def test_core_service_bridge_commit_and_flag_context_manager():
    """验证 CoreServiceBridge 使用 httpx context manager 进行带鉴权头的正确调用。"""
    bridge = CoreServiceBridge(core_url="http://mock-core:8080", token="test-token")

    def mock_handler(request: httpx.Request) -> httpx.Response:
        assert request.headers["X-Internal-Service-Token"] == "test-token"
        assert request.headers["X-Actor-Role"] == "SYSTEM"
        assert request.headers["X-Actor-Id"] == "AI-ENRICHER"
        if request.url.path == "/internal/v1/enrichment/commit":
            return httpx.Response(200, json={"status": "COMMITTED", "id": 100})
        elif request.url.path == "/internal/v1/enrichment/flag":
            return httpx.Response(200, json={"status": "FLAGGED", "id": 101})
        return httpx.Response(404)

    transport = httpx.MockTransport(mock_handler)
    orig_client = httpx.Client
    with pytest.MonkeyPatch.context() as mp:
        mp.setattr(httpx, "Client", lambda **kwargs: orig_client(transport=transport, **kwargs))
        commit_res = bridge.commit_enrichment({"rawEventId": 1})
        assert commit_res["status"] == "COMMITTED"
        flag_res = bridge.flag_for_review({"rawEventId": 2})
        assert flag_res["status"] == "FLAGGED"
