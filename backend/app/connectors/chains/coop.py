"""Connettore Coop."""

import re

from app.connectors.base import ChainConnector

CONNECTOR = ChainConnector(
    id="coop",
    name="Coop",
    website="https://www.e-coop.it",
    store_pattern=re.compile(r"\b(?:ipercoop|incoop|coop)\b(?!\.)", re.IGNORECASE),
    stores_tag_pattern=re.compile(r"\b(?:coop|ipercoop|unicoop)\b", re.IGNORECASE),
    private_labels=("Coop", "Vivi Verde", "Fiorfiore", "Fior fiore Coop"),
    osm_brands=("Coop", "Ipercoop", "InCoop"),
    exclude_pattern=re.compile(r"soc(?:iet[aà])?\.? ?coop|coop\.? ?soc|coop\. |librerie|agricol|sociale|edil|lavoro|consorzio|cantin|servizi|autoscuol|banca|farmacia|viaggi|uffici|magazzino|logistic|carburant|enercoop|\ba r\.? ?l|scarl|s\.c\.|onlus|co-op|pescator|olear|frutt|latter|casear|trasport|arl\b", re.IGNORECASE),
)
