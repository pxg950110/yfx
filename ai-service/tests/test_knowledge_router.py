"""知识库与审查 REST API 路由端点测试集。

覆盖：
1. 文档上传与医患双向检索端到端流程；
2. 患者检索权限隔离（DOCTOR_ONLY 不对患者暴露）；
3. 不支持文件格式及非法参数校验（HTTP 400）；
4. URL 导入与协议校验；
5. 多源订阅创建、触发同步（fetched vs ingested 幂等计数统计）及失败标记；
6. 待复核文献列表与人工审核通过入库；
7. 知识冲突决策与 FRONTIER_ALERT 保护屏障（禁止越级替换指南）。
"""

from fastapi.testclient import TestClient
import pytest
from sqlalchemy import create_engine, select
from sqlalchemy.pool import StaticPool

from app.curation.schemas import CurationDecision, PicoSummary
from app.db import create_session_factory, get_db, init_sqlite_schema
from app.knowledge.connectors import FetchedKnowledgeItem
from app.knowledge.models import KnowledgeConflict, KnowledgeDocument, SyncJobRun, SyncSubscription
from app.knowledge.router import ConnectorFactory, get_connector_factory, get_curation_client
from app.main import app


class FakeRouterCurator:
    """测试用自动化审查决策桩。"""

    def __init__(self, triage_decision: str = "AUTO_PASS") -> None:
        self.triage_decision = triage_decision

    def curate(self, item, disease_code, existing_excerpts):
        return CurationDecision(
            triage_decision=self.triage_decision,
            triage_reason="测试审核通过" if self.triage_decision == "AUTO_PASS" else "需要临床医生复核",
            evidence_level="A",
            doctor_summary="控制空腹血糖4.4-7.0mmol/L",
            patient_summary="空腹血糖建议保持在4.4到7.0之间",
            pico=PicoSummary(population="T2DM", intervention="血糖控制", outcome="达标"),
        )


class FakeConnectorFactory(ConnectorFactory):
    """测试用连接器工厂桩。"""

    def __init__(self, items: list[FetchedKnowledgeItem] | None = None, fail: bool = False) -> None:
        super().__init__()
        self.items = items or []
        self.fail = fail

    class FakeConnector:
        def __init__(self, items: list[FetchedKnowledgeItem], fail: bool) -> None:
            self.items = items
            self.fail = fail

        def __enter__(self):
            return self

        def __exit__(self, exc_type, exc_val, exc_tb):
            pass

        def fetch_recent(self, query: str, max_items: int = 10):
            if self.fail:
                raise RuntimeError("PubMed connection timeout")
            return self.items[:max_items]

        def fetch_feed(self, feed_url: str):
            if self.fail:
                raise RuntimeError("RSS feed unreachable")
            return self.items

        def fetch_trials(self, condition: str, max_items: int = 10):
            if self.fail:
                raise RuntimeError("Trials API error")
            return self.items[:max_items]

        def fetch_url(self, url: str, disease_code: str, authority_tier: int = 1):
            if self.fail:
                raise RuntimeError("Fetch URL failure")
            if not url.startswith("http://") and not url.startswith("https://"):
                raise ValueError("Invalid URL scheme")
            return FetchedKnowledgeItem(
                title=f"{disease_code} Imported URL",
                raw_content="Imported URL content for clinical guidance.",
                source_type="URL_IMPORT",
                doc_type="GUIDELINE",
                authority_tier=authority_tier,
                evidence_level="A",
                publish_year=2026,
                source_url=url,
            )

    def create_pubmed_connector(self, api_key: str | None = None):
        return self.FakeConnector(self.items, self.fail)

    def create_rss_watcher(self):
        return self.FakeConnector(self.items, self.fail)

    def create_trials_connector(self):
        return self.FakeConnector(self.items, self.fail)

    def create_url_importer(self):
        return self.FakeConnector(self.items, self.fail)


@pytest.fixture
def test_setup():
    """提供独立的内存数据库会话与测试客户端。"""
    engine = create_engine("sqlite:///:memory:", connect_args={"check_same_thread": False}, poolclass=StaticPool)
    init_sqlite_schema(engine)
    SessionFactory = create_session_factory(engine)

    def override_db():
        with SessionFactory() as db:
            yield db

    app.dependency_overrides[get_db] = override_db
    app.dependency_overrides[get_curation_client] = lambda: FakeRouterCurator("AUTO_PASS")
    app.dependency_overrides[get_connector_factory] = lambda: FakeConnectorFactory()

    client = TestClient(app)
    try:
        yield client, SessionFactory
    finally:
        app.dependency_overrides.clear()


def test_upload_and_search_knowledge_end_to_end(test_setup):
    """测试指南文档上传与检索端到端全流程。"""
    client, _ = test_setup
    resp = client.post(
        "/api/ai/v1/knowledge/upload",
        data={"disease_code": "T2DM", "doc_type": "GUIDELINE", "authority_tier": "1", "audience_scope": "BOTH"},
        files={"file": ("guide.md", "# T2DM\n空腹血糖控制目标为4.4-7.0 mmol/L。".encode("utf-8"), "text/markdown")},
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["status"] == "ACTIVE"
    assert data["authority_tier"] == 1

    search_resp = client.get("/api/ai/v1/knowledge/search", params={"q": "空腹血糖目标", "disease_code": "T2DM", "caller_role": "PATIENT"})
    assert search_resp.status_code == 200
    hits = search_resp.json()["hits"]
    assert len(hits) == 1
    assert hits[0]["authority_tier"] == 1


def test_patient_search_isolation(test_setup):
    """测试医生专属知识（DOCTOR_ONLY）对患者检索的访问隔离。"""
    client, _ = test_setup
    upload_resp = client.post(
        "/api/ai/v1/knowledge/upload",
        data={"disease_code": "T2DM", "doc_type": "LITERATURE", "authority_tier": "2", "audience_scope": "DOCTOR_ONLY"},
        files={"file": ("rct_study.md", "# 二甲双胍临床试验\n胰岛素抵抗机制解析与处方剂量。".encode("utf-8"), "text/markdown")},
    )
    assert upload_resp.status_code == 200
    assert upload_resp.json()["status"] == "ACTIVE"

    # 患者角色检索应隔离排除
    patient_resp = client.get(
        "/api/ai/v1/knowledge/search",
        params={"q": "二甲双胍", "disease_code": "T2DM", "caller_role": "PATIENT"},
    )
    assert patient_resp.status_code == 200
    assert len(patient_resp.json()["hits"]) == 0

    # 医生角色检索应正常返回
    doctor_resp = client.get(
        "/api/ai/v1/knowledge/search",
        params={"q": "二甲双胍", "disease_code": "T2DM", "caller_role": "DOCTOR"},
    )
    assert doctor_resp.status_code == 200
    assert len(doctor_resp.json()["hits"]) == 1

    # top_k <= 0 校验失败返回 HTTP 422
    invalid_top_k_resp = client.get(
        "/api/ai/v1/knowledge/search",
        params={"q": "二甲双胍", "disease_code": "T2DM", "caller_role": "DOCTOR", "top_k": 0},
    )
    assert invalid_top_k_resp.status_code == 422


def test_upload_unsupported_file_and_validation(test_setup):
    """测试上传非法格式及参数校验失败时返回 HTTP 400。"""
    client, _ = test_setup

    # 不支持的文件格式
    bad_file_resp = client.post(
        "/api/ai/v1/knowledge/upload",
        data={"disease_code": "T2DM", "doc_type": "GUIDELINE", "authority_tier": "1", "audience_scope": "BOTH"},
        files={"file": ("guide.unsupported_ext", b"invalid data", "application/octet-stream")},
    )
    assert bad_file_resp.status_code == 400
    assert "Unsupported" in bad_file_resp.json()["detail"] or "format" in bad_file_resp.json()["detail"].lower()

    # 非法 authority_tier (只能为 1..3)
    bad_tier_resp = client.post(
        "/api/ai/v1/knowledge/upload",
        data={"disease_code": "T2DM", "doc_type": "GUIDELINE", "authority_tier": "5", "audience_scope": "BOTH"},
        files={"file": ("guide.md", b"# Title", "text/markdown")},
    )
    assert bad_tier_resp.status_code == 400

    # 非法 audience_scope
    bad_scope_resp = client.post(
        "/api/ai/v1/knowledge/upload",
        data={"disease_code": "T2DM", "doc_type": "GUIDELINE", "authority_tier": "1", "audience_scope": "PUBLIC_ALL"},
        files={"file": ("guide.md", b"# Title", "text/markdown")},
    )
    assert bad_scope_resp.status_code == 400


def test_import_url_endpoint(test_setup):
    """测试 URL 导入知识条目及参数异常校验。"""
    client, _ = test_setup

    # 正常导入
    resp = client.post(
        "/api/ai/v1/knowledge/import-url",
        json={"url": "https://example.org/guidelines/t2dm.html", "disease_code": "T2DM", "authority_tier": 1, "audience_scope": "BOTH"},
    )
    assert resp.status_code == 200
    assert resp.json()["status"] == "ACTIVE"

    # 非法 URL scheme 触发 400
    bad_url_resp = client.post(
        "/api/ai/v1/knowledge/import-url",
        json={"url": "ftp://malicious.org/doc.pdf", "disease_code": "T2DM", "authority_tier": 1, "audience_scope": "BOTH"},
    )
    assert bad_url_resp.status_code == 400


def test_subscription_and_sync_job_lifecycle(test_setup):
    """测试订阅配置创建、触发同步、幂等计数及任务失败状态跟踪。"""
    client, SessionFactory = test_setup

    # 非法 connector_type 校验失败返回 HTTP 422
    bad_type_resp = client.post(
        "/api/ai/v1/knowledge/subscriptions",
        json={
            "disease_code": "T2DM",
            "connector_type": "INVALID_CONNECTOR",
            "query_or_url": "metformin diabetes",
        },
    )
    assert bad_type_resp.status_code == 422

    sub_resp = client.post(
        "/api/ai/v1/knowledge/subscriptions",
        json={
            "disease_code": "T2DM",
            "connector_type": "PUBMED",
            "query_or_url": "metformin diabetes",
            "cron_expr": "0 2 * * 1",
            "max_items": 5,
        },
    )
    assert sub_resp.status_code == 200
    sub_id = sub_resp.json()["id"]

    # 配置 Mock 连接器返回 2 条不同文献
    mock_items = [
        FetchedKnowledgeItem(
            title="文献A: 二甲双胍长期随访",
            raw_content="二甲双胍治疗糖尿病长期安全有效。",
            source_type="PUBMED",
            doc_type="LITERATURE",
            authority_tier=2,
            evidence_level="A",
            publish_year=2025,
            pmid="10001",
        ),
        FetchedKnowledgeItem(
            title="文献B: SGLT2抑制剂对比",
            raw_content="SGLT2抑制剂显著降低心血管事件发生率。",
            source_type="PUBMED",
            doc_type="LITERATURE",
            authority_tier=2,
            evidence_level="A",
            publish_year=2026,
            pmid="10002",
        ),
    ]
    app.dependency_overrides[get_connector_factory] = lambda: FakeConnectorFactory(mock_items)

    # 首次触发同步：应抓取 2 条，且新增入库 2 条
    sync_resp = client.post(f"/api/ai/v1/knowledge/subscriptions/{sub_id}/sync")
    assert sync_resp.status_code == 200
    sync_data = sync_resp.json()
    assert sync_data["status"] == "COMPLETED"
    assert sync_data["fetched"] == 2

    with SessionFactory() as db:
        job = db.get(SyncJobRun, sync_data["job_id"])
        assert job.status == "COMPLETED"
        assert job.fetched_count == 2
        assert job.ingested_count == 2

    # 二次触发同步（相同数据）：fetched 为 2，但 ingested 应当为 0（幂等去重）
    sync_resp2 = client.post(f"/api/ai/v1/knowledge/subscriptions/{sub_id}/sync")
    assert sync_resp2.status_code == 200
    sync_data2 = sync_resp2.json()
    with SessionFactory() as db:
        job2 = db.get(SyncJobRun, sync_data2["job_id"])
        assert job2.status == "COMPLETED"
        assert job2.fetched_count == 2
        assert job2.ingested_count == 0

    # 触发同步失败场景：外部接口抛出异常
    app.dependency_overrides[get_connector_factory] = lambda: FakeConnectorFactory(fail=True)
    fail_resp = client.post(f"/api/ai/v1/knowledge/subscriptions/{sub_id}/sync")
    assert fail_resp.status_code == 500

    with SessionFactory() as db:
        failed_jobs = db.scalars(
            select(SyncJobRun).where(SyncJobRun.subscription_id == sub_id, SyncJobRun.status == "FAILED")
        ).all()
        assert len(failed_jobs) == 1
        assert "timeout" in failed_jobs[0].error_message.lower()

    # 订阅不存在返回 404
    not_found_resp = client.post("/api/ai/v1/knowledge/subscriptions/99999/sync")
    assert not_found_resp.status_code == 404

    # 不支持的连接器类型返回 400
    with SessionFactory() as db:
        bad_sub = SyncSubscription(
            disease_code="T2DM",
            connector_type="UNSUPPORTED_CONNECTOR",
            query_or_url="test",
        )
        db.add(bad_sub)
        db.commit()
        bad_sub_id = bad_sub.id

    bad_sub_resp = client.post(f"/api/ai/v1/knowledge/subscriptions/{bad_sub_id}/sync")
    assert bad_sub_resp.status_code == 400


def test_pending_curation_and_approve(test_setup):
    """测试待审核文档列表查询与人工复核通过。"""
    client, SessionFactory = test_setup

    # 模拟大模型判定为 NEEDS_REVIEW
    app.dependency_overrides[get_curation_client] = lambda: FakeRouterCurator(triage_decision="NEEDS_REVIEW")

    upload_resp = client.post(
        "/api/ai/v1/knowledge/upload",
        data={"disease_code": "T2DM", "doc_type": "GUIDELINE", "authority_tier": "1", "audience_scope": "DOCTOR_ONLY"},
        files={"file": ("trial_report.md", "# 前沿研究\n某新型双受体激动剂降糖疗效报告。".encode("utf-8"), "text/markdown")},
    )
    assert upload_resp.status_code == 200
    assert upload_resp.json()["status"] == "PENDING_REVIEW"
    doc_id = upload_resp.json()["id"]

    # 查询待审核列表
    pending_resp = client.get("/api/ai/v1/knowledge/curation/pending")
    assert pending_resp.status_code == 200
    pending_list = pending_resp.json()
    assert any(d["id"] == doc_id for d in pending_list)

    # 人工审核批准通过
    approve_resp = client.post(f"/api/ai/v1/knowledge/curation/{doc_id}/approve")
    assert approve_resp.status_code == 200
    assert approve_resp.json()["status"] == "ACTIVE"

    with SessionFactory() as db:
        doc = db.get(KnowledgeDocument, doc_id)
        assert doc.status == "ACTIVE"
        assert len(doc.chunks) > 0

    # 再次查询待审核列表，已被移除
    pending_resp2 = client.get("/api/ai/v1/knowledge/curation/pending")
    assert not any(d["id"] == doc_id for d in pending_resp2.json())

    # 重复审批已激活文档（非 PENDING_REVIEW 状态）应返回 HTTP 400
    repeat_approve_resp = client.post(f"/api/ai/v1/knowledge/curation/{doc_id}/approve")
    assert repeat_approve_resp.status_code == 400
    assert "PENDING_REVIEW" in repeat_approve_resp.json()["detail"]

    # 批准不存在文档返回 404
    assert client.post("/api/ai/v1/knowledge/curation/99999/approve").status_code == 404


def test_conflict_resolve_and_frontier_alert_protection(test_setup):
    """测试知识冲突处理及 FRONTIER_ALERT 防越级保护。"""
    client, SessionFactory = test_setup

    # 手工在数据库中预置两篇文档和两个冲突
    with SessionFactory() as db:
        tier1_doc = KnowledgeDocument(
            disease_code="T2DM",
            title="权威指南2025",
            doc_type="GUIDELINE",
            authority_tier=1,
            content_hash="h_tier1",
            raw_content="权威指南内容",
            status="ACTIVE",
        )
        tier1_new_doc = KnowledgeDocument(
            disease_code="T2DM",
            title="权威指南2026更新版",
            doc_type="GUIDELINE",
            authority_tier=1,
            content_hash="h_tier1_new",
            raw_content="权威指南更新版内容",
            status="ACTIVE",
        )
        tier2_doc = KnowledgeDocument(
            disease_code="T2DM",
            title="前沿RCT论文",
            doc_type="LITERATURE",
            authority_tier=2,
            content_hash="h_tier2",
            raw_content="前沿RCT文献",
            status="ACTIVE",
        )
        db.add_all([tier1_doc, tier1_new_doc, tier2_doc])
        db.flush()

        # 冲突 1: SUPERSEDE_CANDIDATE (同为 Tier 1)
        c1 = KnowledgeConflict(
            disease_code="T2DM",
            new_document_id=tier1_new_doc.id,
            existing_document_id=tier1_doc.id,
            conflict_type="SUPERSEDE_CANDIDATE",
            summary="新版指南更新控制目标",
            resolution_status="PENDING",
        )
        # 冲突 2: FRONTIER_ALERT (Tier 2 文献对比 Tier 1 指南)
        c2 = KnowledgeConflict(
            disease_code="T2DM",
            new_document_id=tier2_doc.id,
            existing_document_id=tier1_doc.id,
            conflict_type="FRONTIER_ALERT",
            summary="单中心研究对常规疗效提出质疑",
            resolution_status="PENDING",
        )
        db.add_all([c1, c2])
        db.commit()
        c1_id, c2_id = c1.id, c2.id
        tier1_doc_id = tier1_doc.id

    # 查询未解决冲突列表
    conflicts_resp = client.get("/api/ai/v1/knowledge/conflicts")
    assert conflicts_resp.status_code == 200
    assert len(conflicts_resp.json()) == 2

    # 尝试将 FRONTIER_ALERT 冲突执行 CONFIRM_SUPERSEDE -> 必须被拒绝返回 HTTP 400
    frontier_supersede_resp = client.post(
        f"/api/ai/v1/knowledge/conflicts/{c2_id}/resolve",
        json={"action": "CONFIRM_SUPERSEDE"},
    )
    assert frontier_supersede_resp.status_code == 400
    assert "FRONTIER_ALERT" in frontier_supersede_resp.json()["detail"]

    # 对 SUPERSEDE_CANDIDATE 执行 CONFIRM_SUPERSEDE -> 成功，原有指南被标记为 SUPERSEDED
    supersede_resp = client.post(
        f"/api/ai/v1/knowledge/conflicts/{c1_id}/resolve",
        json={"action": "CONFIRM_SUPERSEDE"},
    )
    assert supersede_resp.status_code == 200
    assert supersede_resp.json()["resolution_status"] == "RESOLVED"

    with SessionFactory() as db:
        old_doc = db.get(KnowledgeDocument, tier1_doc_id)
        assert old_doc.status == "SUPERSEDED"
        c1_db = db.get(KnowledgeConflict, c1_id)
        assert c1_db.resolution_status == "RESOLVED"

    # 对 FRONTIER_ALERT 执行 DISMISS -> 成功解除，状态为 DISMISSED
    dismiss_resp = client.post(
        f"/api/ai/v1/knowledge/conflicts/{c2_id}/resolve",
        json={"action": "DISMISS"},
    )
    assert dismiss_resp.status_code == 200
    assert dismiss_resp.json()["resolution_status"] == "DISMISSED"

    with SessionFactory() as db:
        c2_db = db.get(KnowledgeConflict, c2_id)
        assert c2_db.resolution_status == "DISMISSED"

    # 再次查询待解决冲突，均已解决
    conflicts_resp2 = client.get("/api/ai/v1/knowledge/conflicts")
    assert len(conflicts_resp2.json()) == 0

    # 不存在的冲突返回 404
    assert client.post("/api/ai/v1/knowledge/conflicts/99999/resolve", json={"action": "DISMISS"}).status_code == 404


def test_sync_job_db_failure_rolls_back_and_persists_failed_status(test_setup):
    """测试同步入库流程中数据库或审查管道抛出异常时，回滚并可靠持久化 FAILED 状态。"""
    client, SessionFactory = test_setup

    sub_resp = client.post(
        "/api/ai/v1/knowledge/subscriptions",
        json={"disease_code": "T2DM", "connector_type": "PUBMED", "query_or_url": "test", "max_items": 1},
    )
    assert sub_resp.status_code == 200
    sub_id = sub_resp.json()["id"]

    mock_items = [
        FetchedKnowledgeItem(
            title="异常测试文献",
            raw_content="内容片段",
            source_type="PUBMED",
            doc_type="LITERATURE",
            authority_tier=2,
            evidence_level="A",
            publish_year=2026,
            pmid="99999",
        )
    ]
    app.dependency_overrides[get_connector_factory] = lambda: FakeConnectorFactory(mock_items)

    class CrashingCurator:
        def curate(self, item, disease_code, existing_excerpts):
            raise RuntimeError("Database transaction or model inference failed unexpectedly")

    app.dependency_overrides[get_curation_client] = lambda: CrashingCurator()

    resp = client.post(f"/api/ai/v1/knowledge/subscriptions/{sub_id}/sync")
    assert resp.status_code == 500

    with SessionFactory() as db:
        failed_jobs = db.scalars(
            select(SyncJobRun).where(SyncJobRun.subscription_id == sub_id, SyncJobRun.status == "FAILED")
        ).all()
        assert len(failed_jobs) == 1
        assert "Database transaction or model inference failed" in failed_jobs[0].error_message

