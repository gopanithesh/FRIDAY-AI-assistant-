import os
from pydantic import model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict

class Settings(BaseSettings):
    PROJECT_NAME: str = "FRIDAY"
    API_V1_STR: str = "/api/v1"
    
    # Environment & Host
    ENVIRONMENT: str = os.getenv("ENVIRONMENT", "development")
    HOST: str = "0.0.0.0"
    PORT: int = 8000
    
    # Security: In production/staging, SECRET_KEY must be provided via environment variable
    SECRET_KEY: str = os.getenv("SECRET_KEY", "dev_secret_key_change_in_production_only")
    ALGORITHM: str = "HS256"
    ACCESS_TOKEN_EXPIRE_MINUTES: int = 60 * 24 * 7  # 7 days
    REFRESH_TOKEN_EXPIRE_DAYS: int = 30
    
    # Database: Supports SQLite (aiosqlite) for local dev/testing and PostgreSQL (asyncpg) in production
    DATABASE_URL: str = os.getenv("DATABASE_URL", "sqlite+aiosqlite:///./assistant.db")
    
    # LLM Settings (Loaded exclusively from environment / .env)
    LLM_PROVIDER: str = os.getenv("LLM_PROVIDER", "nvidia")
    NVIDIA_API_KEY: str = os.getenv("NVIDIA_API_KEY", "")
    GEMINI_API_KEY: str = os.getenv("GEMINI_API_KEY", "")
    OPENAI_API_KEY: str = os.getenv("OPENAI_API_KEY", "")
    
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    @model_validator(mode="after")
    def validate_production_secrets(self) -> "Settings":
        if self.ENVIRONMENT.lower() in ("production", "staging"):
            if not self.SECRET_KEY or self.SECRET_KEY.startswith("dev_"):
                raise ValueError("SECRET_KEY must be explicitly set to a strong production secret in production/staging environments.")
            if "sqlite" in self.DATABASE_URL.lower():
                raise ValueError("Production environment must use a production database (e.g. PostgreSQL), not SQLite.")
        return self

settings = Settings()
