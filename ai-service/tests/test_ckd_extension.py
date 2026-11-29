"""CKD (慢性肾病) 零代码扩展、技能挂载、知识库隔离与 KDIGO 分期测试模块。"""

import importlib.util
import json
from pathlib import Path
import subprocess
import sys
import pytest
from sqlalchemy import create_engine

from app.db import create_session_factory, init_sqlite_schema
from app.knowledge.embeddings import LocalHashEmbeddingProvider
from app.knowledge.models import KnowledgeChunk, KnowledgeDocument
from app.knowledge.retriever import HybridRetriever
from app.runtime.queue import RunQueueService
from app.runtime.worker import DISEASE_SKILL_MAP, ROLE_SKILL_MAP, RuntimeWorker

REPO_ROOT = Path(__file__).resolve().parents[2]


class CaptureExecutor:
    """捕获并验证传入工作空间和提示词的流式执行器仿真实体。"""

    def __init__(self) -> None:
        self.seen_workspace: Path | None = None
        self.captured_prompt: str | None = None

    def execute(
        self,
        prompt: str,
        workspace_dir: Path,
        mcp_config_path: Path,
        max_turns: int = 8,
        max_budget_usd: float = 1.0,
    ):
        self.captured_prompt = prompt
        self.seen_workspace = workspace_dir
        assert (workspace_dir / "SKILL.md").exists()
        assert mcp_config_path.exists()
        yield json.dumps({"type": "result", "result": "CKD Copilot finished successfully"})


def _load_module(rel_path: str):
    spec = importlib.util.spec_from_file_location("mod", REPO_ROOT / rel_path)
    if spec is None or spec.loader is None:
        raise ImportError(f"Cannot load module from {rel_path}")
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def test_ckd_zero_code_worker_mounts_convention_skill(tmp_path):
    """验证 RuntimeWorker 通过约定自动挂载 skills/disease-ckd/SKILL.md，且 DISEASE_SKILL_MAP 无需硬编码 CKD。"""
    # 核心证明：DISEASE_SKILL_MAP 必须不包含 CKD，证明无需修改代码即可接入新病种
    assert "CKD" not in DISEASE_SKILL_MAP

    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    with Session() as db:
        q = RunQueueService()
        run = q.enqueue_run(
            db,
            role_profile="DOCTOR_COPILOT",
            disease_code="CKD",
            prompt="患者eGFR=24，评估分期与干预方案",
            context={"actor_id": "DOC-CKD-01"},
        )

        executor = CaptureExecutor()
        worker = RuntimeWorker(
            skills_dir=REPO_ROOT / "skills",
            work_root=tmp_path / "runs",
            executor=executor,
        )

        completed = worker.process_next_run(db, worker_id="worker-ckd")
        assert completed is not None
        assert completed.status == "COMPLETED"
        assert completed.final_output == "CKD Copilot finished successfully"
        assert executor.captured_prompt is not None
        assert "disease-ckd" in executor.captured_prompt or "慢性肾" in executor.captured_prompt


def test_hybrid_retriever_isolates_ckd_knowledge_from_metabolic_diseases():
    """验证 HybridRetriever 严格按照 disease_code 隔离 CKD 与 T2DM/HTN 知识，绝无跨病种污染。"""
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)
    embedder = LocalHashEmbeddingProvider()

    with Session() as db:
        doc_ckd = KnowledgeDocument(
            disease_code="CKD",
            title="KDIGO 慢性肾脏病评估与管理临床实践指南",
            doc_type="GUIDELINE",
            authority_tier=1,
            evidence_level="A",
            publish_year=2024,
            audience_scope="DOCTOR_ONLY",
            status="ACTIVE",
            source_type="UPLOAD",
            content_hash="hash_ckd_1",
            raw_content="CKD G4期定义为eGFR 15-29 mL/min/1.73m2，需制定肾脏替代治疗准备。",
        )
        doc_t2dm = KnowledgeDocument(
            disease_code="T2DM",
            title="中国2型糖尿病防治指南2024版",
            doc_type="GUIDELINE",
            authority_tier=1,
            evidence_level="A",
            publish_year=2024,
            audience_scope="DOCTOR_ONLY",
            status="ACTIVE",
            source_type="UPLOAD",
            content_hash="hash_t2dm_1",
            raw_content="二甲双胍为T2DM控制基础用药，肾功能受损时须减量或停用。",
        )
        doc_htn = KnowledgeDocument(
            disease_code="HTN",
            title="国家基层高血压防治管理指南",
            doc_type="GUIDELINE",
            authority_tier=1,
            evidence_level="A",
            publish_year=2024,
            audience_scope="DOCTOR_ONLY",
            status="ACTIVE",
            source_type="UPLOAD",
            content_hash="hash_htn_1",
            raw_content="高血压合并肾病优选ACEI或ARB降压治疗，需监测肌酐与血钾。",
        )
        db.add_all([doc_ckd, doc_t2dm, doc_htn])
        db.flush()

        for d, txt in [
            (doc_ckd, "eGFR 15-29 为 KDIGO G4期 重度肾功能损害 准备透析通路"),
            (doc_t2dm, "糖尿病患者控制糖化血红蛋白目标在7.0%以下 二甲双胍一线用药"),
            (doc_htn, "原发性高血压诊断标准为收缩压大于140或舒张压大于90"),
        ]:
            vec = embedder.embed(txt)
            db.add(
                KnowledgeChunk(
                    document_id=d.id,
                    chunk_index=0,
                    section_path=d.title,
                    content=txt,
                    embedding_model_id=embedder.model_id,
                    embedding_dim=embedder.dim,
                    embedding_json=json.dumps(vec),
                )
            )
        db.commit()

        retriever = HybridRetriever(embedder)

        # 检索 CKD: 只应命中 CKD 文档，不能包含 T2DM 或 HTN
        ckd_hits = retriever.search(db, "eGFR KDIGO 分期透析", disease_code="CKD", caller_role="DOCTOR", top_k=5)
        assert len(ckd_hits) == 1
        assert ckd_hits[0].document_id == doc_ckd.id
        assert "CKD" in ckd_hits[0].title or "KDIGO" in ckd_hits[0].title

        # 检索 T2DM: 绝不包含 CKD 文档
        t2dm_hits = retriever.search(db, "eGFR 肾功能", disease_code="T2DM", caller_role="DOCTOR", top_k=5)
        assert all(h.document_id != doc_ckd.id for h in t2dm_hits)


def test_calc_egfr_stage_kdigo_deterministic_staging():
    """验证 calc_egfr_stage.py 对 KDIGO G1–G5 分期的确定性计算及 egfr=24.0 输出 G4。"""
    script_rel_path = "skills/disease-ckd/scripts/calc_egfr_stage.py"
    ckd_mod = _load_module(script_rel_path)

    # 1. 验证 egfr=24.0 返回 G4 期重度降低，且标记危急 (is_critical=True)
    res_24 = ckd_mod.compute_egfr_stage(24.0)
    assert res_24["stage"] == "G4"
    assert res_24["is_critical"] is True
    assert "重度" in res_24["description"]

    # 2. 验证 KDIGO G1–G5 全阶梯分期覆盖
    assert ckd_mod.compute_egfr_stage(105.0)["stage"] == "G1"
    assert ckd_mod.compute_egfr_stage(75.0)["stage"] == "G2"
    assert ckd_mod.compute_egfr_stage(52.0)["stage"] == "G3a"
    assert ckd_mod.compute_egfr_stage(38.0)["stage"] == "G3b"
    assert ckd_mod.compute_egfr_stage(24.0)["stage"] == "G4"
    assert ckd_mod.compute_egfr_stage(10.0)["stage"] == "G5"

    # 3. 验证空输入防御性与文档字符串存在
    empty_res = ckd_mod.compute_egfr_stage(None)
    assert empty_res["stage"] is None
    assert empty_res["is_critical"] is False
    assert ckd_mod.compute_egfr_stage.__doc__ is not None
    json.dumps(empty_res, allow_nan=False)

    # 4. 验证 CLI 命令行子进程调用与严格 JSON 输出 (allow_nan=False)
    script_abs = REPO_ROOT / script_rel_path
    proc = subprocess.run(
        [sys.executable, str(script_abs), "24.0"],
        capture_output=True,
        text=True,
        check=True,
    )
    cli_out = json.loads(proc.stdout)
    assert cli_out["stage"] == "G4"
    assert cli_out["is_critical"] is True


def test_worker_path_traversal_disease_code_falls_back_safely(tmp_path):
    """验证传入路径穿越 disease_code (如 '../../etc') 时安全降级为 disease-t2dm，绝不越界读取 skills_dir 外部目录。"""
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    with Session() as db:
        q = RunQueueService()
        run = q.enqueue_run(
            db,
            role_profile="DOCTOR_COPILOT",
            disease_code="../../etc",
            prompt="测试路径穿越病种代码",
            context={"actor_id": "DOC-SEC-01"},
        )

        executor = CaptureExecutor()
        worker = RuntimeWorker(
            skills_dir=REPO_ROOT / "skills",
            work_root=tmp_path / "runs",
            executor=executor,
        )

        completed = worker.process_next_run(db, worker_id="worker-sec")
        assert completed is not None
        assert completed.status == "COMPLETED"
        assert executor.captured_prompt is not None
        assert "disease-t2dm" in executor.captured_prompt or "2型糖尿病" in executor.captured_prompt

