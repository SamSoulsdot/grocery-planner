"""Costruisce e verifica il catalogo ricette a partire dalle fonti archiviate.

Una ricetta entra nel catalogo solo se ogni ingrediente, dose, tempo e porzione è
rintracciabile nel testo originale. Uso: ``python -m app.catalog.build [--check]``.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import re
import sys
from dataclasses import dataclass, field
from pathlib import Path
from urllib.parse import quote

from app.catalog.allergens import uncovered
from app.catalog.nutrition import Foods
from app.catalog.quantity import (
    HOUSEHOLD,
    italian,
    italian_minutes,
    italian_servings,
    normalise,
    parse_minutes,
    parse_quantity,
    parse_servings,
)

ROOT = Path(__file__).resolve().parents[3]
DATA = ROOT / "data"
ALLERGENS = (
    "glutine", "crostacei", "uova", "pesce", "arachidi", "soia", "latte", "guscio",
    "sedano", "senape", "sesamo", "solfiti", "lupini", "molluschi",
)
DIET_ORDER = ("vegan", "vegetarian", "fish", "meat")
RENNET = {
    "parmigiano", "pecorino-romano", "gruyere", "appenzeller", "emmental", "pesto", "grana-padano", "pecorino-sardo",
    "casera", "montasio", "caciotta", "caciocavallo", "primosale", "brie", "sottilette",
}
ALCOHOL = {"vino-bianco", "vino-rosso", "sake", "vino-shaoxing", "birra-scura", "birra-frumento", "brandy"}
ORIGINAL_SOURCE = "public-domain-recipes"
# Minuti prudenziali quando la fonte non dichiara la preparazione, come nell'app.
UNKNOWN_PREP = 15
CORE_DEPARTMENTS = {"Carne", "Pesce"}
KINDS = {"primo", "secondo", "piatto_unico", "zuppa", "contorno", "colazione"}


class CatalogError(ValueError):
    """Dato non verificabile rispetto alla fonte."""


@dataclass
class Draft:
    slug: str
    title: str = ""
    cuisine: str = ""
    kind: str = ""
    # Fonte, pagina e, se la pagina contiene più ricette, titolo della sezione.
    origin: tuple[str, str | None, str | None] = (ORIGINAL_SOURCE, None, None)
    preparation: tuple[int, list[str]] | None = None
    rest: tuple[int, str] | None = None
    # Minuti di cottura ricavati dai passaggi, quando il tempo dichiarato li contraddice.
    cooking: tuple[int, list[str]] | None = None
    ingredients: list[tuple[str, str, str | None, str | None]] = field(default_factory=list)
    omitted: list[tuple[str, str]] = field(default_factory=list)
    avoided: dict[str, str] = field(default_factory=dict)
    # Righe dell'elenco che non sono ingredienti, per esempio un consiglio dell'autore.
    remarks: list[str] = field(default_factory=list)
    # Ingredienti che restano in gran parte fuori dal piatto (marinate, infarinature): niente valori per porzione.
    leftover: dict[str, str] = field(default_factory=dict)
    steps: list[str] = field(default_factory=list)


def load_ingredients() -> dict[str, dict]:
    result: dict[str, dict] = {}
    references = json.loads((DATA / "prices/references.json").read_text("utf-8"))["references"]
    with (DATA / "ingredients/ingredients.csv").open(encoding="utf-8") as handle:
        for row in csv.DictReader(handle, delimiter=";"):
            certain = [a for a in row["allergeni"].split(",") if a]
            possible = [a for a in row["possibili"].split(",") if a]
            unknown = set(certain + possible) - set(ALLERGENS)
            if unknown or set(certain) & set(possible):
                raise CatalogError(f"{row['id']}: allergeni non validi {unknown or possible}")
            if row["dieta"] not in DIET_ORDER or row["unita"] not in {"g", "ml", "pz"}:
                raise CatalogError(f"{row['id']}: dieta o unità non valida")
            if row["rif"] not in references:
                raise CatalogError(f"{row['id']}: riferimento prezzo sconosciuto {row['rif']}")
            loose = row["confezioni"] == "sfuso"
            per_base = float(row["prezzo"]) / (1 if row["unita"] == "pz" else 1000)
            result[row["id"]] = {
                "id": row["id"], "name": row["nome"], "department": row["reparto"],
                "unit": row["unita"], "diet": row["dieta"],
                "allergens": certain, "possibleAllergens": possible,
                "pieceAmount": float(row["pezzo"]) if row["pezzo"] else None,
                "density": float(row["densita"]) if row["densita"] else None,
                "loose": loose,
                "packSizes": [] if loose else [float(p) for p in row["confezioni"].split(",")],
                "shelfDays": int(row["giorni"]) or None,
                "referencePrice": {"perUnit": round(per_base, 6), "referenceId": row["rif"]},
            }
    return result


def parse_curated(path: Path) -> list[Draft]:
    drafts: list[Draft] = []
    for number, raw in enumerate(path.read_text("utf-8").splitlines(), 1):
        line = raw.rstrip()
        if not line:
            continue
        if line.startswith("@ "):
            drafts.append(Draft(line[2:].strip()))
            continue
        tag, _, body = line.partition(": ")
        parts = [p.strip() for p in body.split(" | ")]
        draft = drafts[-1]
        if tag == "t":
            draft.title = body
        elif tag == "c":
            draft.cuisine = body
        elif tag == "k":
            draft.kind = body
        elif tag == "f":
            draft.origin = tuple([*parts, None, None][:3])
        elif tag == "p":
            draft.preparation = (int(parts[0]), parts[1:])
        elif tag == "r":
            draft.rest = (int(parts[0]), parts[1])
        elif tag == "m":
            draft.cooking = (int(parts[0]), parts[1:])
        elif tag == "i":
            draft.ingredients.append(tuple([*parts, None, None][:4]))
        elif tag == "o":
            draft.omitted.append((parts[0], parts[1]))
        elif tag == "a":
            draft.avoided[parts[0]] = parts[1]
        elif tag == "n":
            draft.remarks.append(body)
        elif tag == "u":
            draft.leftover[parts[0]] = parts[1]
        elif tag == "s":
            draft.steps.append(body)
        else:
            raise CatalogError(f"{path.name}:{number}: riga non riconosciuta")
    return drafts


@dataclass(frozen=True)
class Page:
    """Una ricetta archiviata, letta secondo il formato della sua fonte."""

    raw: str
    text: str
    lines: list[str]
    servings: int | None
    prep: int | None
    cook: int | None
    author: str | None
    url: str
    italian: bool


def markdown_page(slug: str, source: dict) -> Page:
    raw = (DATA / "recipes/sources" / f"{slug}.md").read_text("utf-8")
    author = re.search(r"author:\s*\"?([^\"\n]+)", raw)
    prep = parse_minutes(metadata(raw, r"prep(?:aration)?\s*time"))
    cook = parse_minutes(metadata(raw, r"(?:cook(?:ing)?|wait)\s*time"))
    return Page(
        raw, clean_source(raw), ingredient_lines(raw), parse_servings(metadata(raw, r"servings?")), prep, cook,
        author[1].strip() if author else None, source["recipe_url"].format(slug=slug), italian=False,
    )


def wiki_section(text: str, title: str) -> str:
    """Il testo sotto un titolo, fino al prossimo titolo di pari livello."""
    start = re.search(rf"(?m)^(=+)\s*{re.escape(title)}\s*\1\s*$", text)
    if not start:
        raise CatalogError(f"sezione assente nella fonte: {title}")
    rest = text[start.end():]
    end = re.search(rf"(?m)^={{1,{len(start[1])}}}[^=]", rest)
    return rest[: end.start()] if end else rest


def unlink(text: str) -> str:
    return re.sub(r"\[\[(?:[^\]|]*\|)?([^\]]*)\]\]", r"\1", text)


def clean_wiki(text: str) -> str:
    text = unlink(re.sub(r"<ref[^>]*/>|<ref.*?</ref>|<!--.*?-->", "", text, flags=re.S))
    text = re.sub(r"\[https?://\S+\s([^\]]*)\]", r"\1", text)
    return normalise(text.replace("'" * 3, "").replace("'" * 2, "").replace("*", "").replace("&nbsp;", " "))


def wiki_page(slug: str, source: dict, page: str, section: str | None) -> Page:
    raw = (DATA / "recipes/sources" / source["folder"] / f"{slug}.wiki").read_text("utf-8")
    header, _, body = raw.partition("\n---\n")
    facts = dict(line.split(": ", 1) for line in header.splitlines())
    if facts["title"] != source["title_prefix"] + page:
        raise CatalogError(f"pagina archiviata diversa da quella citata: {facts['title']}")
    body = wiki_section(unlink(body), section) if section else unlink(body)
    listed = re.search(r"(?ms)^(=+)[^=\n]*Ingredienti.*?(?=^=+[^=\n]*Preparazione|\Z)", body)
    if not listed:
        raise CatalogError("sezione ingredienti assente nella fonte")
    lines = [clean_wiki(re.sub(r"^\s*\*+\s*", "", ln)) for ln in listed[0].splitlines() if re.match(r"\s*\*", ln)]
    url = source["recipe_url"].format(page=quote(facts["title"].replace(" ", "_")), revision=facts["revision"])
    return Page(
        raw, clean_wiki(body), [ln for ln in lines if ln], italian_servings(clean_wiki(body)), None, None,
        source["author"], url, italian=True,
    )


def clean_source(text: str) -> str:
    text = re.sub(r"!\[.*?\]\(.*?\)", "", text)
    text = re.sub(r"\[(.*?)\]\(.*?\)", r"\1", text)
    return normalise(text.replace("**", "").replace("*", ""))


def ingredient_lines(text: str) -> list[str]:
    match = re.search(r"##\s*Ingredients(.*?)\n##\s*Directions", text, re.S | re.I)
    if not match:
        raise CatalogError("sezione ingredienti assente nella fonte")
    lines = [re.sub(r"^\s*[-*+]\s+", "", ln) for ln in match[1].splitlines() if re.match(r"\s*[-*+]\s+", ln)]
    return [clean_source(ln) for ln in lines if ln.strip()]


def metadata(text: str, label: str) -> str | None:
    match = re.search(rf"{label}\s*:\s*([^\n]*)", text, re.IGNORECASE)
    return match[1].strip() if match else None


def split_fragments(text: str) -> list[str]:
    """Un ingrediente può comparire in più righe della fonte: ``prima riga ++ seconda riga``."""
    return [part.strip() for part in text.split(" ++ ")]


def resolve_amount(item: tuple, ingredient: dict, forms: dict, is_italian: bool) -> tuple[float | None, str | None]:
    ident, fragment, override, note = item
    pieces = split_fragments(fragment)
    if len(pieces) > 1 and not override:
        parts = [resolve_amount((ident, piece, None, None), ingredient, forms, is_italian) for piece in pieces]
        if any(amount is None for amount, _ in parts):
            raise CatalogError(f"{ident}: una delle righe sommate non ha dose")
        return sum(amount for amount, _ in parts), note or parts[0][1]
    if override == "tt":
        return None, note
    if override and override.startswith("="):
        if not note:
            raise CatalogError(f"{ident}: dose forzata senza motivazione")
        return float(override[1:]), note
    quantity = parse_quantity(italian(fragment) if is_italian else fragment)
    if quantity is None:
        return None, note
    if quantity.kind == "ml" and not note:
        note = next((text for word, text in HOUSEHOLD.items() if word in fragment.lower()), None)
    unit, form = ingredient["unit"], forms.get(ident)
    if form and quantity.kind == "ml":
        return quantity.value * form["grams_per_ml"], form["nota"]
    if quantity.kind == unit:
        return quantity.value, note
    if quantity.kind == "pz":
        if not ingredient["pieceAmount"]:
            raise CatalogError(f"{ident}: '{fragment}' è a pezzi ma manca il peso medio")
        return quantity.value * ingredient["pieceAmount"], note
    density = ingredient["density"]
    if {quantity.kind, unit} == {"g", "ml"} and density:
        return (quantity.value * density if unit == "g" else quantity.value / density), note
    raise CatalogError(f"{ident}: impossibile convertire '{fragment}' in {unit}")


def difficulty(total: int, ingredients: int, steps: int) -> str:
    if total <= 35 and ingredients <= 10 and steps <= 8:
        return "facile"
    return "impegnativa" if total > 90 or ingredients > 17 else "media"


def quoted_minutes(declared: tuple[int, list[str]], page: Page, label: str) -> int:
    """Un tempo ricostruito vale solo se cita la fonte; in italiano la somma deve anche tornare."""
    minutes, quotes = declared
    if not quotes:
        raise CatalogError(f"tempo di {label} senza citare la fonte")
    if page.italian:
        found = [italian_minutes(item) for item in quotes]
        if None in found or sum(found) != minutes:
            raise CatalogError(f"tempo di {label}: {minutes} minuti, ma le citazioni danno {found}")
    return minutes


def build_recipe(draft: Draft, source_id: str, source: dict, ingredients: dict, forms: dict) -> dict:
    _, page_name, section = draft.origin
    page = wiki_page(draft.slug, source, page_name, section) if page_name else markdown_page(draft.slug, source)
    text = page.text
    if draft.kind not in KINDS or not draft.title or not draft.cuisine or not draft.steps:
        raise CatalogError("scheda incompleta")

    servings, prep, cook = page.servings, page.prep, page.cook

    fragments = [part for i in draft.ingredients for part in split_fragments(i[1])]
    fragments += [part for o in draft.omitted for part in split_fragments(o[0])] + draft.remarks
    quoted = list(fragments)
    if draft.rest:
        quoted.append(draft.rest[1])
    if draft.preparation:
        prep = quoted_minutes(draft.preparation, page, "preparazione")
        quoted += draft.preparation[1]
    if draft.cooking:
        cook = quoted_minutes(draft.cooking, page, "cottura")
        quoted += draft.cooking[1]
    if not servings or (prep is None and cook is None):
        raise CatalogError("porzioni o tempi non dichiarati dalla fonte")
    for fragment in quoted:
        if normalise(fragment.replace("*", "")) not in text:
            raise CatalogError(f"testo non presente nella fonte: '{fragment}'")
    for line in page.lines:
        if line.endswith(":") or line.lower().startswith(("for the ", "pot of water", "the following options")):
            continue
        if not any(normalise(f.replace("*", "")) in line for f in fragments):
            raise CatalogError(f"riga della fonte non coperta: '{line}'")

    rows, contains, possible, diet, flags = [], set(), set(), "vegan", set()
    for item in draft.ingredients:
        base = item[0].split("~")[0]
        if base not in ingredients:
            raise CatalogError(f"ingrediente sconosciuto: {base}")
        ingredient = ingredients[base]
        amount, note = resolve_amount(item, ingredient, forms, page.italian)
        if amount is None and ingredient["department"] in CORE_DEPARTMENTS:
            raise CatalogError(f"{base}: ingrediente principale senza dose nella fonte")
        rows.append({
            "ingredientId": base,
            "amount": round(amount, 2) if amount is not None else None,
            "sourceText": normalise("; ".join(split_fragments(item[1]))), "note": note,
        })
        contains |= set(ingredient["allergens"])
        possible |= set(ingredient["possibleAllergens"])
        diet = max(diet, ingredient["diet"], key=DIET_ORDER.index)
        if base in RENNET:
            flags.add("caglio_animale")
        if base in ALCOHOL:
            flags.add("alcol")
    declared = contains | possible
    left_out = [normalise(part.replace("*", "")) for f, _ in draft.omitted for part in split_fragments(f)]
    kept_lines = [ln for ln in page.lines if not any(f in ln for f in left_out)]
    in_source = uncovered("\n".join(kept_lines), declared | set(draft.avoided), italian=page.italian)
    in_steps = uncovered("\n".join(draft.steps), declared, italian=True)
    if in_source or in_steps:
        raise CatalogError(f"allergeni citati ma non dichiarati: {in_source or in_steps}")
    total = (prep or 0) + (cook or 0)
    return {
        "id": draft.slug, "title": draft.title, "cuisine": draft.cuisine, "kind": draft.kind,
        "servings": servings, "prepMinutes": prep, "cookMinutes": cook,
        "restMinutes": draft.rest[0] if draft.rest else 0, "totalMinutes": total,
        "difficulty": difficulty(total + (UNKNOWN_PREP if prep is None else 0), len(rows), len(draft.steps)),
        "diet": diet, "flags": sorted(flags),
        "allergens": sorted(contains), "possibleAllergens": sorted(possible - contains),
        "ingredients": rows, "steps": draft.steps,
        "avoided": [{"allergen": a, "reason": r} for a, r in draft.avoided.items()],
        "omitted": [{"sourceText": normalise("; ".join(split_fragments(f))), "reason": r} for f, r in draft.omitted],
        "source": {
            "id": source_id, "name": source["name"],
            "author": page.author, "url": page.url,
            "license": source["license"], "licenseUrl": source["license_url"],
            "retrievedOn": source["retrieved_on"],
            "sha256": hashlib.sha256(page.raw.encode()).hexdigest(),
            **({"notice": source["notice"]} if "notice" in source else {}),
        },
        "verified": True,
    }


def build() -> tuple[dict, list[str]]:
    ingredients = load_ingredients()
    forms = json.loads((DATA / "ingredients/forms.json").read_text("utf-8"))
    sources = json.loads((DATA / "recipes/sources.json").read_text("utf-8"))
    prices = json.loads((DATA / "prices/references.json").read_text("utf-8"))
    foods = Foods()
    recipes, errors, seen = [], [], set()
    for path in sorted((DATA / "recipes/curated").glob("*.txt")):
        for draft in parse_curated(path):
            try:
                if draft.slug in seen:
                    raise CatalogError("ricetta duplicata")
                seen.add(draft.slug)
                source_id = draft.origin[0]
                recipe = build_recipe(draft, source_id, sources[source_id], ingredients, forms)
                if unknown := draft.leftover.keys() - {row["ingredientId"] for row in recipe["ingredients"]}:
                    raise CatalogError(f"avanzo di un ingrediente che non c'è: {sorted(unknown)}")
                nutrition, note = (None, None) if draft.leftover else foods.portion(recipe, ingredients)
                if nutrition:
                    recipe["nutrition"] = nutrition
                if note and nutrition:
                    recipe["nutritionNote"] = note
                recipes.append(recipe)
            except (CatalogError, FileNotFoundError) as error:
                errors.append(f"{draft.slug}: {error}")
    used = {row["ingredientId"] for recipe in recipes for row in recipe["ingredients"]}
    body = {
        "schemaVersion": 1,
        "priceReferences": [{"id": key, **value} for key, value in prices["references"].items()],
        "ingredients": [value for key, value in sorted(ingredients.items()) if key in used],
        "recipes": sorted(recipes, key=lambda r: r["id"]),
    }
    digest = hashlib.sha256(json.dumps(body, sort_keys=True, ensure_ascii=False).encode()).hexdigest()
    return {"version": digest[:12], **body}, errors


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="verifica che il file generato sia aggiornato")
    args = parser.parse_args()
    catalog, errors = build()
    for error in errors:
        print(f"ERRORE {error}", file=sys.stderr)
    if errors:
        return 1
    target = DATA / "build/catalog.json"
    content = json.dumps(catalog, ensure_ascii=False, indent=1) + "\n"
    if args.check:
        if not target.exists() or target.read_text("utf-8") != content:
            print("Catalogo non aggiornato: esegui python -m app.catalog.build", file=sys.stderr)
            return 1
        print(f"Catalogo {catalog['version']} verificato: {len(catalog['recipes'])} ricette")
        return 0
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(content, "utf-8")
    print(f"Catalogo {catalog['version']}: {len(catalog['recipes'])} ricette, {len(catalog['ingredients'])} ingredienti")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
