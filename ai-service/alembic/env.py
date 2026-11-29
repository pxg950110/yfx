"""Alembic 数据库迁移环境配置。"""

import os
import sys
from pathlib import Path

# 将项目根目录加入 sys.path，保证 alembic 命令可正常导入 app 模块
project_root = str(Path(__file__).resolve().parent.parent)
if project_root not in sys.path:
    sys.path.insert(0, project_root)

from alembic import context
from sqlalchemy import engine_from_config, pool
from app.config import settings
from app.db import Base
import app.knowledge.models  # noqa: F401
import app.runtime.models  # noqa: F401

config = context.config
target_metadata = Base.metadata


def get_database_url() -> str:
    """动态获取数据库连接串，支持环境变量 YFX_AI_DATABASE_URL 与应用设置覆盖。"""
    env_url = os.environ.get("YFX_AI_DATABASE_URL")
    if env_url:
        return env_url
    if settings.database_url and not settings.database_url.startswith("sqlite"):
        return settings.database_url
    return config.get_main_option("sqlalchemy.url") or settings.database_url


# 同步更新 config 主项
dynamic_url = get_database_url()
if dynamic_url:
    config.set_main_option("sqlalchemy.url", dynamic_url)


def run_migrations_offline() -> None:
    """以离线模式运行数据库迁移。"""
    url = get_database_url()
    context.configure(url=url, target_metadata=target_metadata, literal_binds=True, include_schemas=True)
    with context.begin_transaction():
        context.run_migrations()


def run_migrations_online() -> None:
    """以在线模式连接数据库运行迁移。"""
    configuration = config.get_section(config.config_ini_section, {})
    configuration["sqlalchemy.url"] = get_database_url()
    connectable = engine_from_config(configuration, prefix="sqlalchemy.", poolclass=pool.NullPool)
    with connectable.connect() as connection:
        context.configure(connection=connection, target_metadata=target_metadata, include_schemas=True, version_table_schema="knowledge")
        with context.begin_transaction():
            context.run_migrations()


if context.is_offline_mode():
    run_migrations_offline()
else:
    run_migrations_online()
