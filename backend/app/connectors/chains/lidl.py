"""Connettore Lidl."""

import re

from app.connectors.base import ChainConnector

CONNECTOR = ChainConnector(
    id="lidl",
    name="Lidl",
    website="https://www.lidl.it",
    store_pattern=re.compile(r"\blidl\b", re.IGNORECASE),
    stores_tag_pattern=re.compile(r"\blidl\b", re.IGNORECASE),
    private_labels=("Lidl", "Chef Select", "Italiamo", "Milbona", "Ocean Sea", "Vitasia"),
    osm_brands=("Lidl",),
    exclude_pattern=re.compile(r"logistic|direzione|uffici|ansitz|magazzino|nederland|cantiere", re.IGNORECASE),
)
