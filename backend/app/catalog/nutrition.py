"""Valori nutrizionali per porzione, stimati dai dati USDA FoodData Central (SR Legacy, pubblico dominio).

`data/nutrition/foods.csv` dice quale alimento USDA corrisponde a ogni ingrediente e quanta parte se ne mangia;
`data/nutrition/usda-sr-legacy.csv` è l'estratto, per 100 g, dei soli alimenti usati.
Per rifare l'estratto: python -m app.catalog.nutrition <cartella con i CSV di SR Legacy>
"""

from __future__ import annotations

import csv
import sys
from pathlib import Path

DATA = Path(__file__).resolve().parents[3] / "data/nutrition"

# Nome nell'app -> identificativo USDA. I carboidrati USDA comprendono le fibre: qui si tolgono, come in etichetta UE.
NUTRIENTS = {
    "kcal": "1008", "protein": "1003", "carbs": "1005", "sugars": "2000", "fat": "1004", "saturated": "1258", "fiber": "1079",
    "calcium": "1087", "iron": "1089", "potassium": "1092", "vitaminC": "1162", "vitaminE": "1109", "vitaminB6": "1175",
    "vitaminA": "1106", "vitaminD": "1114", "vitaminB12": "1178", "folate": "1177",
}
GRAMS_PER_ML = {"olio": 0.92, "sciroppo": 1.32}
GRAMS_PER_PIECE = {"uova": 50.0}

# Senza dose nella fonte: gli alimenti poco calorici non si contano, i condimenti valgono un cucchiaio a porzione,
# e per tutto il resto i valori della ricetta non si pubblicano.
LIGHT_KCAL = 100
SPOON_GRAMS = 10
SPOONED = ("olio", "burro", "parmigiano", "grana-padano", "pecorino", "caciocavallo", "farina-00", "pangrattato")
# Oltre questa quantità l'olio è di frittura e non si sa quanto ne resta nel piatto.
FRYING_GRAMS = 35


class Foods:
    def __init__(self, folder: Path = DATA):
        with (folder / "usda-sr-legacy.csv").open(encoding="utf-8", newline="") as file:
            values = {row["fdc_id"]: row for row in csv.DictReader(file)}
        self.per_gram: dict[str, dict[str, float] | None] = {}
        with (folder / "foods.csv").open(encoding="utf-8", newline="") as file:
            for row in csv.DictReader(file, delimiter=";"):
                share = float(row["parte"] or 1)
                food = values[row["fdc_id"]] if row["fdc_id"] else None
                self.per_gram[row["id"]] = {key: float(food[key]) * share / 100 for key in NUTRIENTS} if food else None

    def grams(self, ingredient: dict, amount: float) -> float:
        if ingredient["unit"] == "pz":
            return amount * GRAMS_PER_PIECE[ingredient["id"]]
        if ingredient["unit"] == "ml":
            return amount * next((value for start, value in GRAMS_PER_ML.items() if ingredient["id"].startswith(start)), 1.0)
        return amount

    def portion(self, recipe: dict, ingredients: dict) -> tuple[dict[str, float] | None, str | None]:
        """Valori di una porzione e la nota sulle dosi presunte, oppure niente se la fonte non basta."""
        total = dict.fromkeys(NUTRIENTS, 0.0)
        assumed: list[str] = []
        frying = 0.0
        for row in recipe["ingredients"]:
            ingredient = ingredients[row["ingredientId"]]
            food = self.per_gram[ingredient["id"]]
            if food is None:
                continue
            if row["amount"] is not None:
                grams = self.grams(ingredient, row["amount"]) / recipe["servings"]
            elif ingredient["id"].startswith(SPOONED):
                grams = SPOON_GRAMS
                assumed.append(ingredient["name"].split(" (")[0].lower())
            elif food["kcal"] * 100 <= LIGHT_KCAL or ingredient["department"] == "Spezie":
                continue
            else:
                return None, None
            if ingredient["id"].startswith("olio"):
                frying += grams
            for key, value in food.items():
                total[key] += value * grams
        if frying > FRYING_GRAMS:
            return None, None
        names = ", ".join(dict.fromkeys(assumed))
        note = f"Senza dose nella fonte, contati {SPOON_GRAMS} g a porzione: {names}." if names else None
        return {key: round(value, 2) for key, value in total.items()}, note


def extract(source: Path, folder: Path = DATA) -> int:
    with (folder / "foods.csv").open(encoding="utf-8", newline="") as file:
        wanted = {row["fdc_id"]: row["alimento"] for row in csv.DictReader(file, delimiter=";") if row["fdc_id"]}
    with (source / "food.csv").open(encoding="utf-8", newline="") as file:
        names = {row["fdc_id"]: row["description"] for row in csv.DictReader(file) if row["fdc_id"] in wanted}
    if wrong := {key for key, name in wanted.items() if names.get(key) != name}:
        raise SystemExit(f"alimenti che non corrispondono: {sorted(wrong)}")
    keys = {number: key for key, number in NUTRIENTS.items()}
    values: dict[str, dict[str, float]] = {key: dict.fromkeys(NUTRIENTS, 0.0) for key in names}
    with (source / "food_nutrient.csv").open(encoding="utf-8", newline="") as file:
        for row in csv.DictReader(file):
            if row["fdc_id"] in names and row["nutrient_id"] in keys:
                values[row["fdc_id"]][keys[row["nutrient_id"]]] = float(row["amount"])
    with (folder / "usda-sr-legacy.csv").open("w", encoding="utf-8", newline="") as file:
        writer = csv.writer(file, lineterminator="\n")
        writer.writerow(["fdc_id", "description", *NUTRIENTS])
        for key in sorted(names, key=int):
            row = values[key]
            row["carbs"] = round(max(row["carbs"] - row["fiber"], 0), 2)
            writer.writerow([key, names[key], *(f"{row[name]:g}" for name in NUTRIENTS)])
    return len(names)


if __name__ == "__main__":
    print(f"{extract(Path(sys.argv[1]))} alimenti estratti")
