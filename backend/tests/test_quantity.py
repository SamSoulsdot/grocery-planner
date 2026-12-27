import pytest

from app.catalog.quantity import parse_minutes, parse_quantity, parse_servings


@pytest.mark.parametrize(("text", "value", "kind"), [
    ("500g spaghetti", 500, "g"),
    ("1 kg potatoes", 1000, "g"),
    ("1/2 cup milk", 120, "ml"),
    ("2 1/2 cup Milk", 600, "ml"),
    ("½ tsp salt", 2.5, "ml"),
    ("2-3 eggs", 3, "pz"),            # intervallo: si compra per il massimo
    ("2 to 4 tbsp oil", 60, "ml"),
    ("1 lb (450 g) beef", 450, "g"),  # la misura metrica della fonte vince
    ("2 x 400g cans tomatoes", 800, "g"),
    ("1,5 l water", 1500, "ml"),
])
def test_quantities(text, value, kind):
    result = parse_quantity(text)
    assert result.kind == kind
    assert result.value == pytest.approx(value)


@pytest.mark.parametrize("text", ["salt to taste", "a pinch of pepper", "fresh basil"])
def test_missing_dose_is_not_invented(text):
    assert parse_quantity(text) is None


@pytest.mark.parametrize(("text", "minutes"), [
    ("10 min", 10), ("1 hour 30 min", 90), ("20-30 min", 30), ("1.5 hours", 90), ("15 min + 2 hours rest", 15),
    (None, None), ("quick", None),
])
def test_minutes(text, minutes):
    assert parse_minutes(text) == minutes


@pytest.mark.parametrize(("text", "servings"), [("4", 4), ("4-6", 4), ("2 people", 2), ("a lot", None), (None, None)])
def test_servings(text, servings):
    assert parse_servings(text) == servings
