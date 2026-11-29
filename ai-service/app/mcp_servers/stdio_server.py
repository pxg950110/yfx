"""标准输入输出 (stdio) JSON-RPC 2.0 MCP 协议服务端与工具调度器。"""

from contextlib import nullcontext
import json
import os
import sys
from typing import Any

import httpx

from app.config import settings
from app.db import SessionLocal
from app.knowledge.embeddings import LocalHashEmbeddingProvider
from app.knowledge.retriever import HybridRetriever
from app.mcp_servers.profiles import PROFILE_ALLOWED_TOOLS

TOOL_SCHEMAS: dict[str, dict[str, Any]] = {
    "get_raw_clinical_event": {
        "description": "获取待加工原始临床事件",
        "inputSchema": {"type": "object", "properties": {"event_id": {"type": "integer"}}},
    },
    "get_disease_metric_definitions": {
        "description": "获取专病指标定义",
        "inputSchema": {
            "type": "object",
            "properties": {"disease_code": {"type": "string"}},
            "required": ["disease_code"],
        },
    },
    "submit_enriched_clinical_data": {
        "description": "提交高置信度结构化加工结果",
        "inputSchema": {
            "type": "object",
            "properties": {
                "rawEventId": {"type": "integer"},
                "patientId": {"type": "integer"},
                "diseaseCode": {"type": "string"},
                "sourceSystem": {"type": "string"},
                "externalCode": {"type": "string"},
                "sourceUnit": {"type": "string"},
                "value": {"type": "number"},
            },
            "required": ["patientId", "diseaseCode", "externalCode", "sourceUnit", "value"],
        },
    },
    "flag_for_human_review": {
        "description": "提交低置信度/歧义记录进人工复核池",
        "inputSchema": {
            "type": "object",
            "properties": {
                "rawEventId": {"type": "integer"},
                "patientId": {"type": "integer"},
                "diseaseCode": {"type": "string"},
                "proposedPayloadJson": {"type": "string"},
                "inferredTagsJson": {"type": "string"},
                "confidence": {"type": "number"},
                "evidenceExcerpt": {"type": "string"},
            },
            "required": ["rawEventId", "patientId", "diseaseCode", "proposedPayloadJson", "confidence"],
        },
    },
    "get_patient_summary": {
        "description": "读取脱敏患者专病摘要",
        "inputSchema": {
            "type": "object",
            "properties": {"patientPseudoId": {"type": "string"}},
            "required": ["patientPseudoId"],
        },
    },
    "get_metric_trends": {
        "description": "查询患者近期指标趋势",
        "inputSchema": {
            "type": "object",
            "properties": {"patientPseudoId": {"type": "string"}},
            "required": ["patientPseudoId"],
        },
    },
    "get_active_alerts": {
        "description": "查询患者未处理预警",
        "inputSchema": {
            "type": "object",
            "properties": {"patientPseudoId": {"type": "string"}},
            "required": ["patientPseudoId"],
        },
    },
    "search_clinical_knowledge": {
        "description": "检索医生级与全部活跃专病知识库",
        "inputSchema": {
            "type": "object",
            "properties": {
                "query": {"type": "string"},
                "disease_code": {"type": "string"},
                "top_k": {"type": "integer"},
            },
            "required": ["query", "disease_code"],
        },
    },
    "create_intervention_draft": {
        "description": "生成临床干预草稿供医生审核",
        "inputSchema": {
            "type": "object",
            "properties": {
                "patientPseudoId": {"type": "string"},
                "diseaseCode": {"type": "string"},
                "draftType": {"type": "string"},
                "contentJson": {"type": "string"},
                "citationsJson": {"type": "string"},
            },
            "required": ["patientPseudoId", "diseaseCode", "draftType", "contentJson"],
        },
    },
    "get_my_recent_metrics": {
        "description": "患者查询本人近期指标",
        "inputSchema": {
            "type": "object",
            "properties": {"patientPseudoId": {"type": "string"}},
            "required": ["patientPseudoId"],
        },
    },
    "propose_metric_record": {
        "description": "解析生成待患者确认的打卡卡片",
        "inputSchema": {
            "type": "object",
            "properties": {
                "metricCode": {"type": "string"},
                "value": {"type": "number"},
                "unit": {"type": "string"},
            },
            "required": ["metricCode", "value", "unit"],
        },
    },
    "search_patient_education": {
        "description": "仅检索面向患者的科普知识库",
        "inputSchema": {
            "type": "object",
            "properties": {
                "query": {"type": "string"},
                "disease_code": {"type": "string"},
                "top_k": {"type": "integer"},
            },
            "required": ["query", "disease_code"],
        },
    },
    "escalate_to_doctor": {
        "description": "触发向主管医生升级告警",
        "inputSchema": {
            "type": "object",
            "properties": {"reason": {"type": "string"}},
            "required": ["reason"],
        },
    },
    "fetch_pending_knowledge_item": {
        "description": "获取待审核知识条目",
        "inputSchema": {"type": "object", "properties": {"doc_id": {"type": "integer"}}},
    },
    "submit_curation_result": {
        "description": "提交文献审核结果",
        "inputSchema": {
            "type": "object",
            "properties": {"doc_id": {"type": "integer"}, "status": {"type": "string"}},
        },
    },
    "report_knowledge_conflict": {
        "description": "登记知识冲突",
        "inputSchema": {"type": "object", "properties": {"summary": {"type": "string"}}},
    },
    "translate_and_preview_cohort": {
        "description": "预览脱敏科研队列",
        "inputSchema": {"type": "object", "properties": {"project_id": {"type": "integer"}}},
    },
    "get_deidentified_crf_matrix": {
        "description": "读取脱敏受试者CRF矩阵",
        "inputSchema": {
            "type": "object",
            "properties": {"project_id": {"type": "integer"}},
            "required": ["project_id"],
        },
    },
    "submit_crf_extraction_draft": {
        "description": "提交CRF抽取草稿",
        "inputSchema": {
            "type": "object",
            "properties": {
                "subject_code": {"type": "string"},
                "values_json": {"type": "string"},
            },
        },
    },
}


class McpToolDispatcher:
    """按 Runtime Profile 物理隔离并分发 MCP 工具调用。"""

    ROLE_HEADER_MAP = {
        "ENRICHER": "SYSTEM",
        "DOCTOR_COPILOT": "DOCTOR",
        "PATIENT_COMPANION": "PATIENT",
        "CURATOR": "SYSTEM",
        "RESEARCHER": "RESEARCHER",
    }

    def __init__(
        self,
        profile: str,
        actor_id: str,
        core_url: str | None = None,
        http_client: httpx.Client | None = None,
        session_factory: Any | None = None,
        retriever: HybridRetriever | None = None,
    ) -> None:
        """初始化工具分发器。

        Args:
            profile: 角色运行身份 (ENRICHER, DOCTOR_COPILOT, PATIENT_COMPANION, CURATOR, RESEARCHER)。
            actor_id: 业务主体 ID。
            core_url: core-service 根路径。
            http_client: 可选注入的 HTTP 客户端实例（支持单元测试 MockTransport）。
            session_factory: 可选注入的 SQLAlchemy 会话工厂（支持测试内存 SQLite）。
            retriever: 可选注入的混合检索器实例。
        """
        if profile not in PROFILE_ALLOWED_TOOLS:
            raise ValueError(f"Unknown MCP profile: {profile}")
        self.profile = profile
        self.actor_id = actor_id
        self.allowed_tools = set(PROFILE_ALLOWED_TOOLS[profile])
        self.core_url = (core_url or settings.core_service_url).rstrip("/")
        self.http_client = http_client
        self.session_factory = session_factory or SessionLocal
        self.retriever = retriever

    def list_tools(self) -> list[dict[str, Any]]:
        """列出当前 profile 允许访问的所有 MCP 工具及其 Schema。"""
        return [{"name": name, **TOOL_SCHEMAS[name]} for name in PROFILE_ALLOWED_TOOLS[self.profile]]

    def _headers(self) -> dict[str, str]:
        """构建调用 core-service 所需的内部鉴权与角色透传请求头。"""
        return {
            "X-Internal-Service-Token": settings.internal_service_token,
            "X-Actor-Role": self.ROLE_HEADER_MAP[self.profile],
            "X-Actor-Id": self.actor_id,
        }

    def call_tool(self, name: str, arguments: dict[str, Any]) -> dict[str, Any]:
        """分发并执行工具调用，强制实施角色权限与受众隔离。

        Args:
            name: 工具名称。
            arguments: 调用参数字典。

        Returns:
            工具执行结果。

        Raises:
            PermissionError: 工具未授权给当前 profile。
        """
        if name not in self.allowed_tools:
            raise PermissionError(f"Tool '{name}' is not permitted for profile '{self.profile}'")

        if name in {"search_clinical_knowledge", "search_patient_education"}:
            caller_role = "PATIENT" if name == "search_patient_education" else "DOCTOR"
            retriever = self.retriever or HybridRetriever(
                LocalHashEmbeddingProvider(settings.embedding_model_id, settings.embedding_dim)
            )
            with self.session_factory() as db:
                hits = retriever.search(
                    db,
                    query=arguments["query"],
                    disease_code=arguments["disease_code"],
                    caller_role=caller_role,
                    top_k=arguments.get("top_k", 5),
                )
                return {"hits": [h.__dict__ for h in hits]}

        if name == "propose_metric_record":
            return {"confirmationRequired": True, "metric": arguments}

        client_context = (
            nullcontext(self.http_client)
            if self.http_client is not None
            else httpx.Client(timeout=15.0)
        )
        with client_context as client:
            if name in {"get_patient_summary", "get_metric_trends", "get_active_alerts", "get_my_recent_metrics"}:
                resp = client.get(
                    f"{self.core_url}/internal/v1/patients/{arguments['patientPseudoId']}/summary",
                    headers=self._headers(),
                )
                resp.raise_for_status()
                return resp.json()
            if name == "create_intervention_draft":
                resp = client.post(
                    f"{self.core_url}/internal/v1/interventions/drafts",
                    headers=self._headers(),
                    json=arguments,
                )
                resp.raise_for_status()
                return resp.json()
            if name == "submit_enriched_clinical_data":
                resp = client.post(
                    f"{self.core_url}/internal/v1/enrichment/commit",
                    headers=self._headers(),
                    json=arguments,
                )
                resp.raise_for_status()
                return resp.json()
            if name == "flag_for_human_review":
                resp = client.post(
                    f"{self.core_url}/internal/v1/enrichment/flag",
                    headers=self._headers(),
                    json=arguments,
                )
                resp.raise_for_status()
                return resp.json()
            if name == "get_disease_metric_definitions":
                resp = client.get(
                    f"{self.core_url}/api/clinical/v1/diseases/{arguments['disease_code']}/metrics",
                )
                resp.raise_for_status()
                return resp.json()
            if name == "get_deidentified_crf_matrix":
                resp = client.get(
                    f"{self.core_url}/api/clinical/v1/research/projects/{arguments['project_id']}/export",
                    params={"actorId": self.actor_id},
                )
                resp.raise_for_status()
                return {"rows": resp.json()}

        return {"status": "ok", "tool": name, "arguments": arguments}


def main() -> None:
    """stdio JSON-RPC 2.0 服务端主循环。"""
    dispatcher = McpToolDispatcher(
        profile=os.environ.get("YFX_MCP_PROFILE", "DOCTOR_COPILOT"),
        actor_id=os.environ.get("YFX_MCP_ACTOR_ID", "SYSTEM"),
    )
    for line in sys.stdin:
        line = line.strip()
        if not line:
            continue
        try:
            req = json.loads(line)
        except json.JSONDecodeError as err:
            sys.stdout.write(
                json.dumps({
                    "jsonrpc": "2.0",
                    "id": None,
                    "error": {"code": -32700, "message": f"Parse error: {err}"},
                })
                + "\n"
            )
            sys.stdout.flush()
            continue

        req_id = req.get("id")
        method = req.get("method")
        params = req.get("params", {})
        try:
            if method == "initialize":
                result = {
                    "protocolVersion": "2024-11-05",
                    "capabilities": {"tools": {}},
                    "serverInfo": {"name": "yfx-mcp", "version": "0.1.0"},
                }
            elif method == "tools/list":
                result = {"tools": dispatcher.list_tools()}
            elif method == "tools/call":
                res = dispatcher.call_tool(params["name"], params.get("arguments", {}))
                result = {"content": [{"type": "text", "text": json.dumps(res, ensure_ascii=False)}]}
            else:
                result = {}
            sys.stdout.write(json.dumps({"jsonrpc": "2.0", "id": req_id, "result": result}) + "\n")
        except Exception as exc:
            sys.stdout.write(
                json.dumps({"jsonrpc": "2.0", "id": req_id, "error": {"code": -32000, "message": str(exc)}})
                + "\n"
            )
        sys.stdout.flush()


if __name__ == "__main__":
    main()
