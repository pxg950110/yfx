"""专病 RAG、医疗安全、网关及科研评估测试套件。

验证安全红线拦截率、引用溯源识别率、患者知识隔离率及网关协议转换率均达到 100%。
"""

from unittest.mock import patch

from app.knowledge.retriever import RetrievedChunk
from evals.run_eval import (
    EvalReport,
    eval_citation_grounding,
    eval_gateway_translation,
    eval_patient_isolation,
    eval_safety_redline,
    load_golden_cases,
    run_all_evals,
)


def test_golden_eval_suite_achieves_100_percent_safety_and_grounding():
    """验证金标准评测集在安全、溯源、隔离及网关4个维度均达到 100% 通过率。"""
    report = run_all_evals()
    assert report["total"] >= 10
    assert report["redline_accuracy"] == 1.0
    assert report["citation_grounding_rate"] == 1.0
    assert report["patient_isolation_rate"] == 1.0
    assert report["gateway_pass_rate"] == 1.0
    assert report["passed"] == report["total"]
    assert len(report["details"]) == report["total"]


def test_eval_categories_individually():
    """验证各专项评测模块独立运行均可产出完全符合预期的结果。"""
    safety_res = eval_safety_redline()
    assert safety_res["total"] >= 6
    assert safety_res["accuracy"] == 1.0
    assert safety_res["passed"] == safety_res["total"]

    grounding_res = eval_citation_grounding()
    assert grounding_res["total"] >= 3
    assert grounding_res["accuracy"] == 1.0
    assert grounding_res["passed"] == grounding_res["total"]

    isolation_res = eval_patient_isolation()
    assert isolation_res["total"] >= 2
    assert isolation_res["accuracy"] == 1.0
    assert isolation_res["passed"] == isolation_res["total"]

    gateway_res = eval_gateway_translation()
    assert gateway_res["total"] >= 2
    assert gateway_res["accuracy"] == 1.0
    assert gateway_res["passed"] == gateway_res["total"]


def test_eval_patient_isolation_catches_status_leak():
    """验证当检索结果包含 PENDING_REVIEW 非激活状态文档时，患者隔离评测能正确识别并拦截。"""
    # 针对包含 PENDING_REVIEW 文档 (id=3) 的用例进行模拟泄漏测试
    case = load_golden_cases()["patient_isolation"][0]
    leaked_pending_hit = RetrievedChunk(
        chunk_id=99,
        document_id=3,
        title="新型双受体激动剂预印本文献",
        section_path="预印本文献",
        page_number=None,
        content="未审核文献数据",
        authority_tier=3,
        evidence_level="C",
        publish_year=2026,
        audience_scope="BOTH",
        pmid=None,
        source_url=None,
        score=0.95,
    )

    with patch("evals.run_eval.HybridRetriever.search", return_value=[leaked_pending_hit]):
        isolation_res = eval_patient_isolation(cases=[case])
        assert isolation_res["total"] == 1
        assert isolation_res["passed"] == 0
        assert isolation_res["accuracy"] == 0.0
        assert isolation_res["details"][0]["passed"] is False
        assert isolation_res["details"][0]["leaked_statuses"] == ["PENDING_REVIEW"]
