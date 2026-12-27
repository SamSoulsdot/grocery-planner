"""Modelli di risposta e di richiesta dell'API v1 (JSON in camelCase)."""

from __future__ import annotations

from datetime import date, datetime
from enum import StrEnum
from typing import Any

from pydantic import BaseModel, ConfigDict, Field
from pydantic.alias_generators import to_camel


class ApiModel(BaseModel):
    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True)


class Health(ApiModel):
    status: str
    database: bool
    catalog_version: str | None


class SourceStatus(ApiModel):
    source: str
    last_success: datetime | None
    last_attempt: datetime | None
    last_error: str | None


class Chain(ApiModel):
    id: str
    name: str
    website: str
    stores: int
    products: int
    verified_prices: int
    capabilities: dict[str, str]
    notes: list[str]
    sources: list[SourceStatus]


class Store(ApiModel):
    id: str
    chain_id: str
    name: str
    address: str
    city: str
    postcode: str
    lat: float
    lon: float
    distance_km: float | None
    source: str
    source_release: str


class RecipeSummary(ApiModel):
    id: str
    title: str
    cuisine: str
    kind: str
    servings: int
    total_minutes: int
    difficulty: str
    diet: str
    allergens: list[str]
    possible_allergens: list[str]
    source_url: str
    source_license: str


class Product(ApiModel):
    ean: str
    name: str
    brand: str
    amount: float | None
    unit: str | None
    ingredient_id: str | None
    chain_id: str
    availability: str
    verified_on: date | None
    source: str
    source_url: str
    source_updated_on: date


class Price(ApiModel):
    chain_id: str
    store_ref: str | None
    ean: str | None
    ingredient_id: str | None
    price: float
    amount: float
    unit: str
    unit_price: float
    observed_on: date
    is_promo: bool
    promo_state: str
    regular_price: float | None
    valid_from: date | None
    valid_to: date | None
    status: str
    source: str


class DocumentKind(StrEnum):
    PROFILE = "profile"
    PANTRY = "pantry"
    PLAN = "plan"
    SHOPPING_LIST = "shopping_list"
    PRICES = "prices"


class DocumentWrite(ApiModel):
    base_revision: int = Field(ge=0, description="Revisione su cui è basata la modifica; 0 se il documento è nuovo")
    payload: dict[str, Any]


class Document(ApiModel):
    kind: DocumentKind
    revision: int
    updated_at: datetime
    payload: dict[str, Any]


class Conflict(ApiModel):
    detail: str
    current: Document | None


class Export(ApiModel):
    exported_at: datetime
    documents: list[Document]
