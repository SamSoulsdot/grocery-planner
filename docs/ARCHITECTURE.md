# Architettura

## In breve

```
data/ (sorgenti verificate) ──► backend/app/catalog, connectors ──► data/build/*.json
                                                                      │
                             ┌────────────────────────────────────────┤ inclusi nell'APK
                             ▼                                        ▼
        Supabase: PostgreSQL + RLS, accesso  ◄── HTTPS ──►  app Android (Room, motore locale)
                             ▲
          pg_cron, ogni notte: Open Prices
```

L'app funziona da sola: ricette, negozi, CAP e prodotti sono nell'APK e il piano si calcola sul
telefono. Supabase aggiunge account, sincronizzazione fra telefoni, catalogo aggiornato e prezzi verificati.

## Cartelle

| Cartella | Contenuto |
|---|---|
| `android/core` | Kotlin puro: modelli, prezzi, pianificatore, lista, confronto negozi. Nessuna dipendenza Android |
| `android/cloud` | Kotlin puro: client HTTP, accesso Supabase, sincronizzazione |
| `android/app` | Compose, Room, WorkManager, ViewModel |
| `backend/app/api` | API REST `/v1` facoltativa: l'app non la usa |
| `backend/app/catalog` | Compila e verifica il catalogo ricette |
| `backend/app/connectors` | Un modulo per catena e uno per fonte dati |
| `supabase/migrations` | Schema, regole RLS, funzioni usate dall'app e aggiornamento notturno |
| `data/` | Ricette, ingredienti, prezzi di riferimento e file generati in `data/build` |

## Decisioni

**Il motore sta solo sul telefono.** Così il piano funziona senza rete e non esistono due versioni dello
stesso algoritmo. È deterministico: stessi dati e stesso seme danno lo stesso piano. Nessuna AI genera ricette,
dosi, tempi o allergeni.

**I vincoli rigidi vengono prima della ricerca.** `RecipeFilter` elimina le ricette incompatibili con allergie,
dieta, alcol, tempo ed esclusioni. Il pianificatore ordina solo ciò che resta: nessun punteggio può
riammettere una ricetta esclusa. Un allergene "possibile" vale come presente.

**Tutto deriva da `Workspace`.** Profilo, dispensa, piano e decisioni sulla lista sono documenti salvati;
quantità, costi, budget residuo e conflitti sono sempre ricalcolati. Cambiare un pasto aggiorna quindi l'intera catena.

**L'aspetto sta in due cartelle.** `ui/theme` contiene colori, caratteri, distanze e angoli dei due temi; `ui/components` i pezzi comuni:
pannelli, righe, pulsanti, campi, prezzi, avvisi, finestre. Le schermate non definiscono colori propri. Il verde pieno è riservato all'azione
principale, alla scelta attiva e al budget; il rame segna momento e offerte; il salvia dice fatto, risparmiato o verificato.

**Il costo è quello alla cassa.** Si contano confezioni intere (o peso arrotondato per lo sfuso) dopo aver
sommato gli ingredienti di tutto il piano. Quanto comprato e quanto consumato restano distinti.

**Il piano lascia un margine.** I prezzi sono in gran parte stime, quindi oltre il 92% del budget il pianificatore spende solo se
guadagna davvero varietà. Una ricetta non torna il giorno dopo e i contorni non vengono proposti come pasto, ma si possono scegliere.

**Gusti e obiettivi ordinano, non decidono.** Cucine preferite, obiettivi nutrizionali e ricette viste di recente spostano solo l'ordine
fra i piatti ammessi. Per primo viene non ripetere: se le cucine scelte non bastano per una settimana, il piano prende piatti da altre.

**Ogni supermercato è una scelta dell'utente.** Il confronto guarda solo le catene scelte. Dividere la spesa viene proposto quando il
risparmio, tolto il viaggio, supera le soglie di [DATA_SOURCES.md](DATA_SOURCES.md).

**Stime e prezzi verificati non si confondono.** Vedi [DATA_SOURCES.md](DATA_SOURCES.md).

**Nessun server da mantenere.** L'app usa le API che Supabase genera dal database. I permessi stanno nel database (RLS), quindi valgono
qualunque richiesta arrivi. La lettura dei prezzi esiste in Python e in SQL: le regole hanno una sola fonte (`data/build/rules.json`, generato dal
codice Python) e `test_database_functions.py` confronta i due risultati caso per caso.

**Documenti con revisione.** Il server conserva cinque documenti JSON per utente. Una scrittura indica la revisione di
partenza; se è superata `save_document` restituisce la versione presente e il telefono esegue una fusione a tre vie campo per campo. Senza una base
comune le allergie si sommano. Due piani generati separatamente non si mescolano: resta il più recente.

**Dati di account diversi mai mescolati.** Il telefono ricorda a quale account appartengono i documenti. Se
accede un altro account la sincronizzazione si ferma finché l'utente non sceglie.

**Dipendenze costruite a mano.** `AppContainer` sostituisce un framework di iniezione: gli oggetti sono una decina.

**Solo italiano.** Le stringhe stanno nel codice. Una seconda lingua richiederebbe di spostarle nelle risorse e di
tradurre il catalogo.

## Test

| Livello | Dove | Che cosa prova |
|---|---|---|
| Unità | `android/core`, `android/cloud`, `backend/tests` | Calcoli, filtri, conversioni, fusione, connettori |
| Integrazione | `backend/tests` | Funzioni, API e RLS su un vero PostgreSQL usa e getta |
| Interfaccia | `android/app` (Robolectric) | Percorsi completi su Room e dataset reali |
| End-to-end | `scripts/e2e.sh` | Client Android contro PostgREST e PostgreSQL reali; solo l'accesso è simulato. Eseguibile anche su un progetto Supabase |
