"""权威度加权混合检索器与检索结果数据结构。"""

from dataclasses import dataclass
import json
import re

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.knowledge.embeddings import EmbeddingProvider, cosine_similarity
from app.knowledge.models import KnowledgeChunk, KnowledgeDocument


@dataclass(frozen=True)
class RetrievedChunk:
    """检索命中的知识切片及关联文档元数据。"""

    chunk_id: int
    document_id: int
    title: str
    section_path: str
    page_number: int | None
    content: str
    authority_tier: int
    evidence_level: str
    publish_year: int
    audience_scope: str
    pmid: str | None
    source_url: str | None
    score: float


class HybridRetriever:
    """基于向量相似度与关键词重叠的 RRF 倒数排名融合检索器，支持权威度分级与时效性加权。"""

    TIER_BONUS: dict[int, float] = {1: 0.35, 2: 0.15, 3: 0.0}
    RRF_K: int = 60

    def __init__(self, embedder: EmbeddingProvider) -> None:
        """初始化混合检索器。

        Args:
            embedder: 向量嵌入提供方实例。
        """
        self._embedder = embedder

    def search(
        self,
        db: Session,
        query: str,
        disease_code: str,
        caller_role: str = "DOCTOR",
        top_k: int = 5,
    ) -> list[RetrievedChunk]:
        """执行混合检索并返回排序后的切片列表。

        严格遵守受众隔离与状态过滤规则：患者端调用时自动剔除医生专享文档，且只检索 ACTIVE 状态文档。

        Args:
            db: SQLAlchemy 数据库会话。
            query: 用户检索问句或关键词。
            disease_code: 专病代码（如 T2DM）。
            caller_role: 调用者角色（DOCTOR 或 PATIENT，大小写不敏感，默认为 DOCTOR）。
            top_k: 返回结果最大条数（必须大于 0）。

        Returns:
            按综合得分降序排列的 RetrievedChunk 列表。

        Raises:
            ValueError: 当 top_k 小于等于 0 时抛出。
        """
        if top_k <= 0:
            raise ValueError(f"top_k must be greater than 0, got {top_k}")

        allowed_scopes = (
            ("PATIENT_FRIENDLY", "BOTH")
            if caller_role.strip().upper() == "PATIENT"
            else ("DOCTOR_ONLY", "PATIENT_FRIENDLY", "BOTH")
        )

        stmt = (
            select(KnowledgeChunk, KnowledgeDocument)
            .join(KnowledgeDocument, KnowledgeChunk.document_id == KnowledgeDocument.id)
            .where(
                KnowledgeDocument.disease_code == disease_code,
                KnowledgeDocument.status == "ACTIVE",
                KnowledgeDocument.audience_scope.in_(allowed_scopes),
                KnowledgeChunk.embedding_model_id == self._embedder.model_id,
            )
        )
        rows = db.execute(stmt).all()
        if not rows:
            return []

        q_vec = self._embedder.embed(query)
        q_terms = set(re.findall(r"[A-Za-z0-9_]+|[一-鿿]", query.lower()))

        vec_scored: list[tuple[int, float]] = []
        kw_scored: list[tuple[int, float]] = []
        meta_map: dict[int, tuple[KnowledgeChunk, KnowledgeDocument]] = {}

        for chunk, doc in rows:
            meta_map[chunk.id] = (chunk, doc)
            try:
                c_vec = json.loads(chunk.embedding_json)
            except (json.JSONDecodeError, TypeError):
                c_vec = []
            vec_scored.append((chunk.id, cosine_similarity(q_vec, c_vec)))

            c_terms = set(re.findall(r"[A-Za-z0-9_]+|[一-鿿]", f"{doc.title} {chunk.content}".lower()))
            overlap = len(q_terms & c_terms) / max(1, len(q_terms))
            kw_scored.append((chunk.id, overlap))

        vec_scored.sort(key=lambda x: x[1], reverse=True)
        kw_scored.sort(key=lambda x: x[1], reverse=True)

        rrf_scores: dict[int, float] = {cid: 0.0 for cid in meta_map}
        for rank, (cid, _) in enumerate(vec_scored, start=1):
            rrf_scores[cid] += 1.0 / (self.RRF_K + rank)
        for rank, (cid, _) in enumerate(kw_scored, start=1):
            rrf_scores[cid] += 1.0 / (self.RRF_K + rank)

        results: list[RetrievedChunk] = []
        for cid, base_rrf in rrf_scores.items():
            chunk, doc = meta_map[cid]
            tier_boost = self.TIER_BONUS.get(doc.authority_tier, 0.0)
            year_boost = max(0, doc.publish_year - 2020) * 0.005
            final_score = round(base_rrf * 10.0 + tier_boost + year_boost, 6)
            results.append(
                RetrievedChunk(
                    chunk_id=chunk.id,
                    document_id=doc.id,
                    title=doc.title,
                    section_path=chunk.section_path,
                    page_number=chunk.page_number,
                    content=chunk.content,
                    authority_tier=doc.authority_tier,
                    evidence_level=doc.evidence_level,
                    publish_year=doc.publish_year,
                    audience_scope=doc.audience_scope,
                    pmid=doc.pmid,
                    source_url=doc.source_url,
                    score=final_score,
                )
            )

        results.sort(key=lambda r: r.score, reverse=True)
        return results[:top_k]
