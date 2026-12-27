"""Prodotti da Open Food Facts (Open Database License).

La fonte è l'esportazione completa ufficiale. L'associazione a una catena è una
dichiarazione dei contributori: la disponibilità resta "dichiarata", mai "verificata".
"""

from __future__ import annotations

import csv
import io
import json
import re
from collections.abc import Iterable, Iterator
from pathlib import Path

from app.connectors.base import Availability, ChainConnector, Product, utc_date

EXPORT_URL = "https://openfoodfacts-ds.s3.eu-west-3.amazonaws.com/en.openfoodfacts.org.products.csv.zst"
SOURCE = "Open Food Facts"
LICENSE = "ODbL 1.0"
_QUANTITY = re.compile(r"(?:(\d+)\s*x\s*)?(\d+(?:[.,]\d+)?)\s*(kg|g|gr|l|lt|cl|ml)\b", re.IGNORECASE)
_FACTORS = {
    "kg": ("g", 1000), "g": ("g", 1), "gr": ("g", 1),
    "l": ("ml", 1000), "lt": ("ml", 1000), "cl": ("ml", 10), "ml": ("ml", 1),
}
_PIECES = re.compile(r"\b(\d{1,2})\s*(?:uova|pz|pezzi|eggs)\b", re.IGNORECASE)
_EAN = re.compile(r"\d{8}|\d{12,14}")


def valid_ean(code: str) -> bool:
    """Controlla lunghezza e cifra di controllo GTIN."""
    if not _EAN.fullmatch(code):
        return False
    digits = [int(c) for c in code.zfill(14)]
    return sum(d * (3 if i % 2 == 0 else 1) for i, d in enumerate(digits)) % 10 == 0


def parse_package(text: str) -> tuple[float, str] | None:
    match = _QUANTITY.search(text or "")
    if not match:
        pieces = _PIECES.search(text or "")
        return (float(pieces[1]), "pz") if pieces else None
    unit, factor = _FACTORS[match[3].lower()]
    return float(match[1] or 1) * float(match[2].replace(",", ".")) * factor, unit


def read_export(path: Path) -> Iterator[dict[str, str]]:
    """Legge l'esportazione compressa filtrando i prodotti venduti in Italia."""
    import zstandard

    csv.field_size_limit(10**9)
    with path.open("rb") as raw:
        stream = zstandard.ZstdDecompressor().stream_reader(raw, read_across_frames=True)
        text = io.TextIOWrapper(stream, encoding="utf-8", errors="replace")
        for row in csv.DictReader(text, delimiter="\t", quoting=csv.QUOTE_NONE):
            if "en:italy" in (row.get("countries_tags") or ""):
                yield row


def match_ingredient(name: str, tags: set[str], mapping: dict[str, dict]) -> str | None:
    """Ingrediente compatibile per categoria e per nome.

    La categoria da sola non basta (i contributori ne indicano di generiche), quindi anche
    il nome deve corrispondere. Fra più candidati vince la categoria elencata per prima.
    """
    name = name.casefold()
    best: tuple[int, str] | None = None
    for ingredient, rule in mapping.items():
        for rank, tag in enumerate(rule["categories"]):
            if tag in tags and (best is None or rank < best[0]):
                if re.search(rule["include"], name) and not (rule["exclude"] and re.search(rule["exclude"], name)):
                    best = (rank, ingredient)
                break
    return best[1] if best else None


def normalise(row: dict[str, str], connectors: Iterable[ChainConnector], mapping: dict[str, dict],
              units: dict[str, str]) -> Product | None:
    """Converte una riga in prodotto; None se non identificabile o non pertinente."""
    code, name = (row.get("code") or "").strip(), (row.get("product_name") or "").strip()
    if not name or not valid_ean(code):
        return None
    chains = tuple(c.id for c in connectors if c.carries(row.get("stores") or "", row.get("brands") or ""))
    if not chains:
        return None
    ingredient = match_ingredient(name, set((row.get("categories_tags") or "").split(",")), mapping)
    if not ingredient:
        return None
    package = parse_package(row.get("quantity") or "")
    if package and package[1] != units[ingredient]:
        package = None
    return Product(
        ean=code, name=name[:120], brand=(row.get("brands") or "").split(",")[0].strip()[:60],
        amount=package[0] if package else None, unit=package[1] if package else None,
        ingredient_id=ingredient, chains=chains, availability=Availability.DECLARED,
        source=SOURCE, source_url=f"https://world.openfoodfacts.org/product/{code}",
        updated_at=utc_date(row.get("last_modified_t") or 0),
    )


def load_mapping(path: Path) -> dict[str, dict]:
    return json.loads(path.read_text("utf-8"))
