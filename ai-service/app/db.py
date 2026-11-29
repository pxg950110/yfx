"""数据库引擎与会话生命周期管理模块。"""

from collections.abc import Generator
from sqlalchemy import create_engine, event
from sqlalchemy.engine import Engine
from sqlalchemy.orm import DeclarativeBase, Session, sessionmaker

from app.config import settings


class Base(DeclarativeBase):
    """SQLAlchemy 声明式基类。"""
    pass


def build_engine(database_url: str | None = None) -> Engine:
    """构建 SQLAlchemy 数据库引擎，支持 PostgreSQL 与 SQLite 测试隔离。"""
    url = database_url or settings.database_url
    is_sqlite = url.startswith("sqlite")
    connect_args = {"check_same_thread": False} if is_sqlite else {}
    engine = create_engine(url, connect_args=connect_args, future=True)
    if is_sqlite:
        engine = engine.execution_options(schema_translate_map={"knowledge": None, "agent": None})

        @event.listens_for(engine, "connect")
        def _fk_pragma(dbapi_conn, _record):
            dbapi_conn.execute("PRAGMA foreign_keys=ON")
    return engine


def init_sqlite_schema(engine: Engine) -> None:
    """在 SQLite 测试库中初始化 knowledge 等领域表结构。"""
    import app.knowledge.models  # noqa: F401
    import app.runtime.models  # noqa: F401
    if engine.dialect.name == "sqlite":
        engine = engine.execution_options(schema_translate_map={"knowledge": None, "agent": None})
    Base.metadata.create_all(bind=engine)


def create_session_factory(engine: Engine) -> sessionmaker[Session]:
    """根据给定的数据库引擎创建 sessionmaker 工厂。"""
    if engine.dialect.name == "sqlite":
        engine = engine.execution_options(schema_translate_map={"knowledge": None, "agent": None})
    return sessionmaker(bind=engine, autoflush=False, autocommit=False, expire_on_commit=False)


_default_engine = build_engine()
SessionLocal = create_session_factory(_default_engine)


def get_db() -> Generator[Session, None, None]:
    """FastAPI 数据库会话依赖生成器。"""
    db = SessionLocal()
    try:
        yield db
    finally:
        db.close()
