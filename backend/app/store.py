"""Scritture dei dati pubblici, riservate al ruolo service_role."""

from __future__ import annotations

from collections.abc import Iterable
from datetime import date

from psycopg import Connection
from psycopg.types.json import Jsonb

from app.connectors import CHAINS
from app.connectors.base import PriceObservation


def load_catalog(connection: Connection, catalog: dict) -> None:
    """Sostituisce il catalogo attivo in un'unica transazione."""
    connection.execute("update catalog_versions set active = false where active")
    connection.execute(
        """insert into catalog_versions (version, schema_version, payload, active) values (%s, %s, %s, true)
           on conflict (version) do update set payload = excluded.payload, active = true, loaded_at = now()""",
        (catalog["version"], catalog["schemaVersion"], Jsonb(catalog)),
    )
    with connection.cursor() as cursor:
        cursor.executemany(
            """insert into ingredients (id, name, department, unit, diet, allergens, possible_allergens)
               values (%(id)s, %(name)s, %(department)s, %(unit)s, %(diet)s, %(allergens)s, %(possibleAllergens)s)
               on conflict (id) do update set name = excluded.name, department = excluded.department,
                 unit = excluded.unit, diet = excluded.diet, allergens = excluded.allergens,
                 possible_allergens = excluded.possible_allergens""",
            catalog["ingredients"],
        )
        cursor.execute("delete from recipes where not id = any(%s)", ([r["id"] for r in catalog["recipes"]],))
        cursor.executemany(
            """insert into recipes (id, title, cuisine, kind, servings, total_minutes, difficulty, diet, allergens,
                 possible_allergens, source_url, source_license, verified, payload)
               values (%(id)s, %(title)s, %(cuisine)s, %(kind)s, %(servings)s, %(totalMinutes)s, %(difficulty)s,
                 %(diet)s, %(allergens)s, %(possibleAllergens)s, %(url)s, %(license)s, %(verified)s, %(payload)s)
               on conflict (id) do update set title = excluded.title, cuisine = excluded.cuisine,
                 kind = excluded.kind, servings = excluded.servings, total_minutes = excluded.total_minutes,
                 difficulty = excluded.difficulty, diet = excluded.diet, allergens = excluded.allergens,
                 possible_allergens = excluded.possible_allergens, source_url = excluded.source_url,
                 source_license = excluded.source_license, verified = excluded.verified, payload = excluded.payload""",
            [{**r, "url": r["source"]["url"], "license": r["source"]["license"], "payload": Jsonb(r)}
             for r in catalog["recipes"]],
        )


def load_open_data(connection: Connection, stores: dict, products: dict) -> None:
    with connection.cursor() as cursor:
        cursor.executemany(
            """insert into chains (id, name, website) values (%s, %s, %s)
               on conflict (id) do update set name = excluded.name, website = excluded.website""",
            [(c.id, c.name, c.website) for c in CHAINS.values()],
        )
        cursor.execute("delete from stores")
        with cursor.copy(
            "copy stores (id, chain_id, name, address, city, postcode, lat, lon, source, source_release) from stdin"
        ) as copy:
            for row in stores["rows"]:
                copy.write_row([*row, stores["source"], stores["release"]])
        cursor.executemany(
            """insert into products (ean, name, brand, amount, unit, ingredient_id, source, source_url, source_updated_on)
               select %(ean)s, %(name)s, %(brand)s, %(amount)s, %(unit)s, i.id, %(source)s, %(source_url)s, %(updated_at)s
               from (values (1)) one left join ingredients i on i.id = %(ingredient_id)s
               on conflict (ean) do update set name = excluded.name, brand = excluded.brand,
                 amount = excluded.amount, unit = excluded.unit, ingredient_id = excluded.ingredient_id,
                 source_updated_on = excluded.source_updated_on""",
            [{**p, "source": products["source"], "source_url": f"https://world.openfoodfacts.org/product/{p['ean']}"}
             for p in products["products"]],
        )
        cursor.executemany(
            """insert into product_chains (ean, chain_id, availability) values (%s, %s, 'declared')
               on conflict (ean, chain_id) do nothing""",
            [(p["ean"], chain) for p in products["products"] for chain in p["chains"]],
        )


def save_prices(connection: Connection, rows: Iterable[PriceObservation]) -> int:
    count = 0
    with connection.cursor() as cursor:
        for row in rows:
            cursor.execute(
                """insert into prices (chain_id, store_ref, ean, ingredient_id, price, amount, unit, observed_on,
                     is_promo, regular_price, valid_from, valid_to, status, source, source_ref)
                   select %s, %s, %s, i.id, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s
                   from (values (1)) one left join ingredients i on i.id = %s
                   where i.id is not null or %s::text is not null
                   on conflict (source, source_ref) do update set price = excluded.price, amount = excluded.amount,
                     unit = excluded.unit, ingredient_id = excluded.ingredient_id, observed_on = excluded.observed_on,
                     is_promo = excluded.is_promo, regular_price = excluded.regular_price,
                     valid_from = excluded.valid_from, valid_to = excluded.valid_to, updated_at = now()""",
                (row.chain, row.store_ref, row.ean, row.price, row.amount, row.unit, row.observed_on, row.is_promo,
                 row.regular_price, row.valid_from, row.valid_to, row.status.value, row.source, row.source_ref,
                 row.ingredient_id, row.ean),
            )
            count += cursor.rowcount
            if row.ean:
                # Un prezzo letto in negozio prova che il prodotto c'era in quella data.
                cursor.execute(
                    """update product_chains set availability = 'verified',
                         verified_on = greatest(verified_on, %s) where ean = %s and chain_id = %s""",
                    (row.observed_on, row.ean, row.chain),
                )
    return count


def delete_old_prices(connection: Connection, before: date) -> int:
    return connection.execute("delete from prices where observed_on < %s", (before,)).rowcount
