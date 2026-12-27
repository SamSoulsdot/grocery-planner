"""Prepara i dataset aperti distribuiti con l'app: punti vendita, prodotti e CAP.

Uso: python -m app.connectors.build_open_data --places places.json --release 2026-12-16.0 \
        --products off_it.jsonl --postcodes cap.json
"""

from __future__ import annotations

import argparse
import json
from collections import defaultdict
from dataclasses import asdict
from pathlib import Path

from app.catalog.build import DATA, load_ingredients
from app.connectors import CHAINS
from app.connectors.sources import openfoodfacts, overture

PER_CHAIN_INGREDIENT = 5


def write(name: str, payload: dict) -> None:
    target = DATA / "build" / name
    target.write_text(json.dumps(payload, ensure_ascii=False, separators=(",", ":")) + "\n", "utf-8")
    print(f"{name}: {target.stat().st_size / 1024:.0f} KB")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("places", "release", "products", "postcodes"):
        parser.add_argument(f"--{name}", required=True)
    args = parser.parse_args()

    places = json.loads(Path(args.places).read_text("utf-8"))
    stores = []
    for connector in CHAINS.values():
        chain_stores = overture.normalise(places, connector, args.release)
        print(connector.id, len(chain_stores))
        stores += [[s.id, s.chain, s.name, s.address, s.city, s.postcode, s.lat, s.lon] for s in chain_stores]
    write("stores.json", {
        "source": overture.SOURCE, "release": args.release,
        "license": "CDLA-Permissive-2.0, Apache-2.0, CC0-1.0",
        "columns": ["id", "chain", "name", "address", "city", "postcode", "lat", "lon"], "rows": stores,
    })

    ingredients = load_ingredients()
    units = {key: value["unit"] for key, value in ingredients.items()}
    mapping = openfoodfacts.load_mapping(DATA / "ingredients/off_categories.json")
    if unknown := set(mapping) - set(ingredients):
        raise SystemExit(f"Ingredienti sconosciuti in off_categories.json: {sorted(unknown)}")
    groups: dict[tuple[str, str], list] = defaultdict(list)
    with Path(args.products).open(encoding="utf-8") as handle:
        for line in handle:
            row = json.loads(line)
            product = openfoodfacts.normalise(row, CHAINS.values(), mapping, units)
            if product and product.amount:
                for chain in product.chains:
                    groups[(chain, product.ingredient_id)].append(product)
    chosen = {}
    for items in groups.values():
        items.sort(key=lambda p: (len(p.name) > 34, p.updated_at < "2023", len(p.name), p.ean))
        chosen.update({p.ean: p for p in items[:PER_CHAIN_INGREDIENT]})
    print("prodotti", len(chosen), "coppie catena-ingrediente", len(groups))
    write("products.json", {
        "source": openfoodfacts.SOURCE, "license": openfoodfacts.LICENSE,
        "attribution": "© contributori Open Food Facts",
        "products": [
            {k: v for k, v in asdict(p).items() if k not in {"source", "source_url"}}
            for p in sorted(chosen.values(), key=lambda p: p.ean)
        ],
    })
    postcodes = json.loads(Path(args.postcodes).read_text("utf-8"))
    write("postcodes.json", {
        "source": "Overture Maps Places, posizione mediana dei luoghi per CAP", "release": args.release,
        "columns": ["cap", "lat", "lon", "city"],
        "rows": [[cap, *value[:3]] for cap, value in sorted(postcodes.items())],
    })


if __name__ == "__main__":
    main()
