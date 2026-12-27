# Fonti dei dati

| Dato | Fonte | Licenza | Limiti |
|---|---|---|---|
| Ricette | [public-domain-recipes](https://github.com/ronaldl29/public-domain-recipes), commit `cf36838` | Unlicense | Testi originali in inglese, conservati in `data/recipes/sources` con SHA-256 |
| Ricette | [Wikibooks, Libro di cucina](https://it.wikibooks.org/wiki/Libro_di_cucina), archivio del 1 dicembre 2026 | CC BY-SA 4.0 | Scritte dalla comunità. Molte non dicono quanto dura la preparazione |
| Valori nutrizionali | [USDA FoodData Central](https://fdc.nal.usda.gov), SR Legacy | Pubblico dominio (CC0 1.0) | Alimenti statunitensi, crudi. Per alcuni prodotti italiani si usa il più simile, vedi `data/nutrition` |
| Punti vendita | [Overture Maps Places](https://docs.overturemaps.org/attribution/), versione 2026-12-16.0 | CDLA-Permissive-2.0, Apache-2.0, CC0-1.0 | Alcuni negozi possono essere chiusi, spostati o mancanti |
| Prodotti | [Open Food Facts](https://world.openfoodfacts.org) | ODbL 1.0 | Associazione prodotto-catena dichiarata dalla comunità, non disponibilità a scaffale |
| Prezzi osservati | [Open Prices](https://prices.openfoodfacts.org) | ODbL 1.0 | Copertura italiana limitata |
| Prezzi di riferimento | [MIMIT Osservaprezzi](https://osservaprezzi.mise.gov.it) e stime editoriali | Citazione della fonte | Medie provinciali lette tramite ricerca web, da riverificare sulle pagine originali |
| Prezzi pagati | L'utente | Privati | Visibili solo a chi li inserisce |

## Prezzi

- **Verificato**: osservato in una catena, con data e fonte, da non più di 90 giorni.
- **Stimato**: valore di riferimento uguale per tutte le catene. Non è il prezzo di un supermercato.
- **Offerta attiva**: solo con una scadenza dichiarata e non superata. Offerte scadute, future o senza scadenza non entrano
  nei calcoli; se è noto il prezzo pieno si usa quello.

Il confronto fra catene dà un consiglio solo se almeno 3 prodotti della lista hanno un prezzo verificato in entrambe. Un secondo
negozio è suggerito solo se il risparmio, tolto il viaggio, supera sia 5 € sia il 5% della spesa.

## Disponibilità

Una fonte che associa un prodotto a una catena produce `declared`. `verified` richiede un'osservazione in un punto vendita con
data. Un volantino da solo non dimostra che il prodotto ci sia.

## Allergeni

Ogni ingrediente dichiara gli allergeni certi e quelli possibili (per esempio la salsa di soia può contenere glutine). La
compilazione del catalogo fallisce se una ricetta non dichiara un allergene di un suo ingrediente, e un secondo controllo cerca
nei testi termini che suggeriscono allergeni non dichiarati. Resta una classificazione fatta su ingredienti generici: l'app
ricorda sempre di controllare l'etichetta e non sostituisce un parere medico.

## Valori nutrizionali

Sono stime per porzione, calcolate sugli ingredienti crudi. Una ricetta li mostra solo se le dosi che contano sono scritte nella fonte: le
regole sono in [data/nutrition](../data/nutrition/LEGGIMI.md). Le percentuali usano i consumi di riferimento del Regolamento (UE) 1169/2011. Gli obiettivi
ordinano le ricette già ammesse da allergie e dieta, non ne riammettono nessuna e non sono indicazioni mediche.

## Aggiungere una ricetta

1. Salvare l'originale in `data/recipes/sources/` e registrare la fonte in `data/recipes/sources.json`.
2. Scrivere la scheda in `data/recipes/curated/`, con il testo originale accanto a ogni dose.
3. Eseguire `python -m app.catalog.build` da `backend/`: segnala dosi, conversioni, allergeni o fonti che non tornano.

Se un dato non è verificabile la ricetta non entra nel catalogo.
