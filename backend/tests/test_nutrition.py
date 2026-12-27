import csv

import pytest

from app.catalog.build import build, load_ingredients
from app.catalog.nutrition import DATA, NUTRIENTS, Foods

INGREDIENTS = load_ingredients()
FOODS = Foods()


def _recipe(servings=1, **amounts):
    return {"servings": servings, "ingredients": [{"ingredientId": key.replace("_", "-"), "amount": value} for key, value in amounts.items()]}


def test_every_ingredient_has_a_food_that_matches_the_extract():
    with (DATA / "usda-sr-legacy.csv").open(encoding="utf-8", newline="") as file:
        names = {row["fdc_id"]: row["description"] for row in csv.DictReader(file)}
    with (DATA / "foods.csv").open(encoding="utf-8", newline="") as file:
        rows = list(csv.DictReader(file, delimiter=";"))
    assert {row["id"] for row in rows} >= {i["id"] for i in build()[0]["ingredients"]}
    for row in rows:
        assert names.get(row["fdc_id"], "") == row["alimento"], row["id"]
        assert row["alimento"] or row["nota"] == "valori trascurabili", row["id"]
        assert not row["parte"] or row["nota"], row["id"]


def test_portion_adds_up_by_hand():
    values, note = FOODS.portion(_recipe(2, spaghetti=200.0, uova=2.0, olio_evo=20.0), INGREDIENTS)
    # USDA per 100 g: pasta secca 371 kcal, uovo 143 kcal (50 g l'uno), olio 884 kcal (0,92 g per ml).
    assert values["kcal"] == pytest.approx(371 + 143 * 0.5 + 884 * 0.092, abs=0.5)
    assert values["protein"] == pytest.approx(13.04 + 12.56 * 0.5, abs=0.1)
    assert note is None


def test_missing_doses():
    assert FOODS.portion(_recipe(spaghetti=100.0, prezzemolo=None, sale=None), INGREDIENTS)[1] is None
    values, note = FOODS.portion(_recipe(spaghetti=100.0, olio_evo=None), INGREDIENTS)
    assert values["fat"] == pytest.approx(1.51 + 10, abs=0.2) and "10 g a porzione: olio extravergine di oliva" in note
    # Il formaggio a piacere o l'olio di frittura cambiano tutto: meglio nessun valore che uno sbagliato.
    assert FOODS.portion(_recipe(spaghetti=100.0, brie=None), INGREDIENTS) == (None, None)
    assert FOODS.portion(_recipe(patate=300.0, olio_semi=500.0), INGREDIENTS) == (None, None)


def test_catalog_values_are_plausible():
    recipes = build()[0]["recipes"]
    known = [r for r in recipes if "nutrition" in r]
    assert len(known) > len(recipes) * 0.8
    for recipe in known:
        values = recipe["nutrition"]
        assert set(values) == set(NUTRIENTS) and min(values.values()) >= 0, recipe["id"]
        energy = 4 * values["protein"] + 4 * values["carbs"] + 9 * values["fat"] + 2 * values["fiber"]
        # L'alcol del vino non sta nei macronutrienti, per questo il margine.
        assert 50 < values["kcal"] < 1700 and abs(values["kcal"] - energy) < 0.2 * values["kcal"] + 40, recipe["id"]
        assert values["sugars"] <= values["carbs"] * 1.1 + 1 and values["saturated"] <= values["fat"], recipe["id"]
