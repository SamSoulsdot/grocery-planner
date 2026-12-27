"""Connettore Esselunga."""

import re

from app.connectors.base import ChainConnector

CONNECTOR = ChainConnector(
    id="esselunga",
    name="Esselunga",
    website="https://www.esselunga.it",
    store_pattern=re.compile(r"\besselunga\b", re.IGNORECASE),
    stores_tag_pattern=re.compile(r"\besselunga\b", re.IGNORECASE),
    private_labels=("Esselunga", "Esselunga Equilibrio", "Esselunga Bio", "Esselunga Smart", "Esselunga Top"),
    osm_brands=("Esselunga",),
    exclude_pattern=re.compile(r"\bbar\b|estetic|galleria|terrazza|atlantic|parafarmacia|uffici|magazzino|logistic|cantiere|\bweb\b", re.IGNORECASE),
)
