"""Ogni connettore è verificato separatamente. I luoghi e i prodotti qui sotto sono dati di prova."""

import json
import re
import tomllib
from datetime import date

import pytest

from app.catalog.build import DATA, ROOT
from app.connectors import CHAINS
from app.connectors.base import Availability, Capability, PriceObservation, PriceStatus
from app.connectors.sources import openfoodfacts, overture
from app.connectors.sources.openfoodfacts import load_mapping, match_ingredient, parse_package, valid_ean

ACCEPTED = {
    "esselunga": ["Esselunga", "Esselunga di Viale Papiniano", "ESSELUNGA Bologna"],
    "lidl": ["Lidl", "LIDL Italia", "Lidl Torino"],
    "eurospin": ["Eurospin", "EuroSpin Catania", "Euro Spin"],
    "conad": ["Conad", "Conad City", "Conad Superstore", "Spazio Conad"],
    "coop": ["Coop", "Ipercoop", "InCoop", "Coop San Donato"],
    "aldi": ["ALDI", "Aldi San Giuliano Milanese"],
    "md": ["MD", "MD S.p.A.", "MD Discount", "Supermercato MD"],
}
REJECTED = {
    "esselunga": ["La Esse", "Cantiere Esselunga", "Bar Atlantic Esselunga", "Lunga Vita"],
    "lidl": ["Lidl Logistica", "Lido", "Direzione Lidl"],
    "eurospin": ["Eurospin Lazio S.p.a.", "Spin Center", "Eurospin Viaggi"],
    "conad": ["Conad Self 24h", "Parafarmacia Conad", "Pet Store Conad"],
    "coop": ["Enercoop", "Società Cooperativa Agricola", "Coop. Sociale Aurora", "Librerie Coop"],
    "aldi": ["Studio Aldi", "Garibaldi Market", "Despar di Aloiso"],
    "md": ["MD Impianti", "Studio Medico MD", "Dott. Rossi MD", "Mdm Arredi"],
}


def test_registry_has_the_seven_chains():
    assert set(CHAINS) == set(ACCEPTED)


@pytest.mark.parametrize("chain", sorted(ACCEPTED))
class TestEachConnector:
    def test_recognises_its_stores(self, chain):
        for name in ACCEPTED[chain]:
            assert CHAINS[chain].matches_store(name, ""), name

    def test_ignores_other_places(self, chain):
        for name in REJECTED[chain]:
            assert not CHAINS[chain].matches_store(name, ""), name

    def test_never_claims_another_chains_store(self, chain):
        for other, names in ACCEPTED.items():
            if other != chain:
                assert not any(CHAINS[chain].matches_store(name, "") for name in names), other

    def test_brand_alone_is_not_enough(self, chain):
        assert not CHAINS[chain].matches_store("Alimentari Da Mario", CHAINS[chain].name)

    def test_declares_partial_prices(self, chain):
        report = CHAINS[chain].capabilities()
        assert report.prices is Capability.PARTIAL and report.promotions is Capability.PARTIAL
        assert "Non risulta" in report.notes[0]

    def test_product_association(self, chain):
        connector = CHAINS[chain]
        assert connector.carries(f"Bar Sport,{connector.name}", "")
        assert connector.carries("", connector.private_labels[0])
        assert not connector.carries("Carrefour", "Barilla")

    def test_real_dataset_is_populated(self, chain):
        stores = json.loads((DATA / "build/stores.json").read_text("utf-8"))
        rows = [r for r in stores["rows"] if r[1] == chain]
        assert len(rows) > 150
        assert all(CHAINS[chain].matches_store(r[2], "") for r in rows)
        assert all(35 < r[6] < 48 and 6 < r[7] < 19 for r in rows)
        assert len({r[0] for r in rows}) == len(rows)


def _place(name, lat=45.0, lon=9.0, **extra):
    return {"id": name + str(lat), "names": {"primary": name}, "basic_category": "food_and_beverage_store", "confidence": 0.9,
            "addresses": [{"freeform": f"Via {lat}", "locality": "Prova", "postcode": "20100", "country": "IT"}],
            "bbox": [lon, lat], **extra}


@pytest.mark.parametrize(("raw", "clean"), [
    ("5 Via Andrea Solari", "Via Andrea Solari, 5"),
    ("2/a Via Torraccio di Torrenova,", "Via Torraccio di Torrenova, 2/a"),
    ("157, 159, 161 Viale Aldo Moro", "Viale Aldo Moro, 157, 159, 161"),
    ("95/M Via Romagna", "Via Romagna, 95/M"),
    ("Via Archimede n. 81", "Via Archimede, 81"),
    ("Viale Liegi, 18", "Viale Liegi, 18"),
    ("Via 25 Aprile, 3", "Via 25 Aprile, 3"),
    ("31 Aurelia Levante", "31 Aurelia Levante"),
    ("", ""),
])
def test_addresses_are_written_the_italian_way(raw, clean):
    assert overture.italian_address(raw) == clean


def test_overture_filters_closed_and_duplicate_places():
    places = [
        _place("Lidl"), _place("Lidl", lat=45.0005),  # a circa 55 m: stesso negozio
        _place("Lidl", lat=45.1),
        _place("Lidl", lat=45.2, operating_status="permanently_closed"),
        _place("Lidl", lat=45.3, confidence=0.2),
        _place("Lidl", lat=45.4, basic_category="gas_station"),
        _place("Lidl (chiuso)", lat=45.5),
    ]
    stores = overture.normalise(places, CHAINS["lidl"], "prova")
    assert [s.lat for s in stores] == [45.0, 45.1]


def test_distance():
    assert overture.distance_km(45.4642, 9.19, 41.9028, 12.4964) == pytest.approx(477, abs=3)  # Milano-Roma


@pytest.mark.parametrize(("code", "ok"), [
    ("8076800195057", True), ("8076800195058", False), ("20000012", False), ("abc", False), ("", False), ("123", False),
])
def test_ean_check_digit(code, ok):
    assert valid_ean(code) is ok


@pytest.mark.parametrize(("text", "result"), [
    ("500 g", (500, "g")), ("1,5 L", (1500, "ml")), ("3 x 80 g", (240, "g")), ("6 uova", (6, "pz")), ("", None), ("grande", None),
])
def test_package_size(text, result):
    assert parse_package(text) == result


def test_category_alone_does_not_map_a_product():
    mapping = load_mapping(DATA / "ingredients/off_categories.json")
    tags = set(mapping["sale"]["categories"])
    assert match_ingredient("Sale marino fino", tags, mapping) == "sale"
    assert match_ingredient("Sale lavastoviglie", tags, mapping) is None


def test_product_availability_stays_declared():
    mapping, row = load_mapping(DATA / "ingredients/off_categories.json"), {
        "code": "8076800195057", "product_name": "Spaghetti", "stores": "Lidl", "brands": "Prova", "quantity": "500 g",
        "categories_tags": ",".join(json.loads((DATA / "ingredients/off_categories.json").read_text())["spaghetti"]["categories"]),
        "last_modified_t": "1700000000",
    }
    product = openfoodfacts.normalise(row, CHAINS.values(), mapping, {k: "g" for k in mapping})
    assert product.ingredient_id == "spaghetti" and product.chains == ("lidl",)
    assert product.availability is Availability.DECLARED
    assert openfoodfacts.normalise({**row, "code": "8076800195058"}, CHAINS.values(), mapping, {}) is None


def test_products_dataset():
    data = json.loads((DATA / "build/products.json").read_text("utf-8"))
    ingredients = {i["id"]: i for i in json.loads((DATA / "build/catalog.json").read_text("utf-8"))["ingredients"]}
    assert "ODbL" in data["license"] and data["attribution"]
    for product in data["products"]:
        assert valid_ean(product["ean"]) and product["availability"] == "declared" and product["amount"] > 0
        if product["ingredient_id"] in ingredients:
            assert product["unit"] == ingredients[product["ingredient_id"]]["unit"]


@pytest.mark.parametrize(("promo", "start", "end", "state"), [
    (False, None, None, "none"), (True, None, None, "unknown"), (True, None, date(2026, 5, 9), "expired"),
    (True, date(2026, 5, 1), date(2026, 5, 10), "active"), (True, date(2026, 5, 11), date(2026, 5, 20), "unknown"),
])
def test_promo_state(promo, start, end, state):
    price = PriceObservation("lidl", None, "burro", 2, 250, "g", "EUR", date(2026, 5, 1), promo, None, start, end,
                             PriceStatus.VERIFIED, "prova", "1", None)
    assert price.promo_state(date(2026, 5, 10)) == state
    assert price.unit_price == 0.008


def test_version_is_consistent():
    declared = {
        "backend": tomllib.loads((ROOT / "backend/pyproject.toml").read_text())["project"]["version"],
        "api": re.search(r'version="([\d.]+)"', (ROOT / "backend/app/main.py").read_text())[1],
        "android": re.search(r'versionName = "([\d.]+)"', (ROOT / "android/app/build.gradle.kts").read_text())[1],
        "novità": re.search(r"^## \[([\d.]+)\]", (ROOT / "CHANGELOG.md").read_text(encoding="utf-8"), re.MULTILINE)[1],
    }
    assert len(set(declared.values())) == 1, declared
