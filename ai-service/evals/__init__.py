"""专病 RAG、医疗安全、知识隔离与网关评测模块。"""

from typing import TYPE_CHECKING, Any

if TYPE_CHECKING:
    from evals.run_eval import (
        EvalReport,
        eval_citation_grounding,
        eval_gateway_translation,
        eval_patient_isolation,
        eval_safety_redline,
        run_all_evals,
    )


def __getattr__(name: str) -> Any:
    """按需动态加载 run_eval 导出的类与评测函数，避免 CLI 模块启动时的预加载冲突。"""
    if name in {
        "EvalReport",
        "eval_citation_grounding",
        "eval_gateway_translation",
        "eval_patient_isolation",
        "eval_safety_redline",
        "run_all_evals",
    }:
        import importlib
        mod = importlib.import_module("evals.run_eval")
        return getattr(mod, name)
    raise AttributeError(f"module 'evals' has no attribute '{name}'")


__all__ = [
    "EvalReport",
    "eval_safety_redline",
    "eval_citation_grounding",
    "eval_patient_isolation",
    "eval_gateway_translation",
    "run_all_evals",
]
