"""SOLO TEST: imita l'indirizzo di un progetto Supabase per le prove end-to-end.

L'accesso è simulato; le richieste /rest/v1 passano al vero PostgREST indicato da POSTGREST_URL.
"""

from __future__ import annotations

import os
import time
import uuid

import httpx
import jwt
import psycopg
from fastapi import FastAPI, Request, Response
from fastapi.responses import JSONResponse

DATABASE_URL, SECRET, ISSUER = os.environ["DATABASE_URL"], os.environ["SUPABASE_JWT_SECRET"], os.environ["SUPABASE_URL"]
app = FastAPI()
passwords: dict[str, tuple[str, str]] = {}
refresh: dict[str, str] = {}


def session(user_id: str, email: str) -> dict:
    token = uuid.uuid4().hex
    refresh[token] = email
    claims = {"sub": user_id, "role": "authenticated", "aud": "authenticated", "iss": f"{ISSUER}/auth/v1", "exp": int(time.time()) + 3600}
    return {"access_token": jwt.encode(claims, SECRET, algorithm="HS256"), "refresh_token": token,
            "expires_in": 3600, "user": {"id": user_id, "email": email}}


def invalid(code: str) -> JSONResponse:
    return JSONResponse({"error_code": code}, 400)


@app.post("/auth/v1/signup")
async def signup(request: Request):
    body = await request.json()
    if body["email"] in passwords:
        return invalid("user_already_exists")
    user_id = str(uuid.uuid4())
    with psycopg.connect(DATABASE_URL, autocommit=True) as connection:
        connection.execute("insert into auth.users (id, email) values (%s, %s)", (user_id, body["email"]))
    passwords[body["email"]] = (user_id, body["password"])
    return session(user_id, body["email"])


@app.post("/auth/v1/token")
async def token(request: Request, grant_type: str):
    body = await request.json()
    email = refresh.pop(body.get("refresh_token"), None) if grant_type == "refresh_token" else body["email"]
    user_id, password = passwords.get(email, (None, None))
    if user_id is None or (grant_type == "password" and password != body["password"]):
        return invalid("invalid_credentials")
    with psycopg.connect(DATABASE_URL) as connection:
        if not connection.execute("select 1 from auth.users where id = %s", (user_id,)).fetchone():
            return invalid("invalid_credentials")
    return session(user_id, email)


@app.post("/auth/v1/recover")
async def recover() -> dict:
    return {}


@app.post("/auth/v1/verify")
async def verify(request: Request):
    body = await request.json()
    if body["type"] != "recovery" or body["token"] != "123456" or body["email"] not in passwords:
        return JSONResponse({"error_code": "otp_expired"}, 403)
    return session(passwords[body["email"]][0], body["email"])


@app.put("/auth/v1/user")
async def update_user(request: Request) -> dict:
    token = request.headers["authorization"].removeprefix("Bearer ")
    user_id = jwt.decode(token, SECRET, algorithms=["HS256"], audience="authenticated")["sub"]
    email = next(email for email, (known, _) in passwords.items() if known == user_id)
    passwords[email] = (user_id, (await request.json())["password"])
    return {"id": user_id}


@app.post("/auth/v1/logout", status_code=204)
async def logout() -> None:
    return None


@app.api_route("/rest/v1/{path:path}", methods=["GET", "POST"])
async def rest(path: str, request: Request) -> Response:
    headers = {k: v for k, v in request.headers.items() if k in {"authorization", "content-type", "accept", "prefer"}}
    async with httpx.AsyncClient(base_url=os.environ["POSTGREST_URL"], trust_env=False) as client:
        answer = await client.request(request.method, f"/{path}", params=request.query_params, headers=headers,
                                      content=await request.body())
    return Response(answer.content, answer.status_code, media_type=answer.headers.get("content-type"))
