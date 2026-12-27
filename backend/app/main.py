"""Applicazione FastAPI."""

from __future__ import annotations

import logging
import time
import uuid
from contextlib import asynccontextmanager

import psycopg
from fastapi import FastAPI, Request
from fastapi.middleware.cors import CORSMiddleware
from fastapi.middleware.gzip import GZipMiddleware
from fastapi.responses import JSONResponse
from psycopg_pool import PoolTimeout

from app.api import me, public
from app.auth import TokenVerifier
from app.config import Settings, get_settings
from app.db import Database
from app.observability import configure
from app.schemas import Health

log = logging.getLogger("app.http")


def create_app(settings: Settings | None = None) -> FastAPI:
    settings = settings or get_settings()
    configure(settings)
    database = Database(settings.database_url.get_secret_value())

    @asynccontextmanager
    async def lifespan(_: FastAPI):
        database.open()
        yield
        database.close()

    app = FastAPI(title="Grocery Planner API", version="0.3.0", lifespan=lifespan)
    app.state.settings, app.state.database, app.state.verifier = settings, database, TokenVerifier(settings)
    app.add_middleware(GZipMiddleware, minimum_size=2048)
    if origins := [o.strip() for o in settings.cors_origins.split(",") if o.strip()]:
        app.add_middleware(CORSMiddleware, allow_origins=origins, allow_methods=["GET", "PUT", "DELETE"],
                           allow_headers=["Authorization", "Content-Type"])

    @app.middleware("http")
    async def observe(request: Request, call_next):
        length = request.headers.get("content-length")
        if request.method in {"PUT", "POST"} and (length is None or not length.isdigit()):
            return JSONResponse({"detail": "Content-Length obbligatorio"}, 411)
        if length and length.isdigit() and int(length) > settings.max_body_bytes:
            return JSONResponse({"detail": "Contenuto troppo grande"}, 413)
        request_id, started = uuid.uuid4().hex, time.perf_counter()
        response = await call_next(request)
        response.headers["X-Request-ID"] = request_id
        response.headers["X-Content-Type-Options"] = "nosniff"
        if request.url.path.startswith("/v1/me"):
            response.headers["Cache-Control"] = "no-store"
        # Solo percorso e stato: né query (contiene il CAP) né identità.
        log.info("richiesta", extra={"fields": {
            "request_id": request_id, "method": request.method, "path": request.url.path,
            "status": response.status_code, "ms": round((time.perf_counter() - started) * 1000, 1),
        }})
        return response

    @app.exception_handler(psycopg.OperationalError)
    @app.exception_handler(PoolTimeout)
    async def database_down(_: Request, error: Exception) -> JSONResponse:
        log.error("database non raggiungibile", extra={"fields": {"error": type(error).__name__}})
        return JSONResponse({"detail": "Servizio temporaneamente non disponibile"}, 503, {"Retry-After": "30"})

    @app.get("/health", tags=["servizio"])
    def health() -> JSONResponse:
        try:
            with database.session("anon") as connection:
                row = connection.execute("select version from catalog_versions where active").fetchone()
            body = Health(status="ok" if row else "degraded", database=True, catalog_version=row["version"] if row else None)
        except (psycopg.Error, PoolTimeout):
            body = Health(status="error", database=False, catalog_version=None)
        return JSONResponse(body.model_dump(by_alias=True), 503 if body.status == "error" else 200)

    app.include_router(public.router)
    app.include_router(me.router)
    return app
