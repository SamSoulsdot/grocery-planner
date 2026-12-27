"""Connettore MD."""

import re

from app.connectors.base import ChainConnector

CONNECTOR = ChainConnector(
    id="md",
    name="MD",
    website="https://www.mdspa.it",
    store_pattern=re.compile(r"^\s*(?:supermercat[oi] |discount )?md(?: s\.?p\.?a\.?| discount| market| supermercat[oi]| spa)?\b", re.IGNORECASE),
    stores_tag_pattern=re.compile(r"(?:^|,)\s*md(?: discount| spa)?\s*(?:,|$)", re.IGNORECASE),
    private_labels=("MD", "Malga Paradiso", "Le Specialità di Beppe"),
    osm_brands=("MD",),
    exclude_pattern=re.compile(r"logistic|uffici|dott|studio|medic|design|garage|auto|parrucch|impiant|service|immobil|cantiere", re.IGNORECASE),
)
