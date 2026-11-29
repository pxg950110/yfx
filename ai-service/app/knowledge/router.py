"""专病知识库与临床审查 REST 路由模块。

提供知识文档上传、URL导入、多源订阅与自动化同步触发、混合检索、
待人工复核文献审批以及权威分级冲突研判决议等核心接口。
"""

from datetime import datetime
import json
import logging
from typing import Any, Literal

from fastapi import APIRouter, Depends, File, Form, HTTPException, Query, UploadFile
import httpx
from pydantic import BaseModel, Field
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.config import settings
from app.curation.agent import AnthropicCurationClient, CurationClient, KnowledgeIngestionService
from app.db import get_db
from app.knowledge.chunker import chunk_document
from app.knowledge.connectors import (
    ClinicalTrialsConnector,
    FetchedKnowledgeItem,
    PubMedConnector,
    RssWebWatcher,
    UrlImporter,
)
from app.knowledge.embeddings import LocalHashEmbeddingProvider
from app.knowledge.models import (
    KnowledgeChunk,
    KnowledgeConflict,
    KnowledgeDocument,
    SyncJobRun,
    SyncSubscription,
)
from app.knowledge.parser import ParsedDocument, ParsedSection, compute_sha256, parse_bytes
from app.knowledge.retriever import HybridRetriever

logger = logging.getLogger(__name__)

router = APIRouter(prefix="/api/ai/v1/knowledge", tags=["knowledge"])

VALID_AUDIENCE_SCOPES = {"DOCTOR_ONLY", "PATIENT_FRIENDLY", "BOTH"}


def get_embedder() -> LocalHashEmbeddingProvider:
    """获取全局向量嵌入提供方实例。"""
    return LocalHashEmbeddingProvider(model_id=settings.embedding_model_id, dim=settings.embedding_dim)


def get_curation_client() -> CurationClient:
    """获取知识自动化审查客户端实例。"""
    return AnthropicCurationClient()


class ConnectorFactory:
    """外部数据源连接器工厂，支持生命周期管理与客户端依赖注入。"""

    def __init__(self, http_client: httpx.Client | None = None) -> None:
        """初始化工厂。

        Args:
            http_client: 可选外部注入的 HTTP 客户端实例。
        """
        self.http_client = http_client

    def create_pubmed_connector(self, api_key: str | None = None) -> PubMedConnector:
        """创建 PubMed/PMC 数据获取连接器。"""
        return PubMedConnector(http_client=self.http_client, api_key=api_key)

    def create_rss_watcher(self) -> RssWebWatcher:
        """创建 RSS / Web Feed 订阅监控连接器。"""
        return RssWebWatcher(http_client=self.http_client)

    def create_trials_connector(self) -> ClinicalTrialsConnector:
        """创建 ClinicalTrials.gov 临床试验检索连接器。"""
        return ClinicalTrialsConnector(http_client=self.http_client)

    def create_url_importer(self) -> UrlImporter:
        """创建指定网页与单篇指南 URL 抓取导入器。"""
        return UrlImporter(http_client=self.http_client)


def get_connector_factory() -> ConnectorFactory:
    """FastAPI 依赖注入：获取外部连接器工厂实例。"""
    return ConnectorFactory()


class SubscriptionCreate(BaseModel):
    """创建外部数据源同步订阅的请求参数模型。"""

    disease_code: str = Field(..., description="专病编码，如 T2DM、HTN")
    connector_type: Literal["PUBMED", "RSS", "TRIAL"] = Field(..., description="连接器类型：PUBMED、RSS、TRIAL")
    query_or_url: str = Field(..., description="检索关键词或订阅源 URL 地址")
    cron_expr: str = Field("0 2 * * 1", description="定时触发 Cron 表达式")
    max_items: int = Field(10, description="单次抓取最大条目数")


class UrlImportRequest(BaseModel):
    """指定 URL 抓取导入知识条目的请求参数模型。"""

    url: str = Field(..., description="目标网页或 PDF 资源的 URL")
    disease_code: str = Field(..., description="专病编码")
    authority_tier: int = Field(1, description="权威层级：1(权威指南), 2(文献RCT), 3(临床试验/其他)")
    audience_scope: str = Field("DOCTOR_ONLY", description="受众范围：DOCTOR_ONLY, PATIENT_FRIENDLY, BOTH")


class ConflictResolveRequest(BaseModel):
    """知识冲突决策处理请求参数模型。"""

    action: str = Field(..., description="决议操作：CONFIRM_SUPERSEDE 或 DISMISS")


def _validate_tier_and_audience(authority_tier: int, audience_scope: str) -> None:
    """校验权威层级与受众可见范围参数合法性。"""
    if authority_tier not in {1, 2, 3}:
        raise HTTPException(
            status_code=400,
            detail=f"Invalid authority_tier: {authority_tier}. Allowed values are 1, 2, or 3.",
        )
    if audience_scope not in VALID_AUDIENCE_SCOPES:
        raise HTTPException(
            status_code=400,
            detail=f"Invalid audience_scope: '{audience_scope}'. Allowed values are {sorted(VALID_AUDIENCE_SCOPES)}.",
        )


@router.post("/upload")
def upload_document(
    disease_code: str = Form(...),
    doc_type: str = Form("GUIDELINE"),
    authority_tier: int = Form(1),
    audience_scope: str = Form("DOCTOR_ONLY"),
    file: UploadFile = File(...),
    db: Session = Depends(get_db),
    curator: CurationClient = Depends(get_curation_client),
) -> dict[str, Any]:
    """上传本地文件并解析审核入库。由线程池承接避免阻塞事件循环。"""
    _validate_tier_and_audience(authority_tier, audience_scope)
    data = file.file.read()
    try:
        parsed = parse_bytes(file.filename or "upload.md", data)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc

    item = FetchedKnowledgeItem(
        title=parsed.title,
        raw_content=parsed.raw_content,
        source_type="UPLOAD",
        doc_type=doc_type,
        authority_tier=authority_tier,
        evidence_level="A" if authority_tier == 1 else "B",
        publish_year=2026,
    )
    svc = KnowledgeIngestionService(embedder=get_embedder(), curator=curator)
    doc = svc.ingest_fetched_item(db, item, disease_code=disease_code, audience_scope=audience_scope)
    return {"id": doc.id, "title": doc.title, "status": doc.status, "authority_tier": doc.authority_tier}


@router.post("/import-url")
def import_from_url(
    req: UrlImportRequest,
    db: Session = Depends(get_db),
    curator: CurationClient = Depends(get_curation_client),
    connector_factory: ConnectorFactory = Depends(get_connector_factory),
) -> dict[str, Any]:
    """通过 URL 抓取解析单篇在线资源并流转入库。"""
    _validate_tier_and_audience(req.authority_tier, req.audience_scope)
    with connector_factory.create_url_importer() as importer:
        try:
            item = importer.fetch_url(req.url, disease_code=req.disease_code, authority_tier=req.authority_tier)
        except ValueError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc

    svc = KnowledgeIngestionService(embedder=get_embedder(), curator=curator)
    doc = svc.ingest_fetched_item(db, item, disease_code=req.disease_code, audience_scope=req.audience_scope)
    return {"id": doc.id, "title": doc.title, "status": doc.status}


@router.get("/search")
def search_knowledge(
    q: str,
    disease_code: str,
    caller_role: str = "DOCTOR",
    top_k: int = Query(5, gt=0, description="返回最大条目数，必须大于0"),
    db: Session = Depends(get_db),
) -> dict[str, Any]:
    """基于权威层级与角色视角的混合语义检索。"""
    retriever = HybridRetriever(get_embedder())
    hits = retriever.search(db, query=q, disease_code=disease_code, caller_role=caller_role, top_k=top_k)
    return {"hits": [h.__dict__ for h in hits]}


@router.post("/subscriptions")
def create_subscription(
    req: SubscriptionCreate,
    db: Session = Depends(get_db),
) -> dict[str, Any]:
    """创建外部数据源定时同步订阅。"""
    sub = SyncSubscription(**req.model_dump())
    db.add(sub)
    db.commit()
    db.refresh(sub)
    return {"id": sub.id, "disease_code": sub.disease_code, "connector_type": sub.connector_type}


@router.post("/subscriptions/{sub_id}/sync")
def trigger_sync(
    sub_id: int,
    db: Session = Depends(get_db),
    curator: CurationClient = Depends(get_curation_client),
    connector_factory: ConnectorFactory = Depends(get_connector_factory),
) -> dict[str, Any]:
    """手动或定时触发指定数据源的抓取与入库同步。"""
    sub = db.get(SyncSubscription, sub_id)
    if sub is None:
        raise HTTPException(status_code=404, detail="Subscription not found")

    job = SyncJobRun(subscription_id=sub.id, status="RUNNING")
    db.add(job)
    db.commit()
    db.refresh(job)
    job_id = job.id

    try:
        if sub.connector_type == "PUBMED":
            with connector_factory.create_pubmed_connector(api_key=settings.ncbi_api_key) as conn:
                items = conn.fetch_recent(sub.query_or_url, max_items=sub.max_items)
        elif sub.connector_type == "RSS":
            with connector_factory.create_rss_watcher() as watcher:
                items = watcher.fetch_feed(sub.query_or_url)
        elif sub.connector_type == "TRIAL":
            with connector_factory.create_trials_connector() as trials:
                items = trials.fetch_trials(sub.query_or_url, max_items=sub.max_items)
        else:
            raise HTTPException(status_code=400, detail=f"Unsupported connector_type: {sub.connector_type}")

        svc = KnowledgeIngestionService(embedder=get_embedder(), curator=curator)
        ingested_count = 0
        for item in items:
            content_hash = compute_sha256(f"{sub.disease_code}:{item.title}:{item.raw_content}")
            existing_id = db.scalar(
                select(KnowledgeDocument.id).where(
                    (KnowledgeDocument.content_hash == content_hash)
                    | ((KnowledgeDocument.pmid.is_not(None)) & (KnowledgeDocument.pmid == item.pmid))
                )
            )
            svc.ingest_fetched_item(db, item, disease_code=sub.disease_code, audience_scope="DOCTOR_ONLY")
            if existing_id is None:
                ingested_count += 1

        active_job = db.get(SyncJobRun, job_id)
        if active_job is not None:
            active_job.status = "COMPLETED"
            active_job.fetched_count = len(items)
            active_job.ingested_count = ingested_count
            active_job.finished_at = datetime.utcnow()
            db.commit()
        return {"job_id": job_id, "fetched": len(items), "ingested": ingested_count, "status": "COMPLETED"}
    except HTTPException as http_exc:
        db.rollback()
        failed_job = db.get(SyncJobRun, job_id)
        if failed_job is not None:
            failed_job.status = "FAILED"
            failed_job.error_message = str(http_exc.detail)
            failed_job.finished_at = datetime.utcnow()
            db.commit()
        raise
    except Exception as exc:
        logger.exception("Sync job %s failed: %s", job_id, exc)
        db.rollback()
        failed_job = db.get(SyncJobRun, job_id)
        if failed_job is not None:
            failed_job.status = "FAILED"
            failed_job.error_message = str(exc)
            failed_job.finished_at = datetime.utcnow()
            db.commit()
        raise HTTPException(status_code=500, detail=f"Sync job failed: {exc}") from exc


@router.get("/curation/pending")
def list_pending_curation(db: Session = Depends(get_db)) -> list[dict[str, Any]]:
    """查询等待人工临床复核的知识文档列表。"""
    docs = db.scalars(select(KnowledgeDocument).where(KnowledgeDocument.status == "PENDING_REVIEW")).all()
    return [
        {
            "id": d.id,
            "title": d.title,
            "disease_code": d.disease_code,
            "triage_reason": d.triage_reason,
            "authority_tier": d.authority_tier,
        }
        for d in docs
    ]


@router.post("/curation/{doc_id}/approve")
def approve_pending_document(doc_id: int, db: Session = Depends(get_db)) -> dict[str, Any]:
    """人工审批通过处于待复核状态的知识文档，激活切片并建立向量索引。"""
    doc = db.get(KnowledgeDocument, doc_id)
    if doc is None:
        raise HTTPException(status_code=404, detail="Document not found")
    if doc.status != "PENDING_REVIEW":
        raise HTTPException(
            status_code=400,
            detail=f"Cannot approve document with status '{doc.status}'. Only 'PENDING_REVIEW' documents can be approved.",
        )
    doc.status = "ACTIVE"
    embedder = get_embedder()
    if not doc.chunks:
        parsed = ParsedDocument(
            title=doc.title,
            sections=[ParsedSection(section_path=doc.title, content=doc.raw_content)],
            raw_text=doc.raw_content,
            content_hash=doc.content_hash,
        )
        for c in chunk_document(parsed):
            vec = embedder.embed(c.content)
            db.add(
                KnowledgeChunk(
                    document_id=doc.id,
                    chunk_index=c.chunk_index,
                    section_path=c.section_path,
                    page_number=c.page_number,
                    content=c.content,
                    embedding_model_id=embedder.model_id,
                    embedding_dim=embedder.dim,
                    embedding_json=json.dumps(vec),
                )
            )
    db.commit()
    return {"id": doc.id, "status": doc.status}


@router.get("/conflicts")
def list_conflicts(db: Session = Depends(get_db)) -> list[dict[str, Any]]:
    """查询未决议的临床知识冲突记录列表。"""
    rows = db.scalars(select(KnowledgeConflict).where(KnowledgeConflict.resolution_status == "PENDING")).all()
    return [
        {
            "id": r.id,
            "disease_code": r.disease_code,
            "new_document_id": r.new_document_id,
            "existing_document_id": r.existing_document_id,
            "conflict_type": r.conflict_type,
            "summary": r.summary,
        }
        for r in rows
    ]


@router.post("/conflicts/{conflict_id}/resolve")
def resolve_conflict(
    conflict_id: int,
    req: ConflictResolveRequest,
    db: Session = Depends(get_db),
) -> dict[str, Any]:
    """决议临床知识冲突，严格执行前沿文献对权威指南的防越级覆盖保护。"""
    conflict = db.get(KnowledgeConflict, conflict_id)
    if conflict is None:
        raise HTTPException(status_code=404, detail="Conflict not found")

    if req.action == "CONFIRM_SUPERSEDE":
        if conflict.conflict_type != "SUPERSEDE_CANDIDATE":
            raise HTTPException(
                status_code=400,
                detail=(
                    f"Cannot supersede existing document from conflict type '{conflict.conflict_type}'. "
                    "Only 'SUPERSEDE_CANDIDATE' (same or higher authority tier) can supersede existing guidelines. "
                    "FRONTIER_ALERT requires human dismiss or manual guideline revision."
                ),
            )
        conflict.resolution_status = "RESOLVED"
        existing_doc = db.get(KnowledgeDocument, conflict.existing_document_id)
        if existing_doc is not None:
            existing_doc.status = "SUPERSEDED"
    elif req.action == "DISMISS":
        conflict.resolution_status = "DISMISSED"
    else:
        raise HTTPException(
            status_code=400,
            detail=f"Unsupported action: '{req.action}'. Allowed actions are 'CONFIRM_SUPERSEDE' or 'DISMISS'.",
        )

    db.commit()
    return {"id": conflict.id, "resolution_status": conflict.resolution_status, "action": req.action}
