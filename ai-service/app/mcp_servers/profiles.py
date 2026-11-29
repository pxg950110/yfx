"""MCP 服务角色权限策略与配置构造模块。"""

from pathlib import Path
import sys

PROFILE_ALLOWED_TOOLS: dict[str, tuple[str, ...]] = {
    "ENRICHER": (
        "get_raw_clinical_event",
        "get_disease_metric_definitions",
        "submit_enriched_clinical_data",
        "flag_for_human_review",
    ),
    "DOCTOR_COPILOT": (
        "get_patient_summary",
        "get_metric_trends",
        "get_active_alerts",
        "search_clinical_knowledge",
        "create_intervention_draft",
    ),
    "PATIENT_COMPANION": (
        "get_my_recent_metrics",
        "propose_metric_record",
        "search_patient_education",
        "escalate_to_doctor",
    ),
    "CURATOR": (
        "fetch_pending_knowledge_item",
        "search_clinical_knowledge",
        "submit_curation_result",
        "report_knowledge_conflict",
    ),
    "RESEARCHER": (
        "translate_and_preview_cohort",
        "get_deidentified_crf_matrix",
        "submit_crf_extraction_draft",
        "search_clinical_knowledge",
    ),
}


def build_mcp_config(profile: str, actor_id: str, workspace_dir: Path) -> dict:
    """按调用角色动态生成 Claude Code / Agent 兼容的 mcp_config.json 结构。

    Args:
        profile: 运行身份代号 (ENRICHER, DOCTOR_COPILOT, PATIENT_COMPANION, CURATOR, RESEARCHER)。
        actor_id: 业务主体 ID。
        workspace_dir: Agent 工作空间路径。

    Returns:
        包含 yfx-tools stdio 服务配置的 MCP 配置字典。

    Raises:
        ValueError: 当 profile 不在定义列表内时抛出。
    """
    if profile not in PROFILE_ALLOWED_TOOLS:
        raise ValueError(f"Unknown MCP profile: {profile}")
    ai_service_root = str(Path(__file__).resolve().parents[2])
    return {
        "mcpServers": {
            "yfx-tools": {
                "command": sys.executable,
                "args": ["-m", "app.mcp_servers.stdio_server"],
                "env": {
                    "PYTHONPATH": ai_service_root,
                    "YFX_MCP_PROFILE": profile,
                    "YFX_MCP_ACTOR_ID": actor_id,
                    "YFX_WORKSPACE_DIR": str(workspace_dir),
                },
            }
        }
    }
