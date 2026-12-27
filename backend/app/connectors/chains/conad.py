"""Connettore Conad."""

import re

from app.connectors.base import ChainConnector

CONNECTOR = ChainConnector(
    id="conad",
    name="Conad",
    website="https://www.conad.it",
    store_pattern=re.compile(r"\bconad\b", re.IGNORECASE),
    stores_tag_pattern=re.compile(r"\bconad\b", re.IGNORECASE),
    private_labels=("Conad", "Sapori Dintorni", "Sapori&Dintorni", "Verso Natura"),
    osm_brands=("Conad", "Conad City", "Conad Superstore", "Margherita"),
    exclude_pattern=re.compile(r"parafarmacia|pet ?store|pet conad|distributore|carburant|self ?24|ottic|logistic|uffici|magazzino", re.IGNORECASE),
)
