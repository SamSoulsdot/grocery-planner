"""Prezzi osservati da Open Prices (Open Food Facts, ODbL 1.0).

Contratto letto dal codice sorgente pubblico del servizio. Ogni riga è un prezzo visto da
una persona in un negozio e in una data: vale come "verificato" per quel negozio e quel
giorno. La fonte non dichiara la scadenza degli sconti, quindi restano "validità ignota".
"""

from __future__ import annotations

import json
import logging
import time
from collections.abc import Callable, Iterator
from datetime import date, timedelta
from decimal import Decimal, InvalidOperation
from pathlib import Path

import httpx

from app.connectors.base import ChainConnector, PriceObservation, PriceStatus
from app.connectors.sources.openfoodfacts import match_ingredient, parse_package

SOURCE = "Open Prices"
LICENSE = "ODbL 1.0"
USER_AGENT = "GroceryPlanner/0.1 (sincronizzazione prezzi)"
PAGE_SIZE = 100
MAX_PAGES = 20
MAX_AGE_DAYS = 180
_UNIT_FACTORS = {"g": ("g", 1), "kg": ("g", 1000), "ml": ("ml", 1), "l": ("ml", 1000), "cl": ("ml", 10)}
_PER = {"KILOGRAM": ("g", 1000.0), "LITER": ("ml", 1000.0), "UNIT": ("pz", 1.0)}
# Etichette dei prodotti sfusi incontrate davvero nei prezzi italiani, con l'ingrediente equivalente.
LOOSE: dict[str, str] = json.loads(
    (Path(__file__).resolve().parents[4] / "data/ingredients/loose_categories.json").read_text("utf-8"))
log = logging.getLogger(__name__)


class SourceError(RuntimeError):
    """La fonte non ha risposto in modo utilizzabile."""


class OpenPricesClient:
    def __init__(self, base_url: str, transport: httpx.BaseTransport | None = None,
                 sleep: Callable[[float], None] = time.sleep) -> None:
        self._http = httpx.Client(
            base_url=base_url, transport=transport, timeout=30, headers={"User-Agent": USER_AGENT},
        )
        self._sleep = sleep

    def close(self) -> None:
        self._http.close()

    def _get(self, params: dict) -> dict:
        problem = ""
        for attempt in range(4):
            if attempt:
                self._sleep(2.0**attempt)
            try:
                response = self._http.get("/api/v1/prices", params=params)
            except httpx.TransportError as error:
                problem = type(error).__name__
                continue
            if response.status_code == 429 or response.status_code >= 500:
                problem = f"HTTP {response.status_code}"
                continue
            if response.status_code != 200:
                raise SourceError(f"Open Prices ha risposto HTTP {response.status_code}")
            try:
                payload = response.json()
            except ValueError as error:
                raise SourceError("Open Prices ha restituito un contenuto non leggibile") from error
            if not isinstance(payload.get("items"), list):
                raise SourceError("Open Prices ha cambiato formato di risposta")
            return payload
        raise SourceError(f"Open Prices non raggiungibile: {problem}")

    def prices(self, connector: ChainConnector, today: date) -> Iterator[dict]:
        """Prezzi italiani recenti nei negozi il cui nome contiene l'insegna."""
        page, pages = 1, 1
        while page <= min(pages, MAX_PAGES):
            payload = self._get({
                "location__osm_address_country_code": "IT",
                "location__osm_name__like": connector.name,
                "date__gte": (today - timedelta(days=MAX_AGE_DAYS)).isoformat(),
                "currency": "EUR", "duplicate_of__isnull": "true",
                "order_by": "-date", "size": PAGE_SIZE, "page": page,
            })
            yield from payload["items"]
            pages = int(payload.get("pages") or 1)
            page += 1
            self._sleep(0.5)


def _decimal(value: object) -> float | None:
    try:
        number = Decimal(str(value))
    except InvalidOperation:
        return None
    return float(number) if number.is_finite() and number > 0 else None


def _package(product: dict) -> tuple[float, str] | None:
    quantity, unit = _decimal(product.get("product_quantity")), str(product.get("product_quantity_unit") or "").lower()
    if quantity and unit in _UNIT_FACTORS:
        base, factor = _UNIT_FACTORS[unit]
        return quantity * factor, base
    return parse_package(product.get("quantity") or "")


def normalise(item: dict, connector: ChainConnector, mapping: dict[str, dict], units: dict[str, str],
              today: date) -> PriceObservation | None:
    """Converte una riga in osservazione; None se manca un dato necessario o non è della catena."""
    location, product = item.get("location") or {}, item.get("product") or {}
    price = _decimal(item.get("price"))
    if (
        price is None or item.get("currency") != "EUR" or not item.get("id") or not item.get("date")
        or not connector.matches_store(location.get("osm_name") or "", location.get("osm_brand") or "")
    ):
        return None
    try:
        observed = date.fromisoformat(item["date"])
    except ValueError:
        return None
    if observed > today or item.get("discount_type") == "EXPIRES_SOON":
        return None  # date future e svendite di singoli pezzi non sono prezzi ripetibili

    ean = item.get("product_code") or None
    if item.get("type") == "CATEGORY":
        tags = {item.get("category_tag") or ""}
        name = (item.get("product_name") or (item.get("category_tag") or "").split(":")[-1]).replace("-", " ")
        per = _PER.get(item.get("price_per") or "")
        package = (per[1], per[0]) if per else None
        ingredient = LOOSE.get(item.get("category_tag") or "") or next(
            (k for k, rule in mapping.items() if tags & set(rule["categories"])), None)
    else:
        tags = set(product.get("categories_tags") or [])
        name = product.get("product_name") or item.get("product_name") or ""
        package = _package(product)
        ingredient = match_ingredient(name, tags, mapping)
    if ingredient not in units:
        ingredient = None  # riconosciuto, ma nessuna ricetta del catalogo lo usa
    if package is None or (ingredient and units[ingredient] != package[1]):
        return None
    if ean is None and ingredient is None:
        return None
    promo = bool(item.get("price_is_discounted"))
    return PriceObservation(
        chain=connector.id, ean=ean, ingredient_id=ingredient, price=price,
        amount=package[0], unit=package[1], currency="EUR", observed_on=observed, is_promo=promo,
        regular_price=_decimal(item.get("price_without_discount")) if promo else None,
        valid_from=None, valid_to=None, status=PriceStatus.VERIFIED, source=SOURCE,
        source_ref=str(item["id"]),
        store_ref=", ".join(filter(None, (location.get("osm_name"), location.get("osm_address_city")))) or None,
    )
