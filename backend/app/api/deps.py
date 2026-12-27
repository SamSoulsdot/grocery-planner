from collections.abc import Iterator
from typing import Annotated

from fastapi import Depends, Request
from psycopg import Connection

from app.auth import CurrentUser


def public_session(request: Request) -> Iterator[Connection]:
    with request.app.state.database.session("anon") as connection:
        yield connection


def user_session(request: Request, user: CurrentUser) -> Iterator[Connection]:
    with request.app.state.database.session("authenticated", user.id) as connection:
        yield connection


# scope="function": la transazione è confermata prima che la risposta parta.
PublicDb = Annotated[Connection, Depends(public_session, scope="function")]
UserDb = Annotated[Connection, Depends(user_session, scope="function")]
