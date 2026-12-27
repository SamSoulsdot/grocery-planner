import hashlib
import json

import pytest

from app.catalog import build as builder
from app.catalog.allergens import mentioned, uncovered
from app.catalog.build import ALLERGENS, DATA, DIET_ORDER, CatalogError, Draft, build, build_recipe, load_ingredients


@pytest.fixture(scope="module")
def catalog():
    result, errors = build()
    assert errors == []
    return result


def test_generated_file_is_up_to_date(catalog):
    assert json.loads((DATA / "build/catalog.json").read_text("utf-8")) == json.loads(json.dumps(catalog))


def test_every_recipe_is_traceable(catalog):
    assert len(catalog["recipes"]) >= 90
    for recipe in catalog["recipes"]:
        source = recipe["source"]
        assert recipe["verified"] and source["url"].startswith("https://") and source["license"]
        assert len(source["sha256"]) == 64 and source["retrievedOn"]
        assert recipe["servings"] > 0 and recipe["totalMinutes"] > 0 and recipe["steps"]
        name = f"wikibooks-it/{recipe['id']}.wiki" if source["id"] == "wikibooks-it" else f"{recipe['id']}.md"
        archived = (DATA / "recipes/sources" / name).read_text("utf-8")
        assert hashlib.sha256(archived.encode()).hexdigest() == source["sha256"], recipe["id"]


def test_adapted_texts_say_what_changed_and_keep_the_license(catalog):
    adapted = [r["source"] for r in catalog["recipes"] if r["source"]["license"] == "CC BY-SA 4.0"]
    assert len(adapted) >= 50
    for source in adapted:
        assert source["author"] and "stessa licenza" in source["notice"] and "oldid=" in source["url"]
        assert source["licenseUrl"].startswith("https://creativecommons.org/licenses/by-sa/4.0/")


def test_there_is_enough_variety(catalog):
    mains = [r for r in catalog["recipes"] if r["kind"] not in {"colazione", "contorno"}]
    assert len(mains) >= 150 and len({r["title"] for r in mains}) == len(mains)
    assert sum(r["cuisine"] == "italiana" for r in mains) >= 60


def test_allergens_and_diet_follow_from_ingredients(catalog):
    ingredients = {i["id"]: i for i in catalog["ingredients"]}
    for recipe in catalog["recipes"]:
        rows = [ingredients[r["ingredientId"]] for r in recipe["ingredients"]]
        certain = {a for row in rows for a in row["allergens"]}
        possible = {a for row in rows for a in row["possibleAllergens"]} - certain
        assert set(recipe["allergens"]) == certain, recipe["id"]
        assert set(recipe["possibleAllergens"]) == possible, recipe["id"]
        assert certain | possible <= set(ALLERGENS)
        assert recipe["diet"] == max((r["diet"] for r in rows), key=DIET_ORDER.index), recipe["id"]


def test_animal_foods_are_never_labelled_vegan(catalog):
    animal = {"latte", "uova", "pesce", "crostacei", "molluschi"}
    for ingredient in catalog["ingredients"]:
        if animal & set(ingredient["allergens"]):
            assert ingredient["diet"] != "vegan", ingredient["id"]
        if {"pesce", "crostacei", "molluschi"} & set(ingredient["allergens"]):
            assert ingredient["diet"] in {"fish", "meat"}, ingredient["id"]
        if ingredient["department"] == "Carne":
            assert ingredient["diet"] == "meat", ingredient["id"]


def test_reference_prices_declare_their_origin(catalog):
    references = {r["id"] for r in catalog["priceReferences"]}
    assert all(i["referencePrice"]["referenceId"] in references for i in catalog["ingredients"])
    assert all(i["referencePrice"]["perUnit"] > 0 for i in catalog["ingredients"])


@pytest.fixture
def source_folder(tmp_path, monkeypatch):
    """Fonte fittizia, usata soltanto per provare i controlli."""
    folder = tmp_path / "recipes/sources"
    folder.mkdir(parents=True)
    monkeypatch.setattr(builder, "DATA", tmp_path)

    def write(ingredients: str, header: str = "- Prep time: 10 min\n- Servings: 2") -> None:
        (folder / "prova.md").write_text(f"{header}\n\n## Ingredients\n\n{ingredients}\n\n## Directions\n\n1. Cook.\n", "utf-8")

    return write


SOURCE = {"name": "Prova", "recipe_url": "https://example.test/{slug}", "license": "x", "license_url": "x", "retrieved_on": "2026-01-01"}


def _build(*rows, steps=("Cuoci.",), **extra):
    draft = Draft("prova", "Prova", "Italiana", "primo", ingredients=list(rows), steps=list(steps), **extra)
    return build_recipe(draft, "prova", SOURCE, load_ingredients_cached(), {})


_REAL = load_ingredients()


def load_ingredients_cached():
    return _REAL


def test_rejects_text_absent_from_source(source_folder):
    source_folder("- 200g spaghetti")
    with pytest.raises(CatalogError, match="non presente nella fonte"):
        _build(("spaghetti", "300g spaghetti", None, None))


def test_rejects_uncovered_source_ingredient(source_folder):
    source_folder("- 200g spaghetti\n- 50g peanuts")
    with pytest.raises(CatalogError, match="non coperta"):
        _build(("spaghetti", "200g spaghetti", None, None))


def test_rejects_undeclared_servings(source_folder):
    source_folder("- 200g spaghetti", header="- Prep time: 10 min")
    with pytest.raises(CatalogError, match="porzioni o tempi"):
        _build(("spaghetti", "200g spaghetti", None, None))


def test_rejects_main_ingredient_without_dose(source_folder):
    source_folder("- chicken breast")
    with pytest.raises(CatalogError, match="senza dose"):
        _build(("petto-pollo", "chicken breast", None, None))


def test_rejects_wrong_mapping_hiding_an_allergen(source_folder):
    source_folder("- 50g butter")
    with pytest.raises(CatalogError, match="allergeni citati"):
        _build(("olio-evo", "50g butter", "=50", "errore voluto"))


def test_rejects_step_that_introduces_an_allergen(source_folder):
    source_folder("- 200g spaghetti")
    with pytest.raises(CatalogError, match="allergeni citati"):
        _build(("spaghetti", "200g spaghetti", None, None), steps=("Servi con parmigiano.",))


@pytest.mark.parametrize(("text", "italian", "found"), [
    ("1 cup coconut milk", False, set()),
    ("3 tbsp peanut butter", False, {"arachidi"}),
    ("2 eggplants", False, set()),
    ("rice flour", False, set()),
    ("2 tbsp soy sauce", False, {"soia", "glutine"}),
    ("latte di cocco e burro", True, {"latte"}),
    ("mescola in padella", True, set()),
])
def test_allergen_words(text, italian, found):
    assert set(mentioned(text, italian=italian)) == found
    assert uncovered(text, found, italian=italian) == {}
