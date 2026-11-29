"""基于角色严格隔离的 MCP (Model Context Protocol) 服务模块。

提供按角色白名单物理隔离的 MCP 工具清单、mcp_config.json 动态配置生成，
以及面向 stdio JSON-RPC 2.0 协议的工具调用分发器。
"""

from app.mcp_servers.profiles import PROFILE_ALLOWED_TOOLS, build_mcp_config
from app.mcp_servers.stdio_server import McpToolDispatcher

__all__ = [
    "PROFILE_ALLOWED_TOOLS",
    "build_mcp_config",
    "McpToolDispatcher",
]
