"""Open Prices e listini CSV. Tutte le risposte sono simulate: nessuna rete."""

import csv
from datetime import date

import httpx
import pytest

from app.catalog.build import DATA
from app.connectors import CHAINS
from app.connectors.sources import authorised_csv, open_prices
from app.connectors.sources.openfoodfacts import load_mapping
from app.worker import import_file, ingredient_units, sync

TODAY = date(2026, 12, 20)
MAPPING = load_mapping(DATA / "ingredients/off_categories.json")
UNITS = ingredient_units()


def item(ident=1, **changes):
    base = {
        "id": ident, "type": "PRODUCT", "product_code": "8076800195057", "price": 0.95, "currency": "EUR",
        "price_is_discounted": False, "price_without_discount": None, "date": "2026-12-10",
        "location": {"osm_name": "Lidl", "osm_brand": "Lidl", "osm_address_city": "Prova"},
        "product": {"product_name": "Spaghetti", "product_quantity": 500, "product_quantity_unit": "g",
                    "categories_tags": MAPPING["spaghetti"]["categories"]},
    }
    return {**base, **changes}


def convert(chain="lidl", **changes):
    return open_prices.normalise(item(**changes), CHAINS[chain], MAPPING, UNITS, TODAY)


def test_observation_is_complete():
    row = convert()
    assert (row.ingredient_id, row.price, row.amount, row.unit) == ("spaghetti", 0.95, 500, "g")
    assert row.status == "verified" and row.observed_on == date(2026, 12, 10) and row.store_ref == "Lidl, Prova"
    assert row.promo_state(TODAY) == "none"


def test_discount_without_expiry_is_never_active():
    row = convert(price_is_discounted=True, price_without_discount=1.29)
    assert row.is_promo and row.regular_price == 1.29 and row.valid_to is None
    assert row.promo_state(TODAY) == "unknown"


@pytest.mark.parametrize("changes", [
    {"price": None}, {"price": 0}, {"price": "NaN"}, {"currency": "CHF"}, {"date": None}, {"date": "2027-01-01"}, {"date": "ieri"},
    {"location": None}, {"location": {"osm_name": "Conad"}}, {"discount_type": "EXPIRES_SOON"}, {"id": None},
    {"product": {"product_name": "Spaghetti", "categories_tags": MAPPING["spaghetti"]["categories"]}},  # formato ignoto
])
def test_incomplete_or_foreign_rows_are_dropped(changes):
    assert convert(**changes) is None


def test_loose_product_by_weight():
    tag = MAPPING["burro"]["categories"][0]
    row = convert(type="CATEGORY", product_code=None, product=None, category_tag=tag, price_per="KILOGRAM", price=8.5)
    assert row.ingredient_id == "burro" and row.amount == 1000 and row.ean is None
    assert convert(type="CATEGORY", product_code=None, product=None, category_tag=tag, price_per=None) is None


def test_every_loose_category_points_to_a_loose_ingredient():
    with (DATA / "ingredients/ingredients.csv").open(encoding="utf-8") as file:
        rows = {row["id"]: row for row in csv.DictReader(file, delimiter=";")}
    assert open_prices.LOOSE
    for tag, ingredient in open_prices.LOOSE.items():
        assert rows[ingredient]["unita"] == "g" and rows[ingredient]["confezioni"] == "sfuso", tag


def test_loose_vegetables_are_recognised():
    row = convert(type="CATEGORY", product_code=None, product=None, category_tag="en:carrots", price_per="KILOGRAM", price=1.58)
    assert (row.ingredient_id, row.amount, row.unit, row.price) == ("carote", 1000, "g", 1.58)
    # Un prezzo al pezzo non è confrontabile con un ingrediente che si misura a peso.
    assert convert(type="CATEGORY", product_code=None, product=None, category_tag="en:carrots", price_per="UNIT") is None


def test_ingredient_outside_the_catalog_does_not_break_the_chain():
    assert "mela" not in UNITS
    assert convert(type="CATEGORY", product_code=None, product=None, category_tag="en:apples", price_per="KILOGRAM") is None
    broken = {"product_name": "Spaghetti", "product_quantity": "boh", "product_quantity_unit": "g", "quantity": "", "categories_tags": []}
    assert convert(product=broken) is None


class Server:
    """Server simulato: conserva le richieste e può fallire per alcune catene."""

    def __init__(self, items=None, broken=(), flaky=0, status=503):
        self.items, self.broken, self.flaky, self.status, self.requests = items or {}, set(broken), flaky, status, []

    def __call__(self, request: httpx.Request) -> httpx.Response:
        self.requests.append(request)
        name = request.url.params["location__osm_name__like"]
        if self.flaky > 0:
            self.flaky -= 1
            return httpx.Response(429)
        if name in self.broken:
            return httpx.Response(self.status)
        rows, page = self.items.get(name, []), int(request.url.params["page"])
        chunk = rows[(page - 1) * 100: page * 100]
        return httpx.Response(200, json={"items": chunk, "page": page, "pages": -(-len(rows) // 100) or 1,
                                         "size": 100, "total": len(rows)})

    def client(self):
        return open_prices.OpenPricesClient("https://prova.test", httpx.MockTransport(self), sleep=lambda _: None)


def test_client_pages_filters_and_retries():
    server = Server({"Lidl": [item(i) for i in range(1, 251)]}, flaky=2)
    rows = list(server.client().prices(CHAINS["lidl"], TODAY))
    assert len(rows) == 250 and len(server.requests) == 5
    params = server.requests[-1].url.params
    assert params["location__osm_address_country_code"] == "IT" and params["duplicate_of__isnull"] == "true"
    assert params["date__gte"] == "2026-06-23"
    assert "@" not in server.requests[-1].headers["user-agent"]


@pytest.mark.parametrize("response", [httpx.Response(403), httpx.Response(200, text="<html>"), httpx.Response(200, json={})])
def test_client_reports_unusable_answers(response):
    client = open_prices.OpenPricesClient("https://prova.test", httpx.MockTransport(lambda _: response), lambda _: None)
    with pytest.raises(open_prices.SourceError):
        list(client.prices(CHAINS["lidl"], TODAY))


def test_client_survives_network_failure():
    def fail(request):
        raise httpx.ConnectError("rete assente", request=request)

    client = open_prices.OpenPricesClient("https://prova.test", httpx.MockTransport(fail), lambda _: None)
    with pytest.raises(open_prices.SourceError, match="non raggiungibile"):
        list(client.prices(CHAINS["lidl"], TODAY))


@pytest.mark.parametrize("broken", sorted(CHAINS))
def test_one_broken_chain_does_not_stop_the_others(database, clean_prices, broken):
    items = {c.name: [item(n, location={"osm_name": c.name})] for n, c in enumerate(CHAINS.values(), 1)}
    results = sync(database, list(CHAINS), TODAY, Server(items, broken=[CHAINS[broken].name]).client())
    assert results == {chain: chain != broken for chain in CHAINS}
    with database.session("anon") as connection:
        saved = {r["chain_id"] for r in connection.execute("select distinct chain_id from prices")}
        runs = {r["chain_id"]: r for r in connection.execute("select * from sync_runs")}
    assert saved == set(CHAINS) - {broken}
    assert runs[broken]["status"] == "error" and "503" in runs[broken]["error"]


def test_sync_is_idempotent_and_updates(database, clean_prices):
    for price in (0.95, 1.05):
        sync(database, ["lidl"], TODAY, Server({"Lidl": [item(7, price=price)]}).client())
    with database.session("anon") as connection:
        rows = connection.execute("select price from prices").fetchall()
    assert [float(r["price"]) for r in rows] == [1.05]


def test_old_prices_are_removed(database, clean_prices):
    sync(database, ["lidl"], TODAY, Server({"Lidl": [item(1)]}).client())
    sync(database, ["lidl"], date(2028, 1, 1), Server().client())
    with database.session("anon") as connection:
        assert connection.execute("select count(*) n from prices").fetchone()["n"] == 0


HEADER = "ean;ingrediente;prezzo;quantita;unita;rilevato_il;offerta;prezzo_pieno;valida_dal;valida_al;riferimento"


def read(*rows):
    return authorised_csv.read([HEADER, *rows], "lidl", "Listino di prova", UNITS, TODAY)


def test_csv_with_declared_promotion():
    row, = read(";burro;1.99;250;g;2026-12-18;si;2.59;2026-12-18;2026-12-24;A1")
    assert row.promo_state(TODAY) == "active" and row.promo_state(date(2026, 12, 25)) == "expired"


@pytest.mark.parametrize("row", [
    ";burro;0;250;g;2026-12-18;no;;;;A1", ";burro;1.99;250;ml;2026-12-18;no;;;;A1", ";nulla;1;1;g;2026-12-18;no;;;;A1",
    ";;1;1;g;2026-12-18;no;;;;A1", ";burro;1;1;g;2027-12-18;no;;;;A1", ";burro;1;1;g;2026-12-18;forse;;;;A1",
    ";burro;1;1;g;2026-12-18;si;;2026-12-24;2026-12-18;A1", ";burro;1;1;g;2026-12-18;no;;;;", "123;;1;1;g;2026-12-18;no;;;;A1",
])
def test_csv_rejects_the_whole_file(row):
    with pytest.raises(authorised_csv.ImportFileError, match="riga 3"):
        read(";burro;1.99;250;g;2026-12-18;no;;;;OK", row)


def test_csv_import_reaches_the_database(database, clean_prices, tmp_path):
    path = tmp_path / "listino.csv"
    path.write_text(f"{HEADER}\n;burro;1.99;250;g;2026-12-18;no;;;;A1\n", "utf-8")
    assert import_file(database, "conad", path, "Listino di prova", TODAY) == 1
    with database.session("anon") as connection:
        assert connection.execute("select source from prices").fetchone()["source"] == "Listino di prova"

