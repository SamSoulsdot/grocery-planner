"""Esporta per il database le regole con cui si riconoscono negozi e ingredienti.

  python -m app.connectors.build_rules [--check]

La stessa regola vale così sia qui sia nell'aggiornamento notturno eseguito da PostgreSQL.
"""

from __future__ import annotations

import json
import re
import sys

from app.catalog.build import DATA
from app.connectors import CHAINS
from app.connectors.sources.open_prices import LOOSE
from app.connectors.sources.openfoodfacts import load_mapping

TARGET = DATA / "build/rules.json"


def _postgres(pattern: re.Pattern[str] | str | None) -> str | None:
    """PostgreSQL scrive \\y il confine di parola che Python scrive \\b."""
    if pattern is None:
        return None
    return (pattern if isinstance(pattern, str) else pattern.pattern).replace(r"\b", r"\y")


def build() -> str:
    mapping = load_mapping(DATA / "ingredients/off_categories.json")
    rules = {
        "chains": [{"id": c.id, "name": c.name, "website": c.website, "storePattern": _postgres(c.store_pattern),
                    "excludePattern": _postgres(c.exclude_pattern)} for c in CHAINS.values()],
        "ingredients": [{"id": key, "categories": rule["categories"], "include": _postgres(rule["include"]),
                         "exclude": _postgres(rule["exclude"])} for key, rule in mapping.items()],
        "loose": LOOSE,
    }
    return json.dumps(rules, ensure_ascii=False, indent=1) + "\n"


def main() -> int:
    content = build()
    if "--check" in sys.argv:
        current = TARGET.read_text("utf-8") if TARGET.exists() else ""
        if current != content:
            print("data/build/rules.json non è aggiornato: esegui python -m app.connectors.build_rules")
            return 1
        return 0
    TARGET.write_text(content, "utf-8")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
