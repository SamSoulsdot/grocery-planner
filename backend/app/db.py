"""Accesso a PostgreSQL. Ogni transazione dichiara il ruolo con cui opera, così valgono le RLS."""

from __future__ import annotations

import json
from collections.abc import Iterator
from contextlib import contextmanager
from typing import Literal

from psycopg import Connection, sql
from psycopg.rows import dict_row
from psycopg_pool import ConnectionPool

Role = Literal["anon", "authenticated", "service_role"]


class Database:
    def __init__(self, url: str, max_size: int = 10) -> None:
        # prepare_threshold=None: compatibile con il pooler di Supabase in modalità transazione.
        self.pool = ConnectionPool(
            url, min_size=0, max_size=max_size, open=False, timeout=10,
            kwargs={"row_factory": dict_row, "prepare_threshold": None},
        )

    def open(self) -> None:
        self.pool.open()

    def close(self) -> None:
        self.pool.close()

    @contextmanager
    def session(self, role: Role, user_id: str | None = None) -> Iterator[Connection]:
        """Transazione con il ruolo indicato. `authenticated` richiede sempre un utente."""
        if (role == "authenticated") != (user_id is not None):
            raise ValueError("Il ruolo authenticated richiede un utente, gli altri non lo ammettono")
        with self.pool.connection() as connection, connection.transaction():
            connection.execute(sql.SQL("set local role {}").format(sql.Identifier(role)))
            if user_id:
                claims = json.dumps({"sub": user_id, "role": role})
                connection.execute("select set_config('request.jwt.claims', %s, true)", (claims,))
            yield connection
