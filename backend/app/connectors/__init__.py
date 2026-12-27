"""Connettori indipendenti per le sette catene supportate."""

from app.connectors.registry import CHAINS, get_connector

__all__ = ["CHAINS", "get_connector"]
