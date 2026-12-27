"""Importazione di listini forniti da chi ne ha i diritti (catena, partner o rilevatore).

Colonne: ean, ingrediente, prezzo, quantita, unita, rilevato_il, offerta, prezzo_pieno,
valida_dal, valida_al, riferimento. Separatore ";" e decimali con il punto.
Una riga errata blocca l'intero file: meglio nessun prezzo che un prezzo sbagliato.
"""

from __future__ import annotations

import csv
from collections.abc import Iterable
from datetime import date

from app.connectors.base import PriceObservation, PriceStatus
from app.connectors.sources.openfoodfacts import valid_ean

COLUMNS = {
    "ean", "ingrediente", "prezzo", "quantita", "unita", "rilevato_il", "offerta",
    "prezzo_pieno", "valida_dal", "valida_al", "riferimento",
}


class ImportFileError(ValueError):
    def __init__(self, errors: list[str]) -> None:
        super().__init__("; ".join(errors[:20]))
        self.errors = errors


def _date(value: str) -> date | None:
    return date.fromisoformat(value) if value else None


def read(lines: Iterable[str], chain: str, source: str, units: dict[str, str], today: date) -> list[PriceObservation]:
    reader = csv.DictReader(lines, delimiter=";")
    if set(reader.fieldnames or ()) != COLUMNS:
        raise ImportFileError([f"colonne attese: {', '.join(sorted(COLUMNS))}"])
    rows, errors, references = [], [], set()
    for number, raw in enumerate(reader, 2):
        try:
            row = {key: (value or "").strip() for key, value in raw.items() if key}
            ean, ingredient = row["ean"] or None, row["ingrediente"] or None
            if not ean and not ingredient:
                raise ValueError("serve un EAN o un ingrediente")
            if ean and not valid_ean(ean):
                raise ValueError(f"EAN non valido: {ean}")
            if ingredient and ingredient not in units:
                raise ValueError(f"ingrediente sconosciuto: {ingredient}")
            if row["unita"] not in {"g", "ml", "pz"} or (ingredient and units[ingredient] != row["unita"]):
                raise ValueError("unità non valida per l'ingrediente")
            price, amount = float(row["prezzo"]), float(row["quantita"])
            if not (0 < price < 10_000 and 0 < amount < 1_000_000):
                raise ValueError("prezzo o quantità fuori scala")
            if row["offerta"] not in {"si", "no"}:
                raise ValueError("offerta deve essere 'si' o 'no'")
            observed, start, end = date.fromisoformat(row["rilevato_il"]), _date(row["valida_dal"]), _date(row["valida_al"])
            if observed > today:
                raise ValueError("data di rilevazione futura")
            if start and end and end < start:
                raise ValueError("l'offerta finisce prima di iniziare")
            if not row["riferimento"] or row["riferimento"] in references:
                raise ValueError("riferimento mancante o ripetuto")
            references.add(row["riferimento"])
            promo = row["offerta"] == "si"
            rows.append(PriceObservation(
                chain=chain, ean=ean, ingredient_id=ingredient, price=price, amount=amount, unit=row["unita"],
                currency="EUR", observed_on=observed, is_promo=promo,
                regular_price=float(row["prezzo_pieno"]) if row["prezzo_pieno"] else None,
                valid_from=start, valid_to=end, status=PriceStatus.VERIFIED, source=source,
                source_ref=f"{chain}:{row['riferimento']}", store_ref=None,
            ))
        except (KeyError, ValueError) as error:
            errors.append(f"riga {number}: {error}")
    if errors:
        raise ImportFileError(errors)
    return rows
