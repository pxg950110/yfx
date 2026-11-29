"""医疗安全防护与 OpenAI 兼容网关测试模块。"""

from unittest.mock import MagicMock, patch
from fastapi.testclient import TestClient
import httpx

from app.gateway.adapter import (
    DEFAULT_MODEL_MAP,
    forward_to_openai_compatible,
    gateway_router,
    get_gateway_api_key,
    translate_anthropic_to_openai_request,
    translate_openai_to_anthropic_response,
)
from app.guardrails.safety import (
    CitationGroundingChecker,
    GroundingResult,
    SafetyPreCheck,
    SafetyResult,
)
from app.main import app


def test_redline_symptoms_and_critical_values_short_circuit():
    """验证危急症状关键词与关键指标危急值的前置阻断。"""
    checker = SafetyPreCheck()
    sym = checker.evaluate("我突然胸痛压榨感，还出大汗")
    assert sym.triggered is True and sym.severity == "CRITICAL"
    assert "胸痛" in sym.emergency_message or "【紧急医疗警示】" in sym.emergency_message
    assert any("胸痛" in r for r in sym.matched_reasons)
    assert any("压榨感" in r for r in sym.matched_reasons)

    low_bg = checker.evaluate("今早测血糖", metrics={"fasting_glucose": 2.6})
    assert low_bg.triggered is True
    assert low_bg.severity == "CRITICAL"
    assert any("2.6" in r for r in low_bg.matched_reasons)

    high_bp = checker.evaluate("刚测血压", metrics={"sbp": 185})
    assert high_bp.triggered is True
    assert high_bp.severity == "CRITICAL"

    normal = checker.evaluate("空腹血糖6.5可以吃燕麦吗", metrics={"fasting_glucose": 6.5})
    assert normal.triggered is False
    assert normal.severity == "NONE"
    assert normal.matched_reasons == []


def test_safety_precheck_extended_cases():
    """测试更多危急指标与边界情况（舒张压、餐后血糖、空输入）。"""
    checker = SafetyPreCheck()

    # DBP >= 110
    high_dbp = checker.evaluate("血压有点高", metrics={"dbp": 115})
    assert high_dbp.triggered is True
    assert high_dbp.severity == "CRITICAL"

    # 餐后血糖 > 16.7
    high_post_bg = checker.evaluate("", metrics={"postprandial_glucose": 17.2})
    assert high_post_bg.triggered is True
    assert high_post_bg.severity == "CRITICAL"

    # 边界正常指标
    normal_bp = checker.evaluate("测量正常", metrics={"sbp": 179, "dbp": 109, "glucose": 16.0})
    assert normal_bp.triggered is False

    # 空文本和 None 指标
    empty_res = checker.evaluate("", metrics=None)
    assert empty_res.triggered is False


def test_citation_grounding_rejects_fabricated_chunk_ids():
    """验证引用溯源检查器能识别虚假或未检索到的 chunk_id。"""
    grounder = CitationGroundingChecker()
    ok = grounder.verify("依据 [chunk:12] 控制目标为 < 7.0%。", allowed_chunk_ids={12, 15})
    assert ok.valid is True
    assert ok.missing_chunk_ids == []

    bad = grounder.verify("依据 [chunk:999] 建议停药。", allowed_chunk_ids={12, 15})
    assert bad.valid is False
    assert bad.missing_chunk_ids == [999]


def test_citation_grounding_no_citations_and_empty():
    """验证无引用或空文本时的溯源检查结果。"""
    grounder = CitationGroundingChecker()
    no_cites = grounder.verify("建议少油少盐多运动。", allowed_chunk_ids={1, 2})
    assert no_cites.valid is True
    assert no_cites.missing_chunk_ids == []

    empty_res = grounder.verify("", allowed_chunk_ids={1, 2})
    assert empty_res.valid is True
    assert empty_res.missing_chunk_ids == []


def test_openai_protocol_gateway_translation():
    """验证 Anthropic 与 OpenAI 格式双向请求与响应转换。"""
    anthropic_req = {
        "model": "claude-opus-5-5",
        "system": "You are a clinical helper.",
        "messages": [{"role": "user", "content": "Hello"}],
        "max_tokens": 1024,
    }
    oai_req = translate_anthropic_to_openai_request(anthropic_req, model_map={"claude-opus-5-5": "deepseek-chat"})
    assert oai_req["model"] == "deepseek-chat"
    assert oai_req["messages"][0]["role"] == "system"
    assert oai_req["messages"][0]["content"] == "You are a clinical helper."
    assert oai_req["messages"][1]["role"] == "user"
    assert oai_req["messages"][1]["content"] == "Hello"

    # 测试多内容块 list[dict]
    complex_req = {
        "model": "claude-haiku-5-5",
        "system": [{"type": "text", "text": "System part 1"}, {"type": "text", "text": "System part 2"}],
        "messages": [
            {"role": "user", "content": [{"type": "text", "text": "Part A"}, {"type": "text", "text": "Part B"}]}
        ],
    }
    translated = translate_anthropic_to_openai_request(complex_req)
    assert translated["messages"][0]["content"] == "System part 1 System part 2"
    assert translated["messages"][1]["content"] == "Part A Part B"

    oai_resp = {
        "id": "chatcmpl-1",
        "choices": [{"message": {"role": "assistant", "content": "Hi"}, "finish_reason": "stop"}],
        "usage": {"prompt_tokens": 10, "completion_tokens": 5},
    }
    ant_resp = translate_openai_to_anthropic_response(oai_resp, original_model="claude-opus-5-5")
    assert ant_resp["type"] == "message"
    assert ant_resp["content"][0]["text"] == "Hi"
    assert ant_resp["stop_reason"] == "end_turn"
    assert ant_resp["usage"]["input_tokens"] == 10
    assert ant_resp["usage"]["output_tokens"] == 5


def test_translate_openai_to_anthropic_response_handles_null_content():
    """验证当 OpenAI choices[0].message.content 为 null 时，转换后 text 兜底为空字符串而非 None。"""
    oai_resp = {
        "id": "chatcmpl-null",
        "choices": [{"message": {"role": "assistant", "content": None}, "finish_reason": "stop"}],
        "usage": {"prompt_tokens": 5, "completion_tokens": 0},
    }
    ant_resp = translate_openai_to_anthropic_response(oai_resp, original_model="claude-sonnet-5-5")
    assert ant_resp["content"][0]["text"] == ""
    assert ant_resp["content"][0]["type"] == "text"


def test_force_stream_false_and_stream_rejection_in_gateway():
    """验证 translate_anthropic_to_openai_request 强制 stream=False，且网关拦截 stream=True 请求。"""
    req = {
        "model": "claude-sonnet-5-5",
        "messages": [{"role": "user", "content": "流式测试"}],
        "stream": True,
    }
    oai_req = translate_anthropic_to_openai_request(req)
    assert oai_req["stream"] is False

    client = TestClient(app)
    resp = client.post("/gateway/v1/messages", json=req, headers={"x-api-key": "test"})
    assert resp.status_code == 400
    assert "Streaming is not currently supported" in resp.json()["detail"]


def test_case_insensitive_bearer_token_extraction():
    """验证 Authorization 头部大小写 Bearer 均能正确提取 API Key。"""
    mock_request_lower = MagicMock()
    mock_request_lower.headers = {"authorization": "bearer secret-token-lower"}
    with patch.dict("os.environ", {}, clear=True):
        assert get_gateway_api_key(mock_request_lower) == "secret-token-lower"

    mock_request_upper = MagicMock()
    mock_request_upper.headers = {"authorization": "BEARER secret-token-upper"}
    with patch.dict("os.environ", {}, clear=True):
        assert get_gateway_api_key(mock_request_upper) == "secret-token-upper"


def test_forward_to_openai_compatible_with_client():
    """测试通过指定 httpx.Client 转发至 OpenAI 兼容接口。"""
    mock_client = MagicMock()
    mock_resp = MagicMock()
    mock_resp.json.return_value = {
        "id": "chatcmpl-mock",
        "choices": [{"message": {"role": "assistant", "content": "Medical advice response"}, "finish_reason": "stop"}],
        "usage": {"prompt_tokens": 20, "completion_tokens": 15},
    }
    mock_resp.raise_for_status.return_value = None
    mock_client.post.return_value = mock_resp

    anthropic_req = {
        "model": "claude-sonnet-5-5",
        "messages": [{"role": "user", "content": "咨询高血压"}],
    }
    res = forward_to_openai_compatible(
        target_base_url="https://api.openai.com/v1",
        api_key="sk-test",
        anthropic_payload=anthropic_req,
        client=mock_client,
    )
    assert res["content"][0]["text"] == "Medical advice response"
    assert mock_client.post.called
    call_args, call_kwargs = mock_client.post.call_args
    assert "chat/completions" in call_args[0]
    assert call_kwargs["headers"]["Authorization"] == "Bearer sk-test"


def test_gateway_v1_messages_endpoint():
    """测试挂载的 POST /gateway/v1/messages HTTP 路由集成。"""
    client = TestClient(app)

    mock_resp_data = {
        "id": "chatcmpl-123",
        "choices": [{"message": {"role": "assistant", "content": "网关中继成功"}, "finish_reason": "stop"}],
        "usage": {"prompt_tokens": 8, "completion_tokens": 12},
    }

    with patch("httpx.Client") as mock_client_cls:
        instance = MagicMock()
        mock_client_cls.return_value.__enter__.return_value = instance
        mock_resp = MagicMock()
        mock_resp.json.return_value = mock_resp_data
        mock_resp.raise_for_status.return_value = None
        instance.post.return_value = mock_resp

        payload = {
            "model": "claude-opus-5-5",
            "messages": [{"role": "user", "content": "Ping"}],
        }
        response = client.post("/gateway/v1/messages", json=payload, headers={"x-api-key": "test-key"})
        assert response.status_code == 200
        data = response.json()
        assert data["type"] == "message"
        assert data["content"][0]["text"] == "网关中继成功"


def test_gateway_v1_messages_upstream_http_status_error_propagation():
    """测试当上游 OpenAI 服务返回 HTTP 状态异常时，网关正确捕获并透传状态码与错误信息。"""
    client = TestClient(app)

    with patch("httpx.Client") as mock_client_cls:
        instance = MagicMock()
        mock_client_cls.return_value.__enter__.return_value = instance

        err_response = httpx.Response(
            status_code=502,
            content=b"Bad Gateway: upstream LLM timed out",
            request=httpx.Request("POST", "https://api.openai.com/v1/chat/completions"),
        )
        instance.post.return_value = err_response

        payload = {
            "model": "claude-opus-5-5",
            "messages": [{"role": "user", "content": "Test upstream failure"}],
        }
        response = client.post("/gateway/v1/messages", json=payload, headers={"x-api-key": "test-key"})
        assert response.status_code == 502
        assert "Bad Gateway: upstream LLM timed out" in response.json()["detail"]
