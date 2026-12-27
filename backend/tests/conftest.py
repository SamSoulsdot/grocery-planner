"""Avvia un PostgreSQL 16 usa e getta e applica le stesse migrazioni usate su Supabase."""

from __future__ import annotations

import os
import shutil
import socket
import subprocess
import tempfile
import time
import uuid
from pathlib import Path

import jwt
import psycopg
import pytest
from fastapi.testclient import TestClient

from app.config import Settings
from app.db import Database
from app.main import create_app
from app.worker import load

ROOT = Path(__file__).resolve().parents[2]
PG_BIN = Path(os.environ.get("PG_BIN", "/usr/lib/postgresql/16/bin"))
TEST_SECRET = "segreto-valido-solo-nei-test-0123456789"  # non è una credenziale reale
ISSUER = "https://progetto-di-prova.supabase.co"


def _as_postgres(*command: str) -> list[str]:
    return ["runuser", "-u", "postgres", "--", *command] if os.geteuid() == 0 else list(command)


@pytest.fixture(scope="session")
def database_url():
    if external := os.environ.get("TEST_DATABASE_URL"):
        yield external
        return
    if not (PG_BIN / "initdb").exists():
        pytest.skip("PostgreSQL non installato: imposta PG_BIN o TEST_DATABASE_URL")
    folder = Path(tempfile.mkdtemp(prefix="grocery-pg-"))
    if os.geteuid() == 0:
        shutil.chown(folder, "postgres")
    with socket.socket() as probe:
        probe.bind(("127.0.0.1", 0))
        port = probe.getsockname()[1]
    data = folder / "data"
    subprocess.run(_as_postgres(str(PG_BIN / "initdb"), "-D", str(data), "-A", "trust", "-U", "postgres", "-E", "UTF8"),
                   check=True, capture_output=True, cwd=folder)
    server = subprocess.Popen(
        _as_postgres(str(PG_BIN / "postgres"), "-D", str(data), "-p", str(port), "-k", str(folder),
                     "-c", "fsync=off", "-c", "listen_addresses=127.0.0.1"),
        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, cwd=folder,
    )
    url = f"postgresql://postgres@127.0.0.1:{port}/postgres"
    try:
        for _ in range(100):
            try:
                psycopg.connect(url).close()
                break
            except psycopg.OperationalError:
                time.sleep(0.1)
        with psycopg.connect(url, autocommit=True) as connection:
            connection.execute((ROOT / "backend/tests/supabase_shim.sql").read_text("utf-8"))
            for migration in sorted((ROOT / "supabase/migrations").glob("*.sql")):
                connection.execute(migration.read_text("utf-8"))
        yield url
    finally:
        server.terminate()
        server.wait(timeout=20)
        shutil.rmtree(folder, ignore_errors=True)


@pytest.fixture(scope="session")
def database(database_url):
    instance = Database(database_url, max_size=4)
    instance.open()
    load(instance)
    yield instance
    instance.close()


@pytest.fixture
def settings(database_url):
    return Settings(_env_file=None, database_url=database_url, supabase_url=ISSUER, supabase_jwt_secret=TEST_SECRET)


@pytest.fixture
def client(settings, database):
    with TestClient(create_app(settings)) as instance:
        yield instance


@pytest.fixture
def make_user(database_url):
    """Crea un utente fittizio e restituisce le sue intestazioni di accesso."""

    def create(**claims) -> tuple[str, dict[str, str]]:
        user_id = str(uuid.uuid4())
        with psycopg.connect(database_url, autocommit=True) as connection:
            connection.execute("insert into auth.users (id, email) values (%s, %s)", (user_id, f"{user_id}@example.test"))
        return user_id, bearer(user_id, **claims)

    return create


def bearer(user_id: str, secret: str = TEST_SECRET, **claims) -> dict[str, str]:
    body = {"sub": user_id, "aud": "authenticated", "iss": f"{ISSUER}/auth/v1", "exp": int(time.time()) + 600, **claims}
    return {"Authorization": f"Bearer {jwt.encode(body, secret, algorithm='HS256')}"}


@pytest.fixture
def clean_prices(database):
    yield
    with database.session("service_role") as connection:
        connection.execute("delete from prices")
        connection.execute("delete from sync_runs")
        connection.execute("update product_chains set availability = 'declared', verified_on = null")
