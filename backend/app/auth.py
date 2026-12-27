"""Verifica dei token emessi da Supabase Auth."""

from __future__ import annotations

import uuid
from dataclasses import dataclass
from typing import Annotated

import jwt
from fastapi import Depends, HTTPException, Request, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer

from app.config import Settings

_bearer = HTTPBearer(auto_error=False)
_ASYMMETRIC = ["ES256", "RS256"]


@dataclass(frozen=True)
class User:
    id: str


class TokenVerifier:
    def __init__(self, settings: Settings, jwks: jwt.PyJWKClient | None = None) -> None:
        self._secret = settings.supabase_jwt_secret.get_secret_value()
        self._issuer = settings.issuer
        self._jwks = jwks
        if jwks is None and self._issuer:
            self._jwks = jwt.PyJWKClient(f"{self._issuer}/.well-known/jwks.json", cache_keys=True, timeout=10)

    def verify(self, token: str) -> User:
        # L'algoritmo ammesso dipende dalla configurazione, mai soltanto dal token.
        algorithm = jwt.get_unverified_header(token).get("alg")
        if algorithm in _ASYMMETRIC and self._jwks:
            key, algorithms = self._jwks.get_signing_key_from_jwt(token).key, _ASYMMETRIC
        elif algorithm == "HS256" and self._secret:
            key, algorithms = self._secret, ["HS256"]
        else:
            raise jwt.InvalidAlgorithmError("algoritmo non ammesso")
        claims = jwt.decode(
            token, key, algorithms=algorithms, audience="authenticated",
            issuer=self._issuer or None, options={"require": ["exp", "sub", "aud"]},
        )
        return User(id=str(uuid.UUID(claims["sub"])))


def current_user(
    request: Request, credentials: Annotated[HTTPAuthorizationCredentials | None, Depends(_bearer)],
) -> User:
    settings: Settings = request.app.state.settings
    if not settings.auth_enabled:
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "Accesso non configurato su questo server")
    if credentials is None:
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "Accesso richiesto", {"WWW-Authenticate": "Bearer"})
    try:
        return request.app.state.verifier.verify(credentials.credentials)
    except jwt.PyJWKClientConnectionError as error:
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "Servizio di accesso non raggiungibile") from error
    except (jwt.PyJWTError, ValueError) as error:
        raise HTTPException(
            status.HTTP_401_UNAUTHORIZED, "Sessione non valida o scaduta", {"WWW-Authenticate": "Bearer"},
        ) from error


CurrentUser = Annotated[User, Depends(current_user)]
