"""Configurazione letta soltanto da variabili d'ambiente o dal file .env."""

from functools import lru_cache

from pydantic import SecretStr
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    database_url: SecretStr = SecretStr("")
    supabase_url: str = ""
    supabase_jwt_secret: SecretStr = SecretStr("")
    cors_origins: str = ""
    sentry_dsn: SecretStr = SecretStr("")
    log_level: str = "INFO"
    open_prices_url: str = "https://prices.openfoodfacts.org"
    max_body_bytes: int = 512 * 1024

    @property
    def issuer(self) -> str:
        return f"{self.supabase_url.rstrip('/')}/auth/v1" if self.supabase_url else ""

    @property
    def auth_enabled(self) -> bool:
        return bool(self.supabase_url or self.supabase_jwt_secret.get_secret_value())


@lru_cache
def get_settings() -> Settings:
    return Settings()
