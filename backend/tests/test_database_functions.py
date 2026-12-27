"""Funzioni che su Supabase sostituiscono il backend: documenti, prezzi attuali, caricamento e aggiornamento notturno."""

import json
import uuid
from datetime import date

import psycopg
import pytest
from psycopg.types.json import Jsonb

from app.connectors import CHAINS, build_rules
from app.connectors.sources import open_prices
from app.connectors.sources.openfoodfacts import parse_package
from tests.test_price_sources import MAPPING, TODAY, UNITS, item

COLUMNS = ("chain_id", "store_ref", "ean", "ingredient_id", "price", "amount", "unit", "observed_on", "is_promo",
           "regular_price", "valid_from", "valid_to", "status", "source", "source_ref")


@pytest.fixture
def admin(database_url, database, clean_prices):
    with psycopg.connect(database_url, autocommit=True) as connection:
        connection.execute("truncate extensions.fake_answers, extensions.fake_requests")
        yield connection


def test_rules_file_is_up_to_date():
    assert build_rules.TARGET.read_text("utf-8") == build_rules.build()


# --- Documenti -------------------------------------------------------------------------------------------------------

def save(database, user, base, payload, kind="plan"):
    with database.session("authenticated", user) as connection:
        return connection.execute("select public.save_document(%s, %s, %s) r", (kind, base, Jsonb(payload))).fetchone()["r"]


def test_document_revisions(database, make_user):
    user, _ = make_user()
    first = save(database, user, 0, {"a": 1})
    assert first["saved"] and first["document"]["revision"] == 1 and first["document"]["payload"] == {"a": 1}
    assert save(database, user, 1, {"a": 2})["document"]["revision"] == 2
    for stale in (0, 1, 7):
        answer = save(database, user, stale, {"a": 9})
        assert not answer["saved"] and answer["document"]["payload"] == {"a": 2}
    assert save(database, user, 3, {}, kind="pantry") == {"saved": False, "document": None}


def test_documents_of_two_users_never_meet(database, make_user):
    (anna, _), (bruno, _) = make_user(), make_user()
    save(database, anna, 0, {"di": "anna"})
    assert save(database, bruno, 1, {"di": "bruno"}) == {"saved": False, "document": None}
    save(database, bruno, 0, {"di": "bruno"})
    assert save(database, anna, 5, {})["document"]["payload"] == {"di": "anna"}


def test_saving_needs_an_account(database):
    with pytest.raises(psycopg.errors.InsufficientPrivilege), database.session("anon") as connection:
        connection.execute("select public.save_document('plan', 0, '{}')")


@pytest.mark.parametrize("call", [
    "select private.refresh_open_prices()",
    "select private.load_from_repository('x')", "select * from private.chain_rules", "select private.fetch('https://x', 0)",
])
@pytest.mark.parametrize("role", ["anon", "authenticated"])
def test_reserved_functions(database, call, role):
    with pytest.raises(psycopg.errors.InsufficientPrivilege), \
            database.session(role, str(uuid.uuid4()) if role == "authenticated" else None) as connection:
        connection.execute(call)


# --- Prezzi ----------------------------------------------------------------------------------------------------------

def product(**changes):
    return {**item()["product"], **changes}


def loose(tag, per="KILOGRAM", **changes):
    return {"type": "CATEGORY", "product_code": None, "product": None, "category_tag": tag, "price_per": per, **changes}


VARIANTS = [
    {}, {"price": None}, {"price": 0}, {"price": "NaN"}, {"price": "1.29"}, {"price": -1}, {"currency": "CHF"}, {"date": None},
    {"date": "2027-01-01"}, {"date": "ieri"}, {"date": "2026-02-30"}, {"location": None}, {"discount_type": "EXPIRES_SOON"},
    {"id": None}, {"product_code": None}, {"product_code": ""}, {"product": None},
    {"price_is_discounted": True, "price_without_discount": 1.29}, {"price_without_discount": 1.29}, {"price_is_discounted": None},
    {"product": product(product_quantity=None, quantity="6 x 1,5 l")}, {"product": product(product_quantity=None, quantity="500 gr")},
    {"product": product(product_quantity=None, quantity="0,5 KG e altro")}, {"product": product(product_quantity=0, quantity="50cl")},
    {"product": product(product_quantity="boh", quantity="")}, {"product": product(product_quantity="0.5", product_quantity_unit="kg")},
    {"product": product(product_quantity_unit="oz", quantity="250 g")}, {"product": product(product_quantity=500.0, product_quantity_unit="G")},
    {"product": product(product_name="Spaghetti senza glutine")}, {"product": product(product_name="", categories_tags=None)},
    {"product": product(product_name=None), "product_name": "SPAGHETTI n. 5"}, {"product": product(categories_tags=["en:pastas"])},
    {"product": product(product_name="Uova fresche", quantity="10 uova", product_quantity=None, categories_tags=["en:eggs"])},
    {"product": product(product_name="Farina tipo 0", categories_tags=["en:wheat-flours"])},
    {"product": product(product_name="Farina tipo 00", categories_tags=["en:wheat-flours"])},
    {"product": product(product_name="Noci di cocco", categories_tags=["en:walnuts"])},
    {"product": product(product_name="Panna acida", categories_tags=["en:creams", "en:sour-creams"], product_quantity_unit="ml")},
    {"product": product(product_name="Senape di Digione", categories_tags=["en:mustards", "en:dijon-mustards"])},
    loose("en:carrots"), loose("en:carrots", "UNIT"), loose("en:carrots", None), loose("en:apples"), loose(None),
    loose("en:butters", price=8.5), loose("en:apples", product_code="8076800195057"), loose("en:whole-milks", "LITER"),
    *({"location": {"osm_name": name, "osm_brand": brand, "osm_address_city": city}} for name, brand, city in [
        ("Lidl", None, None), ("LIDL Italia", "Lidl", ""), ("Lidlandia", "Lidl", "Prova"), ("Lidl magazzino", "", "Prova"),
        ("Conad City", "Conad", "Prova"), ("Pet Store Conad", "Conad", "Prova"), ("Euro Spin", "", "Prova"), ("Eurospin S.p.A.", "", ""),
        ("Coop", "Coop", "Prova"), ("Coop. sociale", "", "Prova"), ("Società Coop agricola", "", ""), ("InCoop", "Coop", "Prova"),
        ("Aldi Nord", "ALDI", "Prova"), ("ALDI", "ALDI", "Prova"), ("MD", "MD", "Prova"), ("MD discount", "", ""), ("Dott. MD", "", ""),
        ("Supermercati MD", "MD", "Prova"), ("mdf", "MD", ""), ("Esselunga di Prova", "Esselunga", "Prova"), ("Bar Esselunga", "", ""),
        ("Esselunga Barona", "", "Prova"), ("Il Lidl", "Conad", "Prova")]),
]


@pytest.mark.parametrize("chain", sorted(CHAINS))
def test_database_and_python_read_prices_the_same_way(admin, chain):
    """La regola esiste in Python e in SQL: le due versioni devono dare le stesse righe."""
    # Ogni catena vede sia i casi generici, spostati in un suo negozio, sia tutti i nomi di negozio.
    here = {"osm_name": CHAINS[chain].name, "osm_brand": "", "osm_address_city": "Prova"}
    items = [item(n, **{"location": here, **changes}) for n, changes in enumerate(VARIANTS, 1)]
    items = [{**i, "id": None} if i["id"] is None else i for i in items]
    rows = [r for i in items if (r := open_prices.normalise(i, CHAINS[chain], MAPPING, UNITS, TODAY))]
    expected = {r.source_ref: (r.chain, r.store_ref, r.ean, r.ingredient_id, round(r.price, 3), round(r.amount, 3), r.unit,
                               r.observed_on, r.is_promo, r.regular_price, r.valid_from, r.valid_to, r.status.value,
                               r.source, r.source_ref) for r in rows}
    count = admin.execute("select private.import_open_prices(%s, %s, %s)", (chain, Jsonb(items), TODAY)).fetchone()[0]
    saved = {row[-1]: tuple(float(v) if type(v).__name__ == "Decimal" else v for v in row)
             for row in admin.execute(f"select {', '.join(COLUMNS)} from prices")}
    assert count == len(saved) == len(expected) > 15
    assert saved == expected


@pytest.mark.parametrize("text", ["500 g", "1.5L", "6 x 1,5 l", "6x33cl", "2 kg", "10 uova", "6 pz", "4 pezzi da 100 g", "", "boh",
                                  "1 lt", "750 ML", "g 500", "12 eggs", "100 grammi", "3 x 80 g (240 g)", "1,000 kg"])
def test_package_text(admin, text):
    row = admin.execute("select amount::float, unit from private.package(%s)", (Jsonb({"quantity": text}),)).fetchone()
    assert row == parse_package(text)


def answers(admin, *rows):
    for pattern, status, content in rows:
        admin.execute("insert into extensions.fake_answers (pattern, status, content) values (%s, %s, %s)",
                      (pattern, status, content if isinstance(content, str) else json.dumps(content)))


def refresh(admin, today=TODAY):
    return admin.execute("select private.refresh_open_prices(%s, 0)", (today,)).fetchone()[0]


def page(items, pages=1):
    return {"items": items, "pages": pages}


def test_refresh_reads_every_page_and_retries(admin):
    others = [(f"%like={c.name}&%", 200, page([])) for c in CHAINS.values() if c.id != "lidl"]
    answers(admin, *others, ("%like=Lidl&%page=1", 429, ""), ("%like=Lidl&%page=1", 503, ""),
            ("%like=Lidl&%page=1", 200, page([item(1), item(2)], 2)), ("%like=Lidl&%page=2", 200, page([item(2, price=2), item(3)], 2)))
    assert refresh(admin) == {**dict.fromkeys(CHAINS, 0), "lidl": 4}
    assert [float(p) for p, in admin.execute("select price from prices order by source_ref")] == [0.95, 2, 0.95]
    url = admin.execute("select url from extensions.fake_requests where url like '%Lidl%' limit 1").fetchone()[0]
    assert "address_country_code=IT" in url and "date__gte=2026-06-23" in url and "duplicate_of__isnull=true" in url


@pytest.mark.parametrize(("status", "content", "problem"), [
    (403, "", "HTTP 403"), (200, {}, "cambiato formato"), (200, "<html>", "json"), (None, None, "resolve host"),
])
def test_a_broken_chain_is_undone_and_does_not_stop_the_others(admin, status, content, problem):
    fine = [(f"%like={c.name}&%", 200, page([item(n, location={"osm_name": c.name})]))
            for n, c in enumerate(CHAINS.values(), 10) if c.id != "lidl"]
    # La prima pagina di Lidl è buona, la seconda no: non deve restare un aggiornamento a metà.
    answers(admin, *fine, ("%like=Lidl&%page=1", 200, page([item(1)], 2)), *([("%Lidl%page=2", status, content)] if status else []))
    assert refresh(admin) == {**dict.fromkeys(CHAINS, 1), "lidl": None}
    assert {c for c, in admin.execute("select chain_id from prices")} == set(CHAINS) - {"lidl"}
    run = admin.execute("select status, error, items from sync_runs where chain_id = 'lidl'").fetchone()
    assert run[0] == "error" and problem in run[1] and run[2] == 0


def test_refresh_forgets_old_prices(admin):
    admin.execute("select private.import_open_prices('lidl', %s, %s)", (Jsonb([item(1)]), TODAY))
    refresh(admin, date(2028, 1, 1))
    assert admin.execute("select count(*) from prices").fetchone()[0] == 0


def test_current_prices(admin, database):
    rows = [item(1, date="2026-12-01", price=1), item(2, date="2026-12-10", price=2), item(3, price=3, price_is_discounted=True)]
    admin.execute("select private.import_open_prices('lidl', %s, %s)", (Jsonb([*rows, item(4, product=product(
        product_name="Altro", categories_tags=[]))]), TODAY))
    with database.session("anon") as connection:
        prices = connection.execute("select * from current_prices order by id").fetchall()
    assert [(float(p["price"]), p["isPromo"], p["ingredientId"]) for p in prices] == [(2, False, "spaghetti"), (3, True, "spaghetti")]
    admin.execute("update prices set valid_to = current_date - 1 where is_promo")
    assert admin.execute("select count(*) from current_prices").fetchone()[0] == 1


def test_repository_load_needs_a_precise_commit(admin):
    for reference in ("main", "5c4ae29", "../" + "a" * 40):
        with pytest.raises(psycopg.errors.RaiseException, match="commit"):
            admin.execute("select private.load_from_repository(%s)", (reference,))
    files = {name: (build_rules.DATA / f"build/{name}.json").read_text("utf-8") for name in ("catalog", "stores", "products", "rules")}
    answers(admin, *((f"%/{'a' * 40}/data/build/{name}.json", 200, content) for name, content in files.items()))
    admin.execute("delete from recipes")
    admin.execute("select private.load_from_repository(%s)", ("a" * 40,))
    assert admin.execute("select count(*) from recipes").fetchone()[0] == len(json.loads(files["catalog"])["recipes"])
