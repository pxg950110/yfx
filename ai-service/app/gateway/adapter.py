"""OpenAI 兼容协议网关与 Anthropic 协议双向适配模块。"""

from functools import partial
import os
from typing import Any
import anyio
from fastapi import APIRouter, Depends, HTTPException, Request
import httpx

gateway_router = APIRouter(prefix="/gateway", tags=["gateway"])

DEFAULT_MODEL_MAP: dict[str, str] = {
    "claude-opus-5-5": "qwen2.5-72b-instruct",
    "claude-sonnet-5-5": "deepseek-chat",
    "claude-haiku-5-5": "qwen2.5-7b-instruct",
}


def get_gateway_target_url() -> str:
    """获取 OpenAI 兼容上游服务 Base URL。"""
    return (
        os.environ.get("OPENAI_BASE_URL")
        or os.environ.get("GATEWAY_TARGET_URL")
        or "https://api.openai.com/v1"
    )


def get_gateway_api_key(request: Request) -> str:
    """从环境变量或请求头中提取认证密钥，支持不区分大小写的 Bearer 提取。"""
    env_key = os.environ.get("OPENAI_API_KEY") or os.environ.get("GATEWAY_API_KEY")
    if env_key:
        return env_key
    auth_header = request.headers.get("x-api-key") or request.headers.get("authorization")
    if auth_header:
        if auth_header[:7].lower() == "bearer ":
            return auth_header[7:].strip()
        return auth_header
    return "dummy-key"


def translate_anthropic_to_openai_request(
    payload: dict[str, Any], model_map: dict[str, str] | None = None
) -> dict[str, Any]:
    """将 Anthropic Messages 请求体转换为 OpenAI Chat Completions 格式。

    Args:
        payload: Anthropic 格式的请求字典
        model_map: 模型名称映射字典，缺省使用 DEFAULT_MODEL_MAP

    Returns:
        dict: OpenAI 规范的请求字典
    """
    mapping = model_map or DEFAULT_MODEL_MAP
    messages: list[dict[str, Any]] = []

    if payload.get("system"):
        sys_txt = (
            payload["system"]
            if isinstance(payload["system"], str)
            else " ".join(
                b.get("text", "")
                for b in payload["system"]
                if isinstance(b, dict) and b.get("text")
            )
        )
        if sys_txt:
            messages.append({"role": "system", "content": sys_txt})

    for m in payload.get("messages", []):
        content = m.get("content", "")
        if isinstance(content, list):
            content = " ".join(
                b.get("text", "")
                for b in content
                if isinstance(b, dict) and b.get("type") == "text"
            )
        messages.append({"role": m["role"], "content": content})

    model_name = mapping.get(payload.get("model", ""), payload.get("model", ""))
    result: dict[str, Any] = {
        "model": model_name,
        "messages": messages,
        "max_tokens": payload.get("max_tokens", 4096),
        "stream": False,
    }
    if "temperature" in payload:
        result["temperature"] = payload["temperature"]
    return result


def translate_openai_to_anthropic_response(
    oai_payload: dict[str, Any], original_model: str
) -> dict[str, Any]:
    """将 OpenAI Chat Completions 响应转换为 Anthropic Messages 响应格式。

    Args:
        oai_payload: OpenAI 格式的响应体字典
        original_model: 客户端最初请求的 Anthropic 模型名

    Returns:
        dict: Anthropic 规范的响应体字典
    """
    choices = oai_payload.get("choices") or [{}]
    choice = choices[0] if choices else {}
    msg = choice.get("message", {})
    finish_map = {
        "stop": "end_turn",
        "length": "max_tokens",
        "tool_calls": "tool_use",
    }
    usage = oai_payload.get("usage", {})
    raw_finish = choice.get("finish_reason") or "stop"

    return {
        "id": oai_payload.get("id", "msg_gateway"),
        "type": "message",
        "role": "assistant",
        "model": original_model,
        "content": [{"type": "text", "text": msg.get("content") or ""}],
        "stop_reason": finish_map.get(raw_finish, "end_turn"),
        "usage": {
            "input_tokens": usage.get("prompt_tokens", 0),
            "output_tokens": usage.get("completion_tokens", 0),
        },
    }


def forward_to_openai_compatible(
    target_base_url: str,
    api_key: str,
    anthropic_payload: dict[str, Any],
    model_map: dict[str, str] | None = None,
    client: httpx.Client | None = None,
) -> dict[str, Any]:
    """将请求转换为 OpenAI 格式并转发至指定的兼容服务终端。

    Args:
        target_base_url: 目标 API 基础地址（支持带或不带 /v1）
        api_key: 目标接口认证令牌
        anthropic_payload: 原始 Anthropic 请求载荷
        model_map: 自定义模型映射
        client: 可选传入的 HTTP 客户端实例（便于单元测试 Mock）

    Returns:
        dict: 转换后的 Anthropic 格式响应
    """
    oai_req = translate_anthropic_to_openai_request(anthropic_payload, model_map=model_map)
    base = target_base_url.rstrip("/")
    endpoint = f"{base}/chat/completions" if base.endswith("/v1") else f"{base}/v1/chat/completions"
    headers = {"Authorization": f"Bearer {api_key}"}

    if client is not None:
        resp = client.post(endpoint, headers=headers, json=oai_req)
        resp.raise_for_status()
        return translate_openai_to_anthropic_response(
            resp.json(), original_model=anthropic_payload.get("model", "")
        )

    with httpx.Client(timeout=60.0) as cli:
        resp = cli.post(endpoint, headers=headers, json=oai_req)
        resp.raise_for_status()
        return translate_openai_to_anthropic_response(
            resp.json(), original_model=anthropic_payload.get("model", "")
        )


@gateway_router.post("/v1/messages")
async def gateway_messages(
    request: Request,
    target_base_url: str = Depends(get_gateway_target_url),
    api_key: str = Depends(get_gateway_api_key),
) -> dict[str, Any]:
    """处理 Claude Code CLI 或 Anthropic 客户端的 /v1/messages 请求并中继转发。"""
    payload = await request.json()
    if payload.get("stream") is True:
        raise HTTPException(
            status_code=400,
            detail="Streaming is not currently supported by gateway",
        )
    try:
        func = partial(
            forward_to_openai_compatible,
            target_base_url=target_base_url,
            api_key=api_key,
            anthropic_payload=payload,
        )
        return await anyio.to_thread.run_sync(func)
    except httpx.HTTPStatusError as exc:
        raise HTTPException(
            status_code=exc.response.status_code,
            detail=exc.response.text,
        ) from exc
