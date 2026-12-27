"""Punti vendita da Overture Maps Places (CDLA-Permissive-2.0, Apache-2.0, CC0-1.0)."""

from __future__ import annotations

import math
import re
from collections.abc import Iterable

from app.connectors.base import ChainConnector, Store

SOURCE = "Overture Maps"
CATEGORIES = {"food_and_beverage_store", "discount_store", "shopping", "department_store", "storage_facility", None}
_CLOSED = re.compile(r"\bchius[oa]\b", re.IGNORECASE)


_STREET = r"(?:via|viale|corso|piazza|piazzale|largo|strada|vicolo|contrada|localit[aà]|circonvallazione)"
_NUMBER_FIRST = re.compile(rf"(\d[\d/ ,\-]*(?:/?[a-z])?)\s+({_STREET}\s.+)", re.IGNORECASE)


def italian_address(text: str) -> str:
    """"5 Via Solari" e "Via Solari n. 5" diventano "Via Solari, 5"; il resto non cambia."""
    text = re.sub(r"\s+", " ", text).strip().rstrip(",").strip()
    if match := _NUMBER_FIRST.fullmatch(text):
        text = f"{match[2]}, {match[1].strip()}"
    return re.sub(r",?\s+n[.°]\s*(?=\d)", ", ", text)


def distance_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    p1, p2 = math.radians(lat1), math.radians(lat2)
    h = math.sin((p2 - p1) / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(math.radians(lon2 - lon1) / 2) ** 2
    return 6371.0 * 2 * math.asin(math.sqrt(h))


def normalise(places: Iterable[dict], connector: ChainConnector, release: str) -> list[Store]:
    """Seleziona i punti vendita della catena ed elimina chiusi, servizi e doppioni."""
    found: list[tuple[float, Store]] = []
    for place in places:
        name = re.sub(r"\s+", " ", (place.get("names") or {}).get("primary") or "").strip()[:80]
        brand = (((place.get("brand") or {}).get("names")) or {}).get("primary") or ""
        address = (place.get("addresses") or [{}])[0] or {}
        postcode = address.get("postcode") or ""
        if (
            place.get("basic_category") not in CATEGORIES
            or place.get("operating_status") == "permanently_closed"
            or _CLOSED.search(name)
            or address.get("country") != "IT"
            or not re.fullmatch(r"\d{5}", postcode)
            or float(place.get("confidence") or 0) < 0.5
            or not connector.matches_store(name, brand)
        ):
            continue
        lon, lat = place["bbox"]
        found.append((float(place["confidence"]), Store(
            id=place["id"], chain=connector.id, name=name,
            address=italian_address(address.get("freeform") or "")[:120], city=(address.get("locality") or "").strip()[:60],
            postcode=postcode, lat=round(lat, 5), lon=round(lon, 5), source=SOURCE, source_date=release,
        )))
    found.sort(key=lambda item: (-item[0], item[1].id))
    kept: list[Store] = []
    grid: dict[tuple[int, int], list[Store]] = {}
    addresses: set[tuple[str, str]] = set()
    for _, store in found:
        cell = (int(store.lat * 200), int(store.lon * 200))
        near = (s for dx in (-1, 0, 1) for dy in (-1, 0, 1) for s in grid.get((cell[0] + dx, cell[1] + dy), ()))
        address_key = (store.postcode, re.sub(r"\W+", "", store.address.casefold()))
        if address_key[1] and address_key in addresses:
            continue
        if any(distance_km(store.lat, store.lon, s.lat, s.lon) < 0.2 for s in near):
            continue
        grid.setdefault(cell, []).append(store)
        addresses.add(address_key)
        kept.append(store)
    return sorted(kept, key=lambda s: (s.postcode, s.id))
