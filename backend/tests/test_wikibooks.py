"""Lettura delle pagine di Wikibooks, su una pagina fittizia nello stesso formato."""

import pytest

from app.catalog import build as builder
from app.catalog.build import CatalogError, Draft, build_recipe, load_ingredients
from app.catalog.quantity import italian, italian_minutes, italian_servings, parse_quantity

INGREDIENTS = load_ingredients()
PAGE = """title: Libro di cucina/Ricette/Pasta di prova
revision: 7
timestamp: 2026-01-01T00:00:00Z
---
== Prima ricetta ==
Ingredienti per 6 persone
=== Ingredienti ===
* 600 g di [[Spaghetti]]
== Ricetta [[w:Cucina|romana]] ==
Ingredienti per 4 persone
=== Ingredienti ===
* 400 g di [[w:Pasta|spaghetti]]
* 2 cucchiai di '''olio'''<ref>extravergine</ref>
=== Preparazione ===
Cuocere per una decina di minuti, poi saltare altri 2 minuti.
"""
SOURCE = {
    "name": "Wikibooks", "author": "Contributori", "folder": "wikibooks-it", "title_prefix": "Libro di cucina/Ricette/",
    "recipe_url": "https://example.test/?title={page}&oldid={revision}", "license": "x", "license_url": "x",
    "retrieved_on": "2026-01-01", "notice": "Riscritta.",
}


@pytest.fixture(autouse=True)
def folder(tmp_path, monkeypatch):
    target = tmp_path / "recipes/sources/wikibooks-it"
    target.mkdir(parents=True)
    monkeypatch.setattr(builder, "DATA", tmp_path)
    (target / "prova.wiki").write_text(PAGE, "utf-8")


def _wiki(cooking=(12, ["una decina di minuti", "altri 2 minuti"]), section="Ricetta romana", page="Pasta di prova"):
    draft = Draft(
        "prova", "Prova", "italiana", "primo", origin=("wikibooks-it", page, section), cooking=cooking, steps=["Cuoci."],
        ingredients=[("spaghetti", "400 g di spaghetti", None, None), ("olio-evo", "2 cucchiai di olio", None, None)],
    )
    return build_recipe(draft, "wikibooks-it", SOURCE, INGREDIENTS, {})


def test_reads_the_chosen_section():
    recipe = _wiki()
    assert (recipe["servings"], recipe["cookMinutes"], recipe["prepMinutes"]) == (4, 12, None)
    assert [row["amount"] for row in recipe["ingredients"]] == [400, 30]
    assert recipe["source"]["url"].endswith("Pasta_di_prova&oldid=7") and recipe["source"]["notice"] == "Riscritta."


def test_rejects_times_that_do_not_add_up():
    with pytest.raises(CatalogError, match="citazioni danno"):
        _wiki(cooking=(10, ["una decina di minuti", "altri 2 minuti"]))


@pytest.mark.parametrize("wrong", [{"section": "Ricetta milanese"}, {"page": "Altra pasta"}])
def test_rejects_the_wrong_page_or_section(wrong):
    with pytest.raises(CatalogError):
        _wiki(**wrong)


@pytest.mark.parametrize(("text", "value", "kind"), [
    ("due cucchiai di olio", 30, "ml"), ("1/2 bicchiere di vino", 100, "ml"), ("Tre etti di carne", 300, "g"),
    ("400/500 g di verze", 500, "g"), ("1,5 L di brodo", 1500, "ml"), ("½ kg di riso", 500, "g"), ("2-3 patate", 3, "pz"),
    ("4 dl di panna", 400, "ml"),
])
def test_italian_quantities(text, value, kind):
    result = parse_quantity(italian(text))
    assert (result.kind, result.value) == (kind, pytest.approx(value))


def test_a_little_oil_has_no_dose():
    assert parse_quantity(italian("un po' di olio")) is None


@pytest.mark.parametrize(("text", "minutes"), [
    ("per 20/30 minuti", 30), ("un'ora e mezza", 90), ("un'ora ed un quarto", 75), ("per circa mezz'ora", 30),
    ("una decina di minuti", 10), ("per una dozzina di ore", 720), ("due o tre ore", 180), ("5 minuti per lato", 10),
    ("un paio di minuti", 2), ("un quarto d'ora", 15), ("finché è dorato", None),
])
def test_italian_minutes(text, minutes):
    assert italian_minutes(text) == minutes


@pytest.mark.parametrize(("text", "servings"), [
    ("Ingredienti per 4 persone", 4), ("dosi per 4-6 persone", 4), ("per quattro persone", 4), ("per tutta la famiglia", None),
])
def test_italian_servings(text, servings):
    assert italian_servings(text) == servings
