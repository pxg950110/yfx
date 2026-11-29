"""临床科研纳排规则大模型转化与确定性统计执行模块。"""

import functools
import importlib.util
import json
from pathlib import Path
from typing import Any, Protocol

import anthropic
from pydantic import BaseModel

from app.config import settings


class CohortCriteria(BaseModel):
    """科研队列入排标准结构体。"""

    minAge: int = 0
    maxAge: int = 120
    metricCode: str = ""
    minMetricValue: float | None = None


class CriteriaTranslator(Protocol):
    """科研纳排自然语言翻译器协议接口。"""

    def translate(self, query: str, disease_code: str) -> dict:
        """将自然语言转译为结构化纳排规则字典。"""
        ...


class AnthropicCriteriaTranslator:
    """将自然语言科研设想翻译为 core-service 可执行的强类型纳排规则 JSON。"""

    def __init__(self, client: anthropic.Anthropic | None = None) -> None:
        self._client = client or anthropic.Anthropic()

    def translate(self, query: str, disease_code: str) -> dict:
        """调用 Anthropic API 翻译科研标准，模型拒答时回退为默认空约束。"""
        resp = self._client.beta.messages.create(
            model=settings.anthropic_model_primary,
            max_tokens=2048,
            betas=["server-side-fallback-2026-07-01"],
            fallbacks="default",
            thinking={"type": "adaptive"},
            output_config={
                "effort": "medium",
                "format": {"type": "json_schema", "schema": CohortCriteria.model_json_schema()},
            },
            messages=[{
                "role": "user",
                "content": f"专病: {disease_code}\n科研筛选描述: {query}",
            }],
        )
        if resp.stop_reason == "refusal":
            return CohortCriteria().model_dump()
        text = "".join(b.text for b in resp.content if getattr(b, "type", None) == "text" or hasattr(b, "text"))
        try:
            return json.loads(text)
        except json.JSONDecodeError:
            return CohortCriteria().model_dump()


@functools.lru_cache(maxsize=1)
def _load_clinical_stats_module() -> Any:
    """按路径动态加载并缓存科研统计分析模块。"""
    script_path = Path(__file__).resolve().parents[3] / "skills" / "clinical-researcher" / "scripts" / "run_clinical_stats.py"
    spec = importlib.util.spec_from_file_location("run_clinical_stats", script_path)
    if spec is None or spec.loader is None:
        raise RuntimeError(f"Failed to load clinical stats module from {script_path}")
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def run_deterministic_stats(rows: list[dict], numeric_cols: list[str], group_col: str = "group_arm") -> dict:
    """调用专病技能脚本中的确定性统计引擎计算 Table 1 与生存分析指标。"""
    mod = _load_clinical_stats_module()
    return mod.compute_table1_and_survival(rows, numeric_cols=numeric_cols, group_col=group_col)
