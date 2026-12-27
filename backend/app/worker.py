"""Processo di sincronizzazione.

  python -m app.worker load                      carica catalogo, negozi e prodotti
  python -m app.worker sync [--chain lidl]       legge i prezzi da Open Prices
  python -m app.worker run --every-hours 24      ripete la sincronizzazione
  python -m app.worker import --chain X --file listino.csv --source "Listino X, uso autorizzato il ..."

Ogni catena è isolata: un errore viene registrato in sync_runs e le altre proseguono.
"""

from __future__ import annotations

import argparse
import json
import logging
import time
from datetime import date, timedelta
from pathlib import Path

from app.catalog.build import DATA
from app.config import get_settings
from app.connectors import CHAINS
from app.connectors.base import ChainConnector
from app.connectors.sources import authorised_csv, open_prices
from app.connectors.sources.openfoodfacts import load_mapping
from app.db import Database
from app.observability import configure
from app.store import delete_old_prices, load_catalog, load_open_data, save_prices

KEEP_PRICES_DAYS = 365
log = logging.getLogger("app.worker")


def _read(name: str) -> dict:
    return json.loads((DATA / "build" / name).read_text("utf-8"))


def ingredient_units() -> dict[str, str]:
    return {i["id"]: i["unit"] for i in _read("catalog.json")["ingredients"]}


def load(database: Database) -> None:
    with database.session("service_role") as connection:
        load_catalog(connection, _read("catalog.json"))
        load_open_data(connection, _read("stores.json"), _read("products.json"))
    log.info("dati caricati")


def _start(database: Database, chain: str, source: str) -> int:
    with database.session("service_role") as connection:
        return connection.execute(
            "insert into sync_runs (chain_id, source, status) values (%s, %s, 'running') returning id", (chain, source),
        ).fetchone()["id"]


def _finish(database: Database, run_id: int, items: int, error: str | None) -> None:
    with database.session("service_role") as connection:
        connection.execute(
            "update sync_runs set finished_at = now(), status = %s, items = %s, error = %s where id = %s",
            ("error" if error else "ok", items, error, run_id),
        )


def sync_chain(database: Database, client: open_prices.OpenPricesClient, connector: ChainConnector,
               today: date) -> bool:
    run_id, items, problem = _start(database, connector.id, open_prices.SOURCE), 0, None
    try:
        units = ingredient_units()
        mapping = {k: v for k, v in load_mapping(DATA / "ingredients/off_categories.json").items() if k in units}
        rows = [r for item in client.prices(connector, today)
                if (r := open_prices.normalise(item, connector, mapping, units, today))]
        with database.session("service_role") as connection:
            items = save_prices(connection, rows)
    except open_prices.SourceError as error:
        problem = str(error)
        log.warning("sincronizzazione non riuscita", extra={"fields": {"chain": connector.id, "error": problem}})
    except Exception as error:  # l'errore di una catena non deve fermare le altre
        problem = f"{type(error).__name__}"
        log.exception("errore imprevisto", extra={"fields": {"chain": connector.id}})
    _finish(database, run_id, items, problem)
    log.info("catena elaborata", extra={"fields": {"chain": connector.id, "items": items, "ok": problem is None}})
    return problem is None


def sync(database: Database, chains: list[str], today: date | None = None,
         client: open_prices.OpenPricesClient | None = None) -> dict[str, bool]:
    today = today or date.today()
    client = client or open_prices.OpenPricesClient(get_settings().open_prices_url)
    try:
        results = {chain: sync_chain(database, client, CHAINS[chain], today) for chain in chains}
    finally:
        client.close()
    with database.session("service_role") as connection:
        delete_old_prices(connection, today - timedelta(days=KEEP_PRICES_DAYS))
    return results


def import_file(database: Database, chain: str, path: Path, source: str, today: date | None = None) -> int:
    with path.open(encoding="utf-8-sig", newline="") as handle:
        rows = authorised_csv.read(handle, chain, source, ingredient_units(), today or date.today())
    run_id = _start(database, chain, source)
    try:
        with database.session("service_role") as connection:
            items = save_prices(connection, rows)
    except Exception as error:
        _finish(database, run_id, 0, type(error).__name__)
        raise
    _finish(database, run_id, items, None)
    return items


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("load")
    for name in ("sync", "run"):
        command = commands.add_parser(name)
        command.add_argument("--chain", choices=sorted(CHAINS), action="append")
        if name == "run":
            command.add_argument("--every-hours", type=float, default=24)
    importer = commands.add_parser("import")
    importer.add_argument("--chain", choices=sorted(CHAINS), required=True)
    importer.add_argument("--file", type=Path, required=True)
    importer.add_argument("--source", required=True, help="chi fornisce il listino e con quale autorizzazione")
    args = parser.parse_args()

    settings = get_settings()
    configure(settings)
    database = Database(settings.database_url.get_secret_value(), max_size=2)
    database.open()
    try:
        if args.command == "load":
            load(database)
        elif args.command == "import":
            print(f"Prezzi importati: {import_file(database, args.chain, args.file, args.source)}")
        else:
            chains = args.chain or list(CHAINS)
            while True:
                results = sync(database, chains)
                if args.command == "sync":
                    return 0 if all(results.values()) else 1
                time.sleep(max(args.every_hours, 1) * 3600)
    finally:
        database.close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
