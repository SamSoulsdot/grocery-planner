"""Connettore ALDI."""

import re

from app.connectors.base import ChainConnector

CONNECTOR = ChainConnector(
    id="aldi",
    name="ALDI",
    website="https://www.aldi.it",
    store_pattern=re.compile(r"\baldi\b", re.IGNORECASE),
    stores_tag_pattern=re.compile(r"\baldi\b", re.IGNORECASE),
    private_labels=("Aldi",),
    osm_brands=("ALDI", "Aldi"),
    exclude_pattern=re.compile(r"studio|bonanno|avv|dott|logistic|uffici|chiuso|nord|parrucch|centro distribuzione", re.IGNORECASE),
)
