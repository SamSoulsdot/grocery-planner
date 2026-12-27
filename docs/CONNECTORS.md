# Connettori dei supermercati

Ogni catena ha un modulo in `backend/app/connectors/chains/`. I moduli sono indipendenti: l'errore di una catena viene registrato e
le altre proseguono.

| Catena | Punti vendita | Prodotti | Prezzi e offerte |
|---|---|---|---|
| Esselunga | 213 | Parziali | Open Prices, utenti, listini autorizzati |
| Lidl | 985 | Parziali | come sopra |
| Eurospin | 1.629 | Parziali | come sopra |
| Conad | 3.515 | Parziali | come sopra |
| Coop | 1.223 | Parziali | come sopra |
| ALDI | 227 | Parziali | come sopra |
| MD | 1.038 | Parziali | come sopra |

`GET /v1/chains` riporta lo stato reale di ogni catena: senza prezzi verificati la voce `prices` vale `blocked`.

## Perché non si leggono i siti delle catene

Non risultano API o feed aperti con prezzi e offerte. Leggere i siti in modo automatico richiede l'autorizzazione della catena,
e un'app privata trovata analizzando il traffico non è un'interfaccia autorizzata. Il progetto usa quindi archivi aperti e ha
un punto d'ingresso pronto per dati forniti da chi ne ha i diritti.

## Importare un listino autorizzato

```bash
cd backend
.venv/bin/python -m app.worker import --chain lidl --file listino.csv --source "Fornitore e autorizzazione"
```

Colonne, con separatore `;` e decimali con il punto: `ean;ingrediente;prezzo;quantita;unita;rilevato_il;offerta;prezzo_pieno;valida_dal;valida_al;riferimento`.
Una riga errata blocca tutto il file.

## Sincronizzazione

```bash
.venv/bin/python -m app.worker sync                  # una volta, tutte le catene
.venv/bin/python -m app.worker sync --chain conad    # una catena
.venv/bin/python -m app.worker run --every-hours 24  # ciclo continuo
```

Esito, numero di elementi ed errore di ogni esecuzione finiscono nella tabella `sync_runs`.

## Aggiungere una catena

Creare il modulo, aggiungerlo a `registry.py`, a `ChainId` nel motore Android e a una nuova migrazione, poi rigenerare i dati con
`python -m app.connectors.build_open_data`.
