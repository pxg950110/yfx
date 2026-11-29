"""Multica 风格分级任务队列与 Run 状态机管理服务。"""

from datetime import datetime
import json
from sqlalchemy import case, select, update
from sqlalchemy.orm import Session, selectinload

from app.runtime.models import AgentRun, AgentRunEvent


class RunQueueService:
    """Multica 风格分级任务队列与 Run 状态机服务，管理任务入队、抢占与状态转移。"""

    def enqueue_run(
        self,
        db: Session,
        role_profile: str,
        disease_code: str,
        prompt: str,
        priority: str = "interactive",
        context: dict | None = None,
        session_id: int | None = None,
    ) -> AgentRun:
        """创建并入队新的 Agent 执行任务。

        Args:
            db: 数据库会话。
            role_profile: 代理角色画像（如 PATIENT_COMPANION, CURATOR）。
            disease_code: 专病代码（如 T2DM）。
            prompt: 任务提示词或用户提问。
            priority: 任务优先级（interactive: 前台交互优先；background: 后台异步）。
            context: 任务上下文字典。
            session_id: 关联的对话会话 ID（可选）。

        Returns:
            创建完成的 AgentRun 实例。

        Raises:
            ValueError: 当 priority 不是 interactive 或 background 时抛出。
        """
        if priority not in {"interactive", "background"}:
            raise ValueError(f"Unsupported priority: {priority}")
        run = AgentRun(
            session_id=session_id,
            role_profile=role_profile,
            disease_code=disease_code,
            priority=priority,
            status="ENQUEUED",
            prompt=prompt,
            context_json=json.dumps(context or {}, ensure_ascii=False),
        )
        db.add(run)
        db.commit()
        db.refresh(run)
        return run

    def claim_next_run(self, db: Session, worker_id: str) -> AgentRun | None:
        """抢占队列中下一个待执行的 Run，前台交互任务优先于后台批处理。

        对 PostgreSQL 采用 with_for_update(skip_locked=True) 避免行级锁竞争与重复抢占；
        SQLite 及其他方言通过原子条件更新进行并发防重兜底。

        Args:
            db: 数据库会话。
            worker_id: 抢占任务的执行 Worker 标识。

        Returns:
            抢占成功的 AgentRun 实例，队列为空或无可用任务时返回 None。
        """
        bind = getattr(db, "bind", None) or (db.get_bind() if hasattr(db, "get_bind") else None)
        is_postgres = bool(bind and getattr(bind, "dialect", None) and bind.dialect.name == "postgresql")
        prio_order = case((AgentRun.priority == "interactive", 0), else_=1)
        stmt = (
            select(AgentRun)
            .where(AgentRun.status == "ENQUEUED")
            .order_by(prio_order.asc(), AgentRun.id.asc())
            .limit(1)
        )
        if is_postgres:
            stmt = stmt.with_for_update(skip_locked=True)
            run = db.scalar(stmt)
            if run is None:
                return None
            run.status = "CLAIMED"
            run.worker_id = worker_id
            db.commit()
            db.refresh(run)
            return run

        # SQLite 及其他方言的回退原子条件更新
        run = db.scalar(stmt)
        if run is None:
            return None
        res = db.execute(
            update(AgentRun)
            .where(AgentRun.id == run.id, AgentRun.status == "ENQUEUED")
            .values(status="CLAIMED", worker_id=worker_id)
        )
        if res.rowcount == 0:
            db.rollback()
            return self.claim_next_run(db, worker_id)
        db.commit()
        db.refresh(run)
        return run

    def mark_running(self, db: Session, run_id: int) -> AgentRun:
        """将 Run 状态标记为正在运行 (RUNNING)。

        Args:
            db: 数据库会话。
            run_id: 待流转的任务 Run ID。

        Returns:
            状态更新后的 AgentRun 实例。

        Raises:
            ValueError: 任务不存在或当前状态不允许流转至 RUNNING 时抛出。
        """
        run = db.get(AgentRun, run_id)
        if run is None:
            raise ValueError(f"Run not found: {run_id}")
        if run.status not in {"CLAIMED", "ENQUEUED"}:
            raise ValueError(f"Cannot mark run {run_id} as RUNNING from status {run.status}")
        run.status = "RUNNING"
        db.commit()
        db.refresh(run)
        return run

    def append_event(self, db: Session, run_id: int, event_type: str, payload: dict) -> AgentRunEvent:
        """向指定的 Run 追加流式执行事件（如工具调用、中间思考、文本块输出）。

        Args:
            db: 数据库会话。
            run_id: 关联的任务 Run ID。
            event_type: 事件类型（如 text, tool_call, error）。
            payload: 事件载荷字典。

        Returns:
            持久化后的 AgentRunEvent 实例。
        """
        evt = AgentRunEvent(
            run_id=run_id,
            event_type=event_type,
            payload_json=json.dumps(payload, ensure_ascii=False),
        )
        db.add(evt)
        db.commit()
        db.refresh(evt)
        return evt

    def complete_run(self, db: Session, run_id: int, final_output: str) -> AgentRun:
        """将 Run 标记为成功完成 (COMPLETED)，记录最终输出与完成时间。

        Args:
            db: 数据库会话。
            run_id: 待完成的任务 Run ID。
            final_output: 最终输出文本。

        Returns:
            状态更新后的 AgentRun 实例。

        Raises:
            ValueError: 任务不存在或当前状态不允许直接完成时抛出。
        """
        run = db.get(AgentRun, run_id)
        if run is None:
            raise ValueError(f"Run not found: {run_id}")
        if run.status not in {"RUNNING", "CLAIMED"}:
            raise ValueError(f"Cannot complete run {run_id} from status {run.status}")
        run.status = "COMPLETED"
        run.final_output = final_output
        run.finished_at = datetime.utcnow()
        db.commit()
        db.refresh(run)
        return run

    def fail_run(self, db: Session, run_id: int, error_message: str) -> AgentRun:
        """将 Run 标记为失败 (FAILED)，记录错误原因与完成时间。

        Args:
            db: 数据库会话。
            run_id: 待流转的任务 Run ID。
            error_message: 错误描述信息。

        Returns:
            状态更新后的 AgentRun 实例。

        Raises:
            ValueError: 任务不存在或任务已是 COMPLETED 时抛出。
        """
        run = db.get(AgentRun, run_id)
        if run is None:
            raise ValueError(f"Run not found: {run_id}")
        if run.status in {"COMPLETED"}:
            raise ValueError(f"Cannot fail run {run_id} that is already COMPLETED")
        run.status = "FAILED"
        run.error_message = error_message
        run.finished_at = datetime.utcnow()
        db.commit()
        db.refresh(run)
        return run

    def get_run(self, db: Session, run_id: int) -> AgentRun | None:
        """根据 ID 获取 Run 详情并预加载所有关联的执行事件。

        Args:
            db: 数据库会话。
            run_id: 任务 Run ID。

        Returns:
            加载完整事件列表的 AgentRun 实例，不存在则返回 None。
        """
        return db.scalar(
            select(AgentRun)
            .options(selectinload(AgentRun.events))
            .where(AgentRun.id == run_id)
        )
