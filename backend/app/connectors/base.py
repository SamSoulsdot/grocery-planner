"""Contratto comune dei connettori.

Ogni catena ha un proprio modulo e può fallire senza coinvolgere le altre. Nessun
connettore legge siti che non offrono un'interfaccia autorizzata: i dati arrivano
da archivi aperti, da file forniti con diritto d'uso e dagli utenti.
"""

from __future__ import annotations

import re
from dataclasses import dataclass, field
from datetime import date, datetime
from enum import StrEnum


class PriceStatus(StrEnum):
    VERIFIED = "verified"    # osservato in un punto vendita, con data e fonte
    ESTIMATED = "estimated"  # valore di riferimento, non rilevato nella catena


class Availability(StrEnum):
    UNKNOWN = "unknown"
    DECLARED = "declared"    # una fonte associa il prodotto alla catena
    VERIFIED = "verified"    # qualcuno lo ha trovato in un punto vendita a una certa data


class Capability(StrEnum):
    ACTIVE = "active"            # dati reali disponibili
    PARTIAL = "partial"          # dati reali ma copertura limitata
    BLOCKED = "blocked"          # serve un accesso o un'autorizzazione
    UNAVAILABLE = "unavailable"  # la catena non offre il dato


@dataclass(frozen=True, slots=True)
class Store:
    id: str
    chain: str
    name: str
    address: str
    city: str
    postcode: str
    lat: float
    lon: float
    source: str
    source_date: str


@dataclass(frozen=True, slots=True)
class Product:
    ean: str
    name: str
    brand: str
    amount: float | None
    unit: str | None
    ingredient_id: str | None
    chains: tuple[str, ...]
    availability: Availability
    source: str
    source_url: str
    updated_at: str


@dataclass(frozen=True, slots=True)
class PriceObservation:
    chain: str
    ean: str | None
    ingredient_id: str | None
    price: float
    amount: float
    unit: str
    currency: str
    observed_on: date
    is_promo: bool
    regular_price: float | None
    valid_from: date | None
    valid_to: date | None
    status: PriceStatus
    source: str
    source_ref: str | None
    store_ref: str | None

    @property
    def unit_price(self) -> float:
        return self.price / self.amount

    def promo_state(self, today: date) -> str:
        """none | active | expired | unknown: senza una scadenza dichiarata non è "attiva"."""
        if not self.is_promo:
            return "none"
        if self.valid_to is None:
            return "unknown"
        if self.valid_to < today:
            return "expired"
        if self.valid_from and self.valid_from > today:
            return "unknown"
        return "active"


@dataclass(frozen=True)
class CapabilityReport:
    stores: Capability
    products: Capability
    prices: Capability
    promotions: Capability
    notes: tuple[str, ...] = ()


@dataclass(frozen=True)
class ChainConnector:
    id: str
    name: str
    website: str
    store_pattern: re.Pattern[str]
    stores_tag_pattern: re.Pattern[str]
    private_labels: tuple[str, ...]
    osm_brands: tuple[str, ...]
    exclude_pattern: re.Pattern[str] | None = None
    notes: tuple[str, ...] = field(default=())

    def matches_store(self, name: str, brand: str) -> bool:
        """Riconosce l'insegna dal nome del luogo.

        Il solo marchio non basta: la fonte lo assegna anche a negozi indipendenti.
        """
        if not self.store_pattern.search(name):
            return False
        return not (self.exclude_pattern and self.exclude_pattern.search(f"{name} {brand}"))

    def carries(self, stores_field: str, brands_field: str) -> bool:
        """Vero se la fonte associa il prodotto alla catena o a un suo marchio."""
        if self.stores_tag_pattern.search(stores_field or ""):
            return True
        brands = {b.strip().casefold() for b in (brands_field or "").split(",")}
        return any(label.casefold() in brands for label in self.private_labels)

    def capabilities(self) -> CapabilityReport:
        return CapabilityReport(
            stores=Capability.ACTIVE,
            products=Capability.PARTIAL,
            prices=Capability.PARTIAL,
            promotions=Capability.PARTIAL,
            notes=(
                "Non risulta un'API o un feed aperto dei prezzi di questa catena: prezzi e offerte "
                "arrivano da Open Prices, dagli utenti o da file autorizzati.",
                *self.notes,
            ),
        )


def utc_date(timestamp: str | int) -> str:
    from datetime import UTC
    return datetime.fromtimestamp(int(timestamp), UTC).date().isoformat()
