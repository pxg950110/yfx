"""Agent 运行时分级队列与状态机测试用例。"""

import pytest
from sqlalchemy import create_engine, inspect

from app.db import create_session_factory, init_sqlite_schema
from app.runtime import AgentRun, AgentRunEvent, AgentSession, RunQueueService


def test_priority_queue_claims_interactive_before_background():
    """测试分级队列优先抢占交互式 (interactive) 任务而非后台 (background) 任务。"""
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    assert {"agent_session", "agent_run", "agent_run_event"}.issubset(set(inspect(engine).get_table_names()))
    Session = create_session_factory(engine)

    with Session() as db:
        svc = RunQueueService()
        bg_run = svc.enqueue_run(db, role_profile="CURATOR", disease_code="T2DM", prompt="audit", priority="background")
        fg_run = svc.enqueue_run(db, role_profile="PATIENT_COMPANION", disease_code="T2DM", prompt="urgent question", priority="interactive")

        claimed_first = svc.claim_next_run(db, worker_id="worker-1")
        assert claimed_first is not None
        assert claimed_first.id == fg_run.id
        assert claimed_first.status == "CLAIMED"

        claimed_second = svc.claim_next_run(db, worker_id="worker-1")
        assert claimed_second is not None
        assert claimed_second.id == bg_run.id

        svc.mark_running(db, claimed_first.id)
        svc.append_event(db, claimed_first.id, event_type="text", payload={"text": "hello"})
        svc.complete_run(db, claimed_first.id, final_output="done")
        refreshed = svc.get_run(db, claimed_first.id)
        assert refreshed.status == "COMPLETED"
        assert len(refreshed.events) == 1


def test_run_state_transitions_and_validations():
    """测试 Run 状态机状态流转约束与异常保护。"""
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    with Session() as db:
        svc = RunQueueService()
        run = svc.enqueue_run(db, role_profile="DOCTOR_ASSISTANT", disease_code="T2DM", prompt="consultation")
        assert run.status == "ENQUEUED"

        # 尝试对不存在的 run_id 进行操作应抛出 ValueError
        with pytest.raises(ValueError, match="Run not found"):
            svc.mark_running(db, 99999)
        with pytest.raises(ValueError, match="Run not found"):
            svc.complete_run(db, 99999, "output")
        with pytest.raises(ValueError, match="Run not found"):
            svc.fail_run(db, 99999, "error")

        # 非法状态流转保护：未 CLAIMED/RUNNING 状态下直接 complete 应拒绝
        with pytest.raises(ValueError, match="Cannot complete run"):
            svc.complete_run(db, run.id, "premature output")

        # 正常抢占
        claimed = svc.claim_next_run(db, worker_id="worker-test")
        assert claimed.id == run.id
        assert claimed.status == "CLAIMED"

        # 标记为 RUNNING
        running = svc.mark_running(db, run.id)
        assert running.status == "RUNNING"

        # 再次 mark_running 非 CLAIMED/ENQUEUED 状态应拒绝
        with pytest.raises(ValueError, match="Cannot mark run"):
            svc.mark_running(db, run.id)

        # 正常完成
        completed = svc.complete_run(db, run.id, final_output="success result")
        assert completed.status == "COMPLETED"
        assert completed.finished_at is not None
        assert completed.final_output == "success result"

        # 已完成状态不允许重复完成或失败
        with pytest.raises(ValueError, match="Cannot complete run"):
            svc.complete_run(db, run.id, "another output")
        with pytest.raises(ValueError, match="Cannot fail run"):
            svc.fail_run(db, run.id, "late failure")


def test_fail_run_lifecycle():
    """测试 Run 失败流转与异常信息记录。"""
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    with Session() as db:
        svc = RunQueueService()
        run = svc.enqueue_run(db, role_profile="CURATOR", disease_code="HYPERTENSION", prompt="sync batch")
        claimed = svc.claim_next_run(db, worker_id="worker-fail")
        assert claimed is not None

        svc.mark_running(db, run.id)
        failed = svc.fail_run(db, run.id, error_message="LLM API timeout")
        assert failed.status == "FAILED"
        assert failed.error_message == "LLM API timeout"
        assert failed.finished_at is not None


def test_unsupported_priority_raises_error():
    """测试传入不支持的 priority 时抛出参数异常。"""
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    with Session() as db:
        svc = RunQueueService()
        with pytest.raises(ValueError, match="Unsupported priority"):
            svc.enqueue_run(db, role_profile="TEST", disease_code="T2DM", prompt="test", priority="invalid_priority")


def test_session_and_run_cascade_and_relationships():
    """测试 AgentSession 与 AgentRun、AgentRunEvent 外键关联与级联行为。"""
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    with Session() as db:
        svc = RunQueueService()
        session = AgentSession(
            actor_role="PATIENT",
            actor_id="patient-101",
            disease_code="T2DM",
        )
        db.add(session)
        db.commit()
        db.refresh(session)

        run = svc.enqueue_run(
            db,
            role_profile="PATIENT_COMPANION",
            disease_code="T2DM",
            prompt="Hello doctor",
            session_id=session.id,
        )
        evt = svc.append_event(db, run.id, event_type="message", payload={"text": "chunk 1"})

        fetched_run = svc.get_run(db, run.id)
        assert fetched_run.session_id == session.id
        assert len(fetched_run.events) == 1
        assert fetched_run.events[0].id == evt.id

        # 删除 run 时级联删除 events
        db.delete(run)
        db.commit()
        assert db.get(AgentRunEvent, evt.id) is None


def test_alembic_migration_0002_specs():
    """验证 0002 迁移脚本内容与结构规范。"""
    from pathlib import Path
    migration_path = Path(__file__).resolve().parent.parent / "alembic" / "versions" / "0002_add_agent_schema.py"
    migration_text = migration_path.read_text(encoding="utf-8")
    assert 'op.execute("CREATE SCHEMA IF NOT EXISTS agent")' in migration_text
    assert '"agent_session"' in migration_text
    assert '"agent_run"' in migration_text
    assert '"agent_run_event"' in migration_text
    assert 'down_revision = "0001"' in migration_text

