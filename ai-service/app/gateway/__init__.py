"""OpenAI 兼容网关与协议适配模块。"""

from app.gateway.adapter import (
    DEFAULT_MODEL_MAP,
    forward_to_openai_compatible,
    gateway_router,
    translate_anthropic_to_openai_request,
    translate_openai_to_anthropic_response,
)

__all__ = [
    "DEFAULT_MODEL_MAP",
    "forward_to_openai_compatible",
    "gateway_router",
    "translate_anthropic_to_openai_request",
    "translate_openai_to_anthropic_response",
]
