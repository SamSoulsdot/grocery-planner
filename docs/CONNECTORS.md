# Connettori dei supermercati

Ogni catena ha un modulo in `backend/app/connectors/chains/`. I moduli sono indipendenti: l'errore di una catena viene registrato e
le altre proseguono.

| Catena | Punti vendita | Prodotti | Prezzi e offerte |
|---|---|---|---|
| Esselunga | 213 | Parziali | Open Prices, utenti, listini autorizzati |
| Lidl | 981 | Parziali | come sopra |
| Eurospin | 1.629 | Parziali | come sopra |
| Conad | 3.513 | Parziali | come sopra |
| Coop | 1.223 | Parziali | come sopra |
| ALDI | 222 | Parziali | come sopra |
| MD | 1.037 | Parziali | come sopra |

`GET /v1/chains`, nell'API facoltativa, riporta lo stato reale di ogni catena: senza prezzi verificati negli ultimi 90 giorni la voce `prices` vale `blocked`, e
così `promotions` senza offerte in corso.

La prima lettura dal vivo di Open Prices (27 dicembre 2026) ha salvato 165 prezzi: Esselunga 74, Lidl 54, Coop 13, Conad 11, ALDI 7,
Eurospin 6, MD 0. Quelli recenti e riferiti a ingredienti delle ricette erano 3. Chiunque può aggiungerne su
[prices.openfoodfacts.org](https://prices.openfoodfacts.org).

## Perché non si leggono i siti delle catene

Non risultano API o feed aperti con prezzi e offerte. Leggere i siti in modo automatico richiede l'autorizzazione della catena,
e un'app privata trovata analizzando il traffico non è un'interfaccia autorizzata. Il progetto usa quindi archivi aperti e ha
un punto d'ingresso pronto per dati forniti da chi ne ha i diritti.

Verifica del 27 dicembre 2026, senza aggirare i rifiuti:

| Sito | Esito |
|---|---|
| lidl.it | `robots.txt` ammette la lettura generica, ma le informazioni legali riservano tutti i diritti e non citano API o licenze di riuso |
| conad.it | Rifiuta le richieste automatiche (HTTP 406) |
| esselunga.it | Chiude la connessione |
| eurospin.it | Rimanda a un dominio non raggiungibile dall'ambiente di sviluppo |
| Coop, ALDI, MD | Non verificati: non raggiungibili dall'ambiente di sviluppo |

## Importare un listino autorizzato

```bash
cd backend
.venv/bin/python -m app.worker import --chain lidl --file listino.csv --source "Fornitore e autorizzazione"
```

Colonne, con separatore `;` e decimali con il punto: `ean;ingrediente;prezzo;quantita;unita;rilevato_il;offerta;prezzo_pieno;valida_dal;valida_al;riferimento`.
Una riga errata blocca tutto il file.

## Sincronizzazione

Su Supabase la lettura di Open Prices parte da sola ogni notte (`private.refresh_open_prices`). Le regole per riconoscere negozi e ingredienti
sono in `data/build/rules.json`: dopo averle cambiate eseguire `python -m app.connectors.build_rules` e ricaricare i dati. Con un altro PostgreSQL:

```bash
.venv/bin/python -m app.worker sync                  # una volta, tutte le catene
.venv/bin/python -m app.worker sync --chain conad    # una catena
.venv/bin/python -m app.worker run --every-hours 24  # ciclo continuo
```

Esito, numero di elementi ed errore di ogni esecuzione finiscono nella tabella `sync_runs`.

## Aggiungere una catena

Creare il modulo, aggiungerlo a `registry.py`, a `ChainId` nel motore Android e a una nuova migrazione, poi rigenerare i dati con
`python -m app.connectors.build_open_data`.
