"""Connettore Eurospin."""

import re

from app.connectors.base import ChainConnector

CONNECTOR = ChainConnector(
    id="eurospin",
    name="Eurospin",
    website="https://www.eurospin.it",
    store_pattern=re.compile(r"\beuro ?spin\b", re.IGNORECASE),
    stores_tag_pattern=re.compile(r"\beuro ?spin\b", re.IGNORECASE),
    private_labels=("Eurospin", "Dolciando", "Tre Mulini", "Fior di Natura", "Pascoli Italiani"),
    osm_brands=("Eurospin",),
    exclude_pattern=re.compile(r"logistic|direzione|uffici|magazzino|viaggi|s\.? ?p\.? ?a|\bsrl\b", re.IGNORECASE),
)
