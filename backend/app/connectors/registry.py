"""Registro dei connettori attivi."""

from app.connectors.base import ChainConnector
from app.connectors.chains import aldi, conad, coop, esselunga, eurospin, lidl, md

CHAINS: dict[str, ChainConnector] = {
    module.CONNECTOR.id: module.CONNECTOR
    for module in (esselunga, lidl, eurospin, conad, coop, aldi, md)
}


def get_connector(chain_id: str) -> ChainConnector:
    try:
        return CHAINS[chain_id]
    except KeyError as error:
        raise KeyError(f"Catena non supportata: {chain_id}") from error
