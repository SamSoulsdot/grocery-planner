"""Lettura deterministica delle quantità scritte nelle fonti delle ricette.

Regole: gli intervalli usano il valore più alto (si compra abbastanza), le misure
metriche dichiarate dalla fonte hanno la precedenza su tazze e once.
Le fonti in italiano passano da ``italian``, che riporta parole e intervalli a cifre.
"""

from __future__ import annotations

import re
from dataclasses import dataclass

ML_PER_CUP = 240.0
ML = {
    "cup": ML_PER_CUP, "cups": ML_PER_CUP,
    "tbsp": 15.0, "tbsp.": 15.0, "tblsp": 15.0, "tablespoon": 15.0, "tablespoons": 15.0,
    "tsp": 5.0, "tsp.": 5.0, "teaspoon": 5.0, "teaspoons": 5.0, "teapsoon": 5.0,
    "quart": 946.0, "ml": 1.0, "milliliters": 1.0, "l": 1000.0, "liter": 1000.0, "liters": 1000.0,
    "dl": 100.0, "cl": 10.0, "litro": 1000.0, "litri": 1000.0,
    "cucchiaio": 15.0, "cucchiai": 15.0, "cucchiaino": 5.0, "cucchiaini": 5.0,
    "bicchiere": 200.0, "bicchieri": 200.0, "tazza": ML_PER_CUP, "tazze": ML_PER_CUP,
}
GRAMS = {
    "g": 1.0, "grams": 1.0, "gram": 1.0, "kg": 1000.0,
    "oz": 28.35, "ounce": 28.35, "ounces": 28.35,
    "lb": 453.6, "lbs": 453.6, "pound": 453.6, "pounds": 453.6,
    "gr": 1.0, "grammi": 1.0, "hg": 100.0, "etto": 100.0, "etti": 100.0,
}
_METRIC = {
    "g", "grams", "gram", "kg", "ml", "milliliters", "l", "liter", "liters", "dl",
    "gr", "grammi", "hg", "etto", "etti", "cl", "litro", "litri",
}
# Misure casalinghe che la fonte non definisce: la scheda deve dire quanto valgono.
HOUSEHOLD = {
    "bicchier": "1 bicchiere calcolato da 200 ml",
    "tazza": "1 tazza calcolata da 240 ml", "tazze": "1 tazza calcolata da 240 ml",
}
_UNICODE = {"½": " 1/2", "¼": " 1/4", "¾": " 3/4", "⅓": " 1/3", "⅔": " 2/3", "⁄": "/", "–": "-", "~": " "}

_NUM = r"(?:\d+\s+\d+/\d+|\d+/\d+|\d+(?:[.,]\d+)?)"
_RANGE = rf"(?P<a>{_NUM})(?:\s*(?:-|to|or)\s*(?P<b>{_NUM}))?"
_UNITS = "|".join(sorted((re.escape(u) for u in {*ML, *GRAMS}), key=len, reverse=True))
_QTY = re.compile(rf"(?<![\w/.]){_RANGE}\s*-?\s*(?P<unit>{_UNITS})?(?![\w/])", re.IGNORECASE)
_MULT = re.compile(rf"(?P<n>\d+)\s*x\s*(?P<v>{_NUM})\s*(?P<unit>{_UNITS})\b", re.IGNORECASE)


@dataclass(frozen=True)
class Quantity:
    value: float
    kind: str  # "g" | "ml" | "pz"


def to_float(text: str) -> float:
    total = 0.0
    for part in text.replace(",", ".").split():
        if "/" in part:
            num, den = part.split("/")
            total += float(num) / float(den)
        else:
            total += float(part)
    return total


def normalise(text: str) -> str:
    for source, target in _UNICODE.items():
        text = text.replace(source, target)
    return re.sub(r"\s+", " ", text.replace("\t", " ")).strip()


def _to_quantity(value: float, unit: str | None) -> Quantity:
    if unit is None:
        return Quantity(value, "pz")
    unit = unit.lower()
    if unit in GRAMS:
        return Quantity(value * GRAMS[unit], "g")
    return Quantity(value * ML[unit], "ml")


def parse_quantity(fragment: str) -> Quantity | None:
    """Restituisce la quantità della riga, oppure None se la fonte non la indica."""
    text = normalise(fragment)
    mult = _MULT.search(text)
    if mult:
        return _to_quantity(int(mult["n"]) * to_float(mult["v"]), mult["unit"])
    matches = list(_QTY.finditer(text))
    if not matches:
        return None
    metric = [m for m in matches if m["unit"] and m["unit"].lower() in _METRIC]
    chosen = metric[0] if metric else next((m for m in matches if m["unit"]), matches[0])
    values = [to_float(chosen["a"])]
    if chosen["b"]:
        values.append(to_float(chosen["b"]))
    return _to_quantity(max(values), chosen["unit"])


_NUMBER_WORDS = {
    "uno": "1", "una": "1", "un": "1", "mezzo": "1/2", "mezza": "1/2", "due": "2", "tre": "3",
    "quattro": "4", "cinque": "5", "sei": "6", "sette": "7", "otto": "8", "dieci": "10",
}
_WORD = re.compile(rf"\b(?:{'|'.join(_NUMBER_WORDS)})\b(?!\s+po\b)", re.IGNORECASE)


def italian(text: str) -> str:
    """Numeri in lettere e intervalli scritti all'italiana, riportati a cifre."""
    text = _WORD.sub(lambda match: _NUMBER_WORDS[match[0].lower()], normalise(text))
    text = re.sub(r"(\d)\s+o\s+(?=\d)", r"\1-", text)
    # "320/350 g" è un intervallo, "1/2 bicchiere" una frazione.
    return re.sub(r"\b(\d{2,})\s*/\s*(\d{2,})\b", r"\1-\2", text)


_DURATION_WORDS = (
    (r"un[' ]?ora (?:ed?|,) un quarto", "75 min"), (r"un[' ]?ora (?:ed?|,) mezza", "90 min"),
    (r"(?:mezz|mezza )'?\s?ora", "30 min"), (r"un quarto d'ora", "15 min"), (r"un'\s?ora", "60 min"),
    (r"una decina di minuti", "10 min"), (r"un paio di minuti", "2 min"), (r"un minuto", "1 min"),
    (r"una dozzina di (?=ore|minuti)", "12 "),
)
_IT_TIME = re.compile(
    rf"(?P<a>{_NUM})\s*(?:(?:-|/|o)\s*(?P<b>{_NUM})\s*)?(?P<unit>min\w*|'|or[ae]|h)(?!\w)", re.IGNORECASE,
)


def italian_minutes(text: str) -> int | None:
    """Durata citata in un passaggio italiano. Gli intervalli valgono il massimo; "per lato" raddoppia."""
    text = normalise(text).replace("’", "'")
    for pattern, value in _DURATION_WORDS:
        text = re.sub(pattern, value, text, flags=re.IGNORECASE)
    match = _IT_TIME.search(italian(text))
    if not match:
        return None
    value = max(to_float(match["a"]), to_float(match["b"]) if match["b"] else 0)
    minutes = value * (60 if match["unit"].lower().startswith(("or", "h")) else 1)
    return round(minutes * (2 if re.search(r"per (?:lato|parte)", text, re.IGNORECASE) else 1))


_IT_SERVINGS = re.compile(r"(\d+)\s*(?:(?:-|/|o)\s*\d+\s*)?(?:persone|persona|porzioni)\b", re.IGNORECASE)


def italian_servings(text: str) -> int | None:
    """Porzioni dichiarate in una pagina italiana; per gli intervalli vale il minimo."""
    match = _IT_SERVINGS.search(italian(text))
    return int(match[1]) if match else None


_HOURS = re.compile(rf"(?P<a>{_NUM})\s*(?:-\s*(?P<b>{_NUM})\s*)?(?:hours?|hrs?|h)\b", re.IGNORECASE)
_MINUTES = re.compile(rf"(?P<a>{_NUM})\s*(?:(?:min\w*\.?)?\s*-\s*(?P<b>{_NUM})\s*)?(?:min\w*|m)\b", re.IGNORECASE)


def parse_minutes(text: str | None) -> int | None:
    """Durata in minuti. Per gli intervalli vale il massimo; la parte dopo '+' è attesa."""
    if not text:
        return None
    text = re.sub(r"(?<=\d)~(?=\d)", "-", text)
    text = normalise(text.split("+")[0].split("(")[0])
    total, found = 0.0, False
    for pattern, factor in ((_HOURS, 60), (_MINUTES, 1)):
        match = pattern.search(text)
        if match:
            found = True
            total += to_float(match["b"] or match["a"]) * factor
    return round(total) if found else None


def parse_servings(text: str | None) -> int | None:
    """Porzioni dichiarate. Per gli intervalli vale il minimo (porzioni più abbondanti)."""
    if not text:
        return None
    match = re.match(r"\s*(\d+)(?:\s*(?:-|/|to)\s*(\d+))?\s*(\+|people|bowls|hearty|\(|$)", normalise(text))
    return int(match[1]) if match else None
