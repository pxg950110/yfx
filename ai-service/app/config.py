"""AI 服务配置管理模块。"""

from pydantic_settings import BaseSettings


class Settings(BaseSettings):
    """AI 服务运行时环境变量与配置项。"""

    database_url: str = "sqlite:///./yfx_ai_dev.db"
    core_service_url: str = "http://localhost:8081"
    internal_service_token: str = "dev-internal-token-change-me"
    anthropic_model_primary: str = "claude-opus-5-5"
    anthropic_model_fast: str = "claude-haiku-5-5"
    embedding_model_id: str = "local-hash-384"
    embedding_dim: int = 384
    watch_folder_dir: str = "./watch_inbox"
    ncbi_api_key: str | None = None
    enable_background_worker: bool = True
    worker_poll_interval_sec: float = 0.5

    model_config = {"env_prefix": "YFX_AI_"}


settings = Settings()
