"""add agent schema

Revision ID: 0002
Revises: 0001
Create Date: 2026-11-29
"""
from alembic import op
import sqlalchemy as sa

revision = "0002"
down_revision = "0001"
branch_labels = None
depends_on = None


def upgrade() -> None:
    """升级数据库结构，创建 agent schema 与会话、任务及事件表。"""
    op.execute("CREATE SCHEMA IF NOT EXISTS agent")
    op.create_table(
        "agent_session",
        sa.Column("id", sa.Integer(), primary_key=True),
        sa.Column("actor_role", sa.String(32), nullable=False),
        sa.Column("actor_id", sa.String(64), nullable=False),
        sa.Column("disease_code", sa.String(32), nullable=False),
        sa.Column("created_at", sa.DateTime(), nullable=False),
        schema="agent",
    )
    op.create_table(
        "agent_run",
        sa.Column("id", sa.Integer(), primary_key=True),
        sa.Column("session_id", sa.Integer(), sa.ForeignKey("agent.agent_session.id", ondelete="SET NULL"), nullable=True),
        sa.Column("role_profile", sa.String(32), nullable=False, index=True),
        sa.Column("disease_code", sa.String(32), nullable=False),
        sa.Column("priority", sa.String(16), nullable=False, index=True),
        sa.Column("status", sa.String(24), nullable=False, index=True),
        sa.Column("prompt", sa.Text(), nullable=False),
        sa.Column("context_json", sa.Text(), nullable=False),
        sa.Column("worker_id", sa.String(64), nullable=True),
        sa.Column("final_output", sa.Text(), nullable=True),
        sa.Column("error_message", sa.Text(), nullable=True),
        sa.Column("created_at", sa.DateTime(), nullable=False),
        sa.Column("finished_at", sa.DateTime(), nullable=True),
        schema="agent",
    )
    op.create_table(
        "agent_run_event",
        sa.Column("id", sa.Integer(), primary_key=True),
        sa.Column("run_id", sa.Integer(), sa.ForeignKey("agent.agent_run.id", ondelete="CASCADE"), nullable=False, index=True),
        sa.Column("event_type", sa.String(32), nullable=False),
        sa.Column("payload_json", sa.Text(), nullable=False),
        sa.Column("created_at", sa.DateTime(), nullable=False),
        schema="agent",
    )
    op.create_index(
        "ix_agent_run_queue",
        "agent_run",
        ["status", "priority", "id"],
        schema="agent",
    )


def downgrade() -> None:
    """回滚 agent schema 相关表结构。"""
    op.drop_index("ix_agent_run_queue", table_name="agent_run", schema="agent")
    for tbl in ["agent_run_event", "agent_run", "agent_session"]:
        op.drop_table(tbl, schema="agent")
