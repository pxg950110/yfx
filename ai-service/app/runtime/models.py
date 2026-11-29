"""Agent 运行时数据模型定义，包含会话、单次执行 Run 及流式事件轨迹表。"""

from datetime import datetime
from sqlalchemy import DateTime, ForeignKey, Index, Integer, String, Text
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db import Base


class AgentSession(Base):
    """Agent 对话会话表，维护用户/角色与专病代理之间的上下文会话。"""
    __tablename__ = "agent_session"
    __table_args__ = {"schema": "agent"}

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    actor_role: Mapped[str] = mapped_column(String(32), nullable=False)
    actor_id: Mapped[str] = mapped_column(String(64), nullable=False)
    disease_code: Mapped[str] = mapped_column(String(32), nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime, nullable=False, default=datetime.utcnow)


class AgentRun(Base):
    """Agent 单次执行 Run 状态机表，支持交互/后台优先级排队与执行跟踪。"""
    __tablename__ = "agent_run"
    __table_args__ = (
        Index("ix_agent_run_queue", "status", "priority", "id"),
        {"schema": "agent"},
    )

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    session_id: Mapped[int | None] = mapped_column(ForeignKey("agent.agent_session.id", ondelete="SET NULL"), nullable=True)
    role_profile: Mapped[str] = mapped_column(String(32), nullable=False, index=True)
    disease_code: Mapped[str] = mapped_column(String(32), nullable=False)
    priority: Mapped[str] = mapped_column(String(16), nullable=False, default="interactive", index=True)
    status: Mapped[str] = mapped_column(String(24), nullable=False, default="ENQUEUED", index=True)
    prompt: Mapped[str] = mapped_column(Text, nullable=False)
    context_json: Mapped[str] = mapped_column(Text, nullable=False, default="{}")
    worker_id: Mapped[str | None] = mapped_column(String(64), nullable=True)
    final_output: Mapped[str | None] = mapped_column(Text, nullable=True)
    error_message: Mapped[str | None] = mapped_column(Text, nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, nullable=False, default=datetime.utcnow)
    finished_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)

    events: Mapped[list["AgentRunEvent"]] = relationship(
        back_populates="run",
        cascade="all, delete-orphan",
        order_by="AgentRunEvent.id",
    )


class AgentRunEvent(Base):
    """Agent Run 流式执行轨迹事件表，记录思考过程、工具调用与流式响应。"""
    __tablename__ = "agent_run_event"
    __table_args__ = {"schema": "agent"}

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    run_id: Mapped[int] = mapped_column(ForeignKey("agent.agent_run.id", ondelete="CASCADE"), nullable=False, index=True)
    event_type: Mapped[str] = mapped_column(String(32), nullable=False)
    payload_json: Mapped[str] = mapped_column(Text, nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime, nullable=False, default=datetime.utcnow)

    run: Mapped["AgentRun"] = relationship(back_populates="events")
