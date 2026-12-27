"""Documenti privati dell'utente, protetti dalle Row Level Security."""

from __future__ import annotations

from datetime import UTC, datetime

from fastapi import APIRouter, HTTPException, Response, status
from fastapi.responses import JSONResponse
from psycopg.types.json import Jsonb

from app.api.deps import UserDb
from app.schemas import Conflict, Document, DocumentKind, DocumentWrite, Export

router = APIRouter(prefix="/v1/me", tags=["dati personali"])
_COLUMNS = "kind, revision, updated_at, payload"


@router.get("/documents")
def list_documents(db: UserDb) -> list[Document]:
    return [Document.model_validate(r) for r in db.execute(f"select {_COLUMNS} from user_documents order by kind")]  # noqa: S608


@router.get("/documents/{kind}")
def read_document(db: UserDb, kind: DocumentKind) -> Document:
    row = db.execute(f"select {_COLUMNS} from user_documents where kind = %s", (kind.value,)).fetchone()  # noqa: S608
    if row is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Documento non presente")
    return Document.model_validate(row)


@router.put("/documents/{kind}", responses={409: {"model": Conflict}})
def write_document(db: UserDb, kind: DocumentKind, body: DocumentWrite):
    """Scrive solo se nessun altro dispositivo ha modificato il documento nel frattempo."""
    result = db.execute("select public.save_document(%s, %s, %s) as result",
                        (kind.value, body.base_revision, Jsonb(body.payload))).fetchone()["result"]
    current = Document.model_validate(result["document"]) if result["document"] else None
    if not result["saved"]:
        conflict = Conflict(detail="Il documento è stato modificato da un altro dispositivo", current=current)
        return JSONResponse(conflict.model_dump(mode="json", by_alias=True), status.HTTP_409_CONFLICT)
    return current


@router.get("/export")
def export(db: UserDb) -> Export:
    """Copia completa dei dati personali conservati sul server."""
    return Export(exported_at=datetime.now(UTC), documents=list_documents(db))


@router.delete("", status_code=status.HTTP_204_NO_CONTENT)
def delete_account(db: UserDb) -> Response:
    """Elimina definitivamente l'account e tutti i documenti."""
    db.execute("select public.delete_own_account()")
    return Response(status_code=status.HTTP_204_NO_CONTENT)
