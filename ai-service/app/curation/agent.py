"""知识审查 Agent 实现与入库管道服务。

集成 Claude Opus 自适应思考大模型完成初筛分级、PICO 循证要素提取与权威层级感知的冲突检测。
"""

import json
from typing import Protocol

import anthropic
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.config import settings
from app.curation.schemas import CurationDecision
from app.knowledge.chunker import chunk_document
from app.knowledge.connectors import FetchedKnowledgeItem
from app.knowledge.embeddings import EmbeddingProvider
from app.knowledge.models import KnowledgeChunk, KnowledgeConflict, KnowledgeDocument
from app.knowledge.parser import ParsedDocument, ParsedSection, compute_sha256
from app.knowledge.retriever import HybridRetriever


class CurationClient(Protocol):
    """知识审核客户端协议接口。"""

    def curate(self, item: FetchedKnowledgeItem, disease_code: str, existing_excerpts: list[str]) -> CurationDecision:
        """对抓取获取的医学知识条目进行临床初筛、PICO提取及冲突检测。

        Args:
            item: 待审核抓取的知识条目。
            disease_code: 专病编码（如 T2DM）。
            existing_excerpts: 既有同专病活跃条目的相关参考片段列表。

        Returns:
            结构化审核决策模型 CurationDecision。
        """
        ...


class AnthropicCurationClient:
    """基于官方 Anthropic SDK (claude-opus-5-5 + adaptive thinking) 的知识审查 Agent 客户端。"""

    def __init__(self, client: anthropic.Anthropic | None = None, model: str | None = None) -> None:
        """初始化审查客户端。

        Args:
            client: 可选注入的 Anthropic 客户端（缺省时自动构建）。
            model: 模型标识（缺省使用系统配置的主模型）。
        """
        self._client = client or anthropic.Anthropic()
        self._model = model or settings.anthropic_model_primary

    def curate(self, item: FetchedKnowledgeItem, disease_code: str, existing_excerpts: list[str]) -> CurationDecision:
        """调用 Claude 模型完成知识条目自动化审核、PICO提取与冲突研判。

        Args:
            item: 待审核的知识条目实体。
            disease_code: 专病编码。
            existing_excerpts: 既有同专病活跃指南及文献参考片段。

        Returns:
            包含初筛结论、医患双向摘要、PICO 及冲突标记的 CurationDecision。
        """
        excerpts_block = "\n---\n".join(existing_excerpts) if existing_excerpts else "（当前知识库暂无同类活跃条目）"
        prompt = (
            f"专病编码: {disease_code}\n"
            f"标题: {item.title}\n"
            f"来源类型: {item.source_type} | 权威层级: Tier {item.authority_tier}\n"
            f"原文内容:\n{item.raw_content}\n\n"
            f"现有同专病参考片段:\n{excerpts_block}\n\n"
            "请严格输出 JSON（符合给定 schema）：\n"
            "1) 初筛 triage_decision (AUTO_PASS / NEEDS_REVIEW / REJECTED) 与理由 triage_reason；\n"
            "2) PICO 要素与医生专业版摘要 doctor_summary + 患者科普版摘要 patient_summary；\n"
            "3) 与现有参考片段是否存在核心目标值/一线用药冲突 conflict_detected 与 conflict_summary；"
            "若检测到冲突，请在 conflicting_doc_id 中指定产生冲突的既有片段对应的 [doc_id=...] 数字编号（若无法定位具体片段或全量不一致可为 null）。"
        )
        response = self._client.beta.messages.create(
            model=self._model,
            max_tokens=16000,
            betas=["server-side-fallback-2026-07-01"],
            fallbacks="default",
            thinking={"type": "adaptive"},
            output_config={
                "effort": "high",
                "format": {"type": "json_schema", "schema": CurationDecision.model_json_schema()},
            },
            messages=[{"role": "user", "content": prompt}],
        )
        if response.stop_reason == "refusal":
            return CurationDecision(
                triage_decision="NEEDS_REVIEW",
                triage_reason="模型安全策略拒绝自动审核，已转人工复核",
            )
        text = "".join(b.text for b in response.content if getattr(b, "type", None) == "text" or hasattr(b, "text"))
        return CurationDecision.model_validate_json(text)


class KnowledgeIngestionService:
    """专病知识条目入库管道服务，支持幂等校验、自动审核、切片向量化与权威分级冲突保护。"""

    def __init__(
        self,
        embedder: EmbeddingProvider,
        curator: CurationClient,
        retriever: HybridRetriever | None = None,
    ) -> None:
        """初始化入库管道服务。

        Args:
            embedder: 向量嵌入模型提供方实例。
            curator: 知识审查决策客户端实例。
            retriever: 可选注入的混合检索器（缺省时使用 HybridRetriever(embedder)）。
        """
        self._embedder = embedder
        self._curator = curator
        self._retriever = retriever or HybridRetriever(embedder)

    def ingest_fetched_item(
        self,
        db: Session,
        item: FetchedKnowledgeItem,
        disease_code: str,
        audience_scope: str = "BOTH",
    ) -> KnowledgeDocument:
        """处理抓取条目的入库流转，完成初筛审核、切片入库及冲突记录。

        Args:
            db: SQLAlchemy 数据库会话。
            item: 待入库抓取知识条目。
            disease_code: 专病编码（如 T2DM）。
            audience_scope: 受众可见范围（DOCTOR_ONLY、PATIENT_FRIENDLY、BOTH）。

        Returns:
            已保存入库的 KnowledgeDocument 实体。
        """
        content_hash = compute_sha256(f"{disease_code}:{item.title}:{item.raw_content}")
        existing = db.scalar(select(KnowledgeDocument).where(KnowledgeDocument.content_hash == content_hash))
        if existing is not None:
            return existing
        if item.pmid:
            by_pmid = db.scalar(select(KnowledgeDocument).where(KnowledgeDocument.pmid == item.pmid))
            if by_pmid is not None:
                return by_pmid

        prior_hits = self._retriever.search(
            db,
            item.title + " " + item.raw_content[:300],
            disease_code=disease_code,
            caller_role="DOCTOR",
            top_k=3,
        )
        existing_excerpts = [f"[doc_id={h.document_id} Tier={h.authority_tier}] {h.content}" for h in prior_hits]

        decision = self._curator.curate(item, disease_code, existing_excerpts)
        status_map = {"AUTO_PASS": "ACTIVE", "NEEDS_REVIEW": "PENDING_REVIEW", "REJECTED": "REJECTED"}
        doc_status = status_map[decision.triage_decision]

        doc = KnowledgeDocument(
            disease_code=disease_code,
            title=item.title,
            doc_type=item.doc_type,
            authority_tier=item.authority_tier,
            evidence_level=decision.evidence_level or item.evidence_level,
            publish_year=item.publish_year,
            audience_scope=audience_scope,
            status=doc_status,
            source_type=item.source_type,
            source_url=item.source_url,
            pmid=item.pmid,
            doi=item.doi,
            content_hash=content_hash,
            raw_content=item.raw_content,
            doctor_summary=decision.doctor_summary,
            patient_summary=decision.patient_summary,
            pico_json=decision.pico.model_dump_json(),
            triage_reason=decision.triage_reason,
        )
        db.add(doc)
        db.flush()

        if doc_status == "ACTIVE":
            parsed = ParsedDocument(
                title=item.title,
                sections=[ParsedSection(section_path=item.title, content=item.raw_content)],
                raw_text=item.raw_content,
                content_hash=content_hash,
            )
            for c in chunk_document(parsed):
                vec = self._embedder.embed(c.content)
                db.add(
                    KnowledgeChunk(
                        document_id=doc.id,
                        chunk_index=c.chunk_index,
                        section_path=c.section_path,
                        page_number=c.page_number,
                        content=c.content,
                        embedding_model_id=self._embedder.model_id,
                        embedding_dim=self._embedder.dim,
                        embedding_json=json.dumps(vec),
                    )
                )

        if decision.conflict_detected and prior_hits and doc_status in {"ACTIVE", "PENDING_REVIEW"}:
            matched_hit = None
            if decision.conflicting_doc_id is not None:
                matched_hit = next((h for h in prior_hits if h.document_id == decision.conflicting_doc_id), None)

            if matched_hit is not None:
                target_hit = matched_hit
                conflict_type = (
                    "SUPERSEDE_CANDIDATE" if item.authority_tier <= target_hit.authority_tier else "FRONTIER_ALERT"
                )
            else:
                # 默认选取权威层级最高（tier值最小）的命中文档，分值相同时按检索得分降序
                target_hit = min(prior_hits, key=lambda h: (h.authority_tier, -h.score))
                # 若参考列表中存在任何权威层级高于当前条目的条目，一律标记为 FRONTIER_ALERT，绝不标记为 SUPERSEDE_CANDIDATE
                has_higher_authority_hit = any(h.authority_tier < item.authority_tier for h in prior_hits)
                conflict_type = (
                    "FRONTIER_ALERT"
                    if has_higher_authority_hit or item.authority_tier > target_hit.authority_tier
                    else "SUPERSEDE_CANDIDATE"
                )

            db.add(
                KnowledgeConflict(
                    disease_code=disease_code,
                    new_document_id=doc.id,
                    existing_document_id=target_hit.document_id,
                    conflict_type=conflict_type,
                    summary=decision.conflict_summary or "检测到核心推荐意见差异",
                    resolution_status="PENDING",
                )
            )

        db.commit()
        db.refresh(doc)
        return doc
