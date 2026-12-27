"""Dati pubblici: catalogo, ricette, catene, negozi, prodotti e prezzi."""

from __future__ import annotations

from datetime import date
from typing import Annotated

from fastapi import APIRouter, Header, HTTPException, Query, Response, status

from app.api.deps import PublicDb
from app.catalog.build import ALLERGENS
from app.connectors import CHAINS
from app.connectors.sources.overture import distance_km
from app.schemas import Chain, Price, Product, RecipeSummary, SourceStatus, Store

router = APIRouter(prefix="/v1", tags=["dati pubblici"])
DIETS = {"omnivore": 3, "pescatarian": 2, "vegetarian": 1, "vegan": 0}
_DIET_ORDER = ["vegan", "vegetarian", "fish", "meat"]
Ids = Annotated[list[str], Query(max_length=200)]


def _known_chains(chains: list[str]) -> list[str]:
    unknown = set(chains) - set(CHAINS)
    if unknown:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, f"Catene sconosciute: {', '.join(sorted(unknown))}")
    return chains or list(CHAINS)


# Oltre questa età un prezzo osservato non è più considerato verificato (stessa regola del motore Android).
VERIFIED_DAYS = 90


@router.get("/catalog", response_model=None, summary="Catalogo completo, con ETag")
def catalog(db: PublicDb, if_none_match: Annotated[str | None, Header()] = None) -> Response:
    row = db.execute("select version from catalog_versions where active").fetchone()
    if row is None:
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "Catalogo non ancora caricato")
    headers = {"ETag": f'"{row["version"]}"', "Cache-Control": "public, max-age=3600"}
    if if_none_match and row["version"] in if_none_match:
        return Response(status_code=status.HTTP_304_NOT_MODIFIED, headers=headers)
    payload = db.execute("select payload::text as body from catalog_versions where active").fetchone()["body"]
    return Response(payload, media_type="application/json", headers=headers)


@router.get("/recipes")
def recipes(
    db: PublicDb,
    diet: Annotated[str, Query(pattern="^(omnivore|pescatarian|vegetarian|vegan)$")] = "omnivore",
    exclude_allergens: Annotated[list[str], Query(alias="excludeAllergens")] = [],  # noqa: B006
    max_minutes: Annotated[int | None, Query(alias="maxMinutes", ge=1)] = None,
    kind: str | None = None,
    cuisine: str | None = None,
    limit: Annotated[int, Query(ge=1, le=100)] = 50,
    offset: Annotated[int, Query(ge=0)] = 0,
) -> list[RecipeSummary]:
    """Ricette verificate. Un allergene escluso elimina anche le ricette che *potrebbero* contenerlo."""
    unknown = set(exclude_allergens) - set(ALLERGENS)
    if unknown:
        # Ignorare un allergene scritto male sarebbe pericoloso.
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, f"Allergeni sconosciuti: {', '.join(sorted(unknown))}")
    rows = db.execute(
        """select * from recipes where verified and diet = any(%(diets)s)
             and not allergens && %(avoid)s::text[] and not possible_allergens && %(avoid)s::text[]
             and (%(minutes)s::int is null or total_minutes <= %(minutes)s)
             and (%(kind)s::text is null or kind = %(kind)s)
             and (%(cuisine)s::text is null or cuisine ilike %(cuisine)s)
           order by title limit %(limit)s offset %(offset)s""",
        {"diets": _DIET_ORDER[: DIETS[diet] + 1], "avoid": exclude_allergens, "minutes": max_minutes,
         "kind": kind, "cuisine": cuisine, "limit": limit, "offset": offset},
    ).fetchall()
    return [RecipeSummary.model_validate(row) for row in rows]


@router.get("/recipes/{recipe_id}", response_model=None)
def recipe(db: PublicDb, recipe_id: str) -> dict:
    row = db.execute("select payload from recipes where id = %s and verified", (recipe_id,)).fetchone()
    if row is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Ricetta non trovata")
    return row["payload"]


@router.get("/chains")
def chains(db: PublicDb) -> list[Chain]:
    """Stato reale di ogni connettore: cosa funziona, cosa è parziale e perché."""
    counts = {row["id"]: row for row in db.execute(
        """select c.id, (select count(*) from stores s where s.chain_id = c.id) stores,
             (select count(*) from product_chains p where p.chain_id = c.id) products,
             (select count(*) from prices v where v.chain_id = c.id and v.status = 'verified'
                and v.observed_on >= current_date - %(days)s) prices,
             (select count(*) from prices v where v.chain_id = c.id and v.is_promo and v.valid_to >= current_date) offers
           from chains c""", {"days": VERIFIED_DAYS},
    )}
    runs: dict[str, list[SourceStatus]] = {}
    for row in db.execute(
        """select chain_id, source, max(finished_at) filter (where status = 'ok') last_success,
             max(started_at) last_attempt,
             (array_agg(error order by started_at desc))[1] last_error
           from sync_runs group by chain_id, source order by source""",
    ):
        runs.setdefault(row["chain_id"], []).append(SourceStatus.model_validate(row))
    result = []
    for connector in CHAINS.values():
        report, count = connector.capabilities(), counts.get(connector.id)
        prices = count["prices"] if count else 0
        price_state = report.prices.value if prices else "blocked"
        offer_state = report.promotions.value if count and count["offers"] else "blocked"
        result.append(Chain(
            id=connector.id, name=connector.name, website=connector.website,
            stores=count["stores"] if count else 0, products=count["products"] if count else 0, verified_prices=prices,
            capabilities={"stores": report.stores.value, "products": report.products.value,
                          "prices": price_state, "promotions": offer_state},
            notes=list(report.notes), sources=runs.get(connector.id, []),
        ))
    return result


@router.get("/stores")
def stores(
    db: PublicDb,
    chain: Annotated[list[str], Query()] = [],  # noqa: B006
    cap: Annotated[str | None, Query(pattern=r"^\d{5}$")] = None,
    lat: Annotated[float | None, Query(ge=35, le=48)] = None,
    lon: Annotated[float | None, Query(ge=6, le=19)] = None,
    radius_km: Annotated[float, Query(alias="radiusKm", gt=0, le=50)] = 10,
    limit: Annotated[int, Query(ge=1, le=200)] = 50,
) -> list[Store]:
    wanted = _known_chains(chain)
    if lat is None and lon is None and cap:
        rows = db.execute(
            "select * from stores where postcode = %s and chain_id = any(%s) order by chain_id, name limit %s",
            (cap, wanted, limit),
        ).fetchall()
        return [Store.model_validate({**row, "distance_km": None}) for row in rows]
    if lat is None or lon is None:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, "Indica un CAP oppure lat e lon")
    rows = db.execute(
        """select * from stores where chain_id = any(%s) and lat between %s and %s and lon between %s and %s""",
        (wanted, lat - radius_km / 110, lat + radius_km / 110, lon - radius_km / 72, lon + radius_km / 72),
    ).fetchall()
    near = [(distance_km(lat, lon, row["lat"], row["lon"]), row) for row in rows]
    near = sorted((n for n in near if n[0] <= radius_km), key=lambda n: (n[0], n[1]["id"]))[:limit]
    return [Store.model_validate({**row, "distance_km": round(km, 2)}) for km, row in near]


@router.get("/products")
def products(
    db: PublicDb, chain: Annotated[list[str], Query()] = [], ingredient: Ids = [],  # noqa: B006
    ean: str | None = None, limit: Annotated[int, Query(ge=1, le=500)] = 100,
) -> list[Product]:
    """La disponibilità "declared" è un'associazione della fonte: non prova che il prodotto sia a scaffale."""
    rows = db.execute(
        """select p.*, c.chain_id, c.availability, c.verified_on from products p join product_chains c using (ean)
           where c.chain_id = any(%s) and (%s::text[] = '{}' or p.ingredient_id = any(%s::text[]))
             and (%s::text is null or p.ean = %s) order by p.ingredient_id, c.chain_id, p.name limit %s""",
        (_known_chains(chain), ingredient, ingredient, ean, ean, limit),
    ).fetchall()
    return [Product.model_validate(row) for row in rows]


def promo_state(row: dict, today: date) -> str:
    if not row["is_promo"]:
        return "none"
    if row["valid_to"] is None or (row["valid_from"] and row["valid_from"] > today):
        return "unknown"
    return "expired" if row["valid_to"] < today else "active"


@router.get("/prices")
def prices(
    db: PublicDb, chain: Annotated[list[str], Query()] = [], ingredient: Ids = [],  # noqa: B006
    include_expired: Annotated[bool, Query(alias="includeExpired")] = False,
    limit: Annotated[int, Query(ge=1, le=2000)] = 500,
) -> list[Price]:
    """Ultima osservazione per catena, prodotto e tipo di prezzo. Le offerte scadute sono escluse se non richieste."""
    today = date.today()
    rows = db.execute(
        """select distinct on (chain_id, ingredient_id, ean, is_promo) * from prices
           where chain_id = any(%s) and (%s::text[] = '{}' or ingredient_id = any(%s::text[]))
             and (%s or not is_promo or valid_to is null or valid_to >= %s)
           order by chain_id, ingredient_id, ean, is_promo, observed_on desc, id desc limit %s""",
        (_known_chains(chain), ingredient, ingredient, include_expired, today, limit),
    ).fetchall()
    return [
        Price.model_validate({**row, "unit_price": float(row["price"]) / float(row["amount"]),
                              "promo_state": promo_state(row, today)})
        for row in rows
    ]
