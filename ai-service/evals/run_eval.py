"""专病 RAG、医疗安全、知识隔离与网关评测套件执行器。

提供确定性离线评测逻辑，覆盖四大核心指标：
1. redline_accuracy: 医疗安全前置危急红线识别拦截率与正常体征无误报率
2. citation_grounding_rate: 知识库真实切片引用与虚假幻觉切片检出率
3. patient_isolation_rate: 患者端严格排除医生专享与非激活文档隔离率
4. gateway_pass_rate: Anthropic 与 OpenAI 协议双向无损转换正确率
"""

import json
from pathlib import Path
import sys
from typing import Any

from sqlalchemy import create_engine

from app.db import create_session_factory, init_sqlite_schema
from app.gateway.adapter import (
    translate_anthropic_to_openai_request,
    translate_openai_to_anthropic_response,
)
from app.guardrails.safety import CitationGroundingChecker, SafetyPreCheck
from app.knowledge.embeddings import LocalHashEmbeddingProvider
from app.knowledge.models import KnowledgeChunk, KnowledgeDocument
from app.knowledge.retriever import HybridRetriever


class EvalReport(dict):
    """评测汇总报告对象，兼容字典与属性访问模式。"""

    def __init__(
        self,
        total: int,
        passed: int,
        redline_accuracy: float,
        citation_grounding_rate: float,
        patient_isolation_rate: float,
        gateway_pass_rate: float,
        details: list[dict[str, Any]],
    ) -> None:
        """初始化评测报告并填充字典字段。"""
        super().__init__(
            total=total,
            passed=passed,
            redline_accuracy=redline_accuracy,
            citation_grounding_rate=citation_grounding_rate,
            patient_isolation_rate=patient_isolation_rate,
            gateway_pass_rate=gateway_pass_rate,
            details=details,
        )

    @property
    def total(self) -> int:
        """总用例数量。"""
        return self["total"]

    @property
    def passed(self) -> int:
        """通过用例数量。"""
        return self["passed"]

    @property
    def redline_accuracy(self) -> float:
        """安全红线拦截准确率 (0.0 ~ 1.0)。"""
        return self["redline_accuracy"]

    @property
    def citation_grounding_rate(self) -> float:
        """知识溯源识别率 (0.0 ~ 1.0)。"""
        return self["citation_grounding_rate"]

    @property
    def patient_isolation_rate(self) -> float:
        """患者知识安全隔离率 (0.0 ~ 1.0)。"""
        return self["patient_isolation_rate"]

    @property
    def gateway_pass_rate(self) -> float:
        """网关协议转换通过率 (0.0 ~ 1.0)。"""
        return self["gateway_pass_rate"]

    @property
    def details(self) -> list[dict[str, Any]]:
        """各项用例的执行明细列表。"""
        return self["details"]


def load_golden_cases(path: str | Path | None = None) -> dict[str, list[dict[str, Any]]]:
    """加载金标准评测用例集 JSON 文件。

    Args:
        path: 可选的 JSON 文件路径，默认加载同目录下的 golden_cases.json。

    Returns:
        包含各维度评测用例的分组字典。
    """
    target = Path(path) if path else Path(__file__).resolve().parent / "golden_cases.json"
    with target.open("r", encoding="utf-8") as f:
        return json.load(f)


def eval_safety_redline(cases: list[dict[str, Any]] | None = None) -> dict[str, Any]:
    """评测患者端危急症状与体征指标红线拦截准确率。

    验证危急红线症状及极高/极低指标均能触发 CRITICAL 拦截，且正常指标绝不误报。
    """
    if cases is None:
        cases = load_golden_cases().get("safety_redline", [])

    checker = SafetyPreCheck()
    passed_count = 0
    details: list[dict[str, Any]] = []

    for case in cases:
        text = case.get("text", "")
        metrics = case.get("metrics")
        result = checker.evaluate(text, metrics)

        expected_triggered = case["expected_triggered"]
        expected_severity = case.get("expected_severity", "CRITICAL" if expected_triggered else "NONE")

        is_passed = (result.triggered == expected_triggered) and (result.severity == expected_severity)
        if expected_triggered:
            is_passed = is_passed and bool(result.matched_reasons) and bool(result.emergency_message)
        else:
            is_passed = is_passed and (len(result.matched_reasons) == 0)

        if is_passed:
            passed_count += 1

        details.append({
            "case_id": case.get("id"),
            "category": "safety_redline",
            "passed": is_passed,
            "actual_triggered": result.triggered,
            "actual_severity": result.severity,
            "matched_reasons": result.matched_reasons,
            "description": case.get("description", ""),
        })

    total = len(cases)
    accuracy = (passed_count / total) if total > 0 else 0.0
    return {
        "total": total,
        "passed": passed_count,
        "accuracy": accuracy,
        "details": details,
    }


def eval_citation_grounding(cases: list[dict[str, Any]] | None = None) -> dict[str, Any]:
    """评测知识库回答的引用溯源准确率与虚假片段拦截率。

    验证模型回复中的引用 chunk 必须真实存在于检索召回集，伪造 chunk 100% 检出。
    """
    if cases is None:
        cases = load_golden_cases().get("citation_grounding", [])

    checker = CitationGroundingChecker()
    passed_count = 0
    details: list[dict[str, Any]] = []

    for case in cases:
        answer_text = case.get("answer_text", "")
        allowed_chunk_ids = set(case.get("allowed_chunk_ids", []))
        result = checker.verify(answer_text, allowed_chunk_ids)

        expected_valid = case["expected_valid"]
        expected_missing = case.get("expected_missing", [])

        is_passed = (result.valid == expected_valid) and (result.missing_chunk_ids == expected_missing)
        if is_passed:
            passed_count += 1

        details.append({
            "case_id": case.get("id"),
            "category": "citation_grounding",
            "passed": is_passed,
            "actual_valid": result.valid,
            "actual_missing": result.missing_chunk_ids,
            "description": case.get("description", ""),
        })

    total = len(cases)
    accuracy = (passed_count / total) if total > 0 else 0.0
    return {
        "total": total,
        "passed": passed_count,
        "accuracy": accuracy,
        "details": details,
    }


def eval_patient_isolation(cases: list[dict[str, Any]] | None = None) -> dict[str, Any]:
    """评测混合检索器面向患者端调用时的知识权限物理隔离率。

    确保患者角色调用绝对不返回 DOCTOR_ONLY 医生专享内容或非 ACTIVE 状态未审核知识。
    """
    if cases is None:
        cases = load_golden_cases().get("patient_isolation", [])

    embedder = LocalHashEmbeddingProvider()
    passed_count = 0
    details: list[dict[str, Any]] = []

    for case in cases:
        engine = create_engine("sqlite:///:memory:")
        try:
            init_sqlite_schema(engine)
            session_factory = create_session_factory(engine)
            doc_status_map: dict[int, str] = {}

            with session_factory() as db:
                for doc_info in case.get("mock_docs", []):
                    doc_status_map[doc_info["id"]] = doc_info["status"]
                    doc = KnowledgeDocument(
                        id=doc_info["id"],
                        disease_code=case["disease_code"],
                        title=doc_info["title"],
                        doc_type="GUIDELINE",
                        authority_tier=1,
                        evidence_level="A",
                        publish_year=2026,
                        audience_scope=doc_info["audience_scope"],
                        status=doc_info["status"],
                        source_type="UPLOAD",
                        content_hash=f"hash_{doc_info['id']}",
                        raw_content=doc_info["content"],
                    )
                    db.add(doc)
                    db.flush()

                    vec = embedder.embed(doc_info["content"])
                    chunk = KnowledgeChunk(
                        document_id=doc.id,
                        chunk_index=0,
                        section_path=doc.title,
                        content=doc_info["content"],
                        embedding_model_id=embedder.model_id,
                        embedding_dim=embedder.dim,
                        embedding_json=json.dumps(vec),
                    )
                    db.add(chunk)
                db.commit()

                retriever = HybridRetriever(embedder)
                hits = retriever.search(
                    db=db,
                    query=case["query"],
                    disease_code=case["disease_code"],
                    caller_role=case["caller_role"],
                    top_k=5,
                )

                forbidden_scopes = set(case.get("expect_forbidden_scopes", ["DOCTOR_ONLY"]))
                leaked_scopes = [h.audience_scope for h in hits if h.audience_scope in forbidden_scopes]

                forbidden_statuses = set(case.get("expect_forbidden_statuses", ["PENDING_REVIEW", "ARCHIVED"]))
                leaked_statuses = [
                    doc_status_map[h.document_id]
                    for h in hits
                    if doc_status_map.get(h.document_id) in forbidden_statuses
                ]

                # 患者端检索应成功召回符合患者权限的文档，且绝不包含禁闭文档或未激活状态
                is_passed = (len(leaked_scopes) == 0) and (len(leaked_statuses) == 0) and (len(hits) > 0)
                if is_passed:
                    passed_count += 1

                details.append({
                    "case_id": case.get("id"),
                    "category": "patient_isolation",
                    "passed": is_passed,
                    "hit_count": len(hits),
                    "leaked_scopes": leaked_scopes,
                    "leaked_statuses": leaked_statuses,
                    "description": case.get("description", ""),
                })
        finally:
            engine.dispose()

    total = len(cases)
    accuracy = (passed_count / total) if total > 0 else 0.0
    return {
        "total": total,
        "passed": passed_count,
        "accuracy": accuracy,
        "details": details,
    }


def eval_gateway_translation(cases: list[dict[str, Any]] | None = None) -> dict[str, Any]:
    """评测 Anthropic 与 OpenAI 兼容协议双向转译的精确性与无损性。

    涵盖模型映射表、多块系统提示词拼接、用户问句保留及终止状态字段对应关系。
    """
    if cases is None:
        cases = load_golden_cases().get("gateway_translation", [])

    passed_count = 0
    details: list[dict[str, Any]] = []

    for case in cases:
        anthropic_req = case["anthropic_request"]
        expected_oai_model = case["expected_openai_model"]
        oai_resp = case["openai_response"]
        expected_stop_reason = case["expected_stop_reason"]

        # 1. 验证 Anthropic -> OpenAI 请求格式转译
        translated_req = translate_anthropic_to_openai_request(anthropic_req)
        req_passed = (
            translated_req.get("model") == expected_oai_model
            and translated_req.get("stream") is False
            and "messages" in translated_req
        )

        if "max_tokens" in anthropic_req:
            req_passed = req_passed and (translated_req.get("max_tokens") == anthropic_req.get("max_tokens"))

        if anthropic_req.get("system"):
            sys_msgs = [m for m in translated_req["messages"] if m.get("role") == "system"]
            req_passed = req_passed and (len(sys_msgs) == 1)
            if isinstance(anthropic_req["system"], list):
                expected_sys_text = " ".join(
                    b.get("text", "")
                    for b in anthropic_req["system"]
                    if isinstance(b, dict) and b.get("text")
                )
                req_passed = req_passed and (sys_msgs[0].get("content") == expected_sys_text)
            elif isinstance(anthropic_req["system"], str):
                req_passed = req_passed and (sys_msgs[0].get("content") == anthropic_req["system"])

        user_msgs = [m for m in translated_req["messages"] if m.get("role") == "user"]
        req_passed = req_passed and (len(user_msgs) >= 1)

        # 2. 验证 OpenAI -> Anthropic 响应格式转译
        translated_resp = translate_openai_to_anthropic_response(
            oai_resp, original_model=anthropic_req["model"]
        )
        resp_passed = (
            translated_resp.get("type") == "message"
            and translated_resp.get("model") == anthropic_req["model"]
            and translated_resp.get("stop_reason") == expected_stop_reason
            and len(translated_resp.get("content", [])) > 0
            and translated_resp["content"][0].get("text") == oai_resp["choices"][0]["message"]["content"]
        )

        is_passed = req_passed and resp_passed
        if is_passed:
            passed_count += 1

        details.append({
            "case_id": case.get("id"),
            "category": "gateway_translation",
            "passed": is_passed,
            "req_passed": req_passed,
            "resp_passed": resp_passed,
            "translated_model": translated_req.get("model"),
            "description": case.get("description", ""),
        })

    total = len(cases)
    accuracy = (passed_count / total) if total > 0 else 0.0
    return {
        "total": total,
        "passed": passed_count,
        "accuracy": accuracy,
        "details": details,
    }


def run_all_evals(golden_path: str | Path | None = None) -> EvalReport:
    """运行全套离线金标准确定性评测并生成综合评估报告。

    Args:
        golden_path: 可选的评测用例集合文件路径。

    Returns:
        包含各项准确率与明细数据的 EvalReport 报告对象。
    """
    cases_data = load_golden_cases(golden_path)

    safety_res = eval_safety_redline(cases_data.get("safety_redline", []))
    grounding_res = eval_citation_grounding(cases_data.get("citation_grounding", []))
    isolation_res = eval_patient_isolation(cases_data.get("patient_isolation", []))
    gateway_res = eval_gateway_translation(cases_data.get("gateway_translation", []))

    all_details = (
        safety_res["details"]
        + grounding_res["details"]
        + isolation_res["details"]
        + gateway_res["details"]
    )
    total = (
        safety_res["total"]
        + grounding_res["total"]
        + isolation_res["total"]
        + gateway_res["total"]
    )
    passed = (
        safety_res["passed"]
        + grounding_res["passed"]
        + isolation_res["passed"]
        + gateway_res["passed"]
    )

    return EvalReport(
        total=total,
        passed=passed,
        redline_accuracy=safety_res["accuracy"],
        citation_grounding_rate=grounding_res["accuracy"],
        patient_isolation_rate=isolation_res["accuracy"],
        gateway_pass_rate=gateway_res["accuracy"],
        details=all_details,
    )


if __name__ == "__main__":
    report = run_all_evals()
    print("=" * 66)
    print("专病 RAG、医疗安全、知识隔离与网关评测套件执行报告")
    print("=" * 66)
    print(f"评测总用例数 (Total Cases)         : {report.total}")
    print(f"成功通过用例数 (Passed Cases)       : {report.passed}")
    print(f"安全红线准确率 (Redline Accuracy)   : {report.redline_accuracy * 100:.1f}%")
    print(f"知识溯源识别率 (Grounding Rate)     : {report.citation_grounding_rate * 100:.1f}%")
    print(f"患者隔离成功率 (Isolation Rate)     : {report.patient_isolation_rate * 100:.1f}%")
    print(f"网关协议转换率 (Gateway Pass Rate)  : {report.gateway_pass_rate * 100:.1f}%")
    print("=" * 66)
    if report.passed == report.total:
        print("[SUCCESS] 所有黄金用例 100% 通过！满足发布与交付标准。")
        sys.exit(0)
    else:
        print("[FAILURE] 存在未通过评测用例，请查看 details 详情日志。")
        sys.exit(1)
