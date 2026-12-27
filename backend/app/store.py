"""Scritture dei dati pubblici, riservate al ruolo service_role."""

from __future__ import annotations

from collections.abc import Iterable
from datetime import date

from psycopg import Connection
from psycopg.types.json import Jsonb

from app.connectors.base import PriceObservation


def load_data(connection: Connection, catalog: dict, stores: dict, products: dict, rules: dict) -> None:
    """Sostituisce i dati aperti in un'unica transazione, con la funzione usata anche su Supabase."""
    parts = [Jsonb(part) for part in (catalog, stores, products, rules)]
    connection.execute("select private.load_data(%s, %s, %s, %s)", parts)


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
