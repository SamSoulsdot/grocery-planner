# Configurare Supabase

L'app funziona anche senza. Un progetto Supabase aggiunge account, copia online dei propri dati, uso su più telefoni, catalogo
aggiornato e prezzi osservati. L'app gli parla direttamente: non serve un server da mantenere, e il piano gratuito basta.

## Preparare un progetto

1. Creare un progetto su [supabase.com](https://supabase.com). L'accesso con email e password è già attivo.
2. Applicare i file di `supabase/migrations`, in ordine, con la CLI (`supabase link`, poi `supabase db push`) o dal SQL Editor. Creano
   tabelle, permessi e l'aggiornamento notturno dei prezzi.
3. Dal SQL Editor caricare i dati di un commit pubblicato e leggere i prezzi la prima volta:

   ```sql
   select private.load_from_repository('identificativo completo del commit');
   select private.refresh_open_prices();
   ```

   Il primo comando va ripetuto quando cambia il catalogo delle ricette. Il secondo parte da solo ogni notte alle 4:23 UTC.
4. In Authentication, Emails, "Reset password" inserire nel testo `{{ .Token }}`, per esempio `Il tuo codice è {{ .Token }}`. Senza questa
   modifica l'email contiene un link che l'app non usa.
5. Dopo aver creato i propri account, disattivare le nuove registrazioni in Authentication: nessun altro potrà iscriversi.

## Collegare l'app

In `android/local.properties`, poi compilare:

```properties
grocery.supabase.url=https://xxxx.supabase.co
grocery.supabase.key=chiave_publishable
```

Sono valori pubblici. La chiave segreta e la password del database non servono e non vanno mai messe nell'app.

## Controlli

```sql
select * from public.sync_runs order by started_at desc limit 7;                        -- esito per catena
select status, return_message, start_time from cron.job_run_details order by start_time desc limit 5;
```

## Limiti del piano gratuito

- Senza un proprio servizio SMTP, Supabase invia 2 email all'ora e solo agli indirizzi del team del progetto.
- Un progetto poco usato può essere messo in pausa: si riattiva dal pannello, e intanto l'app lavora con i dati sul telefono.
- Non ci sono backup scaricabili. "Esporta i miei dati", nell'app, salva una copia dei propri.

## API Python (facoltativa)

`backend/` contiene anche un'API REST con le stesse regole, utile per integrazioni future. **L'app non la usa.** Serve invece il resto della
cartella: compila il catalogo, genera le regole dei prezzi e importa i listini autorizzati.

```bash
cd backend
python3 -m venv .venv && .venv/bin/pip install -e ".[dev]"
cp .env.example .env      # poi compilare: è escluso da git
set -a; . ./.env; set +a
.venv/bin/uvicorn app.main:create_app --factory --port 8000
```

| Variabile | Dove si trova |
|---|---|
| `DATABASE_URL` | Supabase, pulsante Connect, "Session pooler" |
| `SUPABASE_URL` | Supabase, impostazioni API |
| `SUPABASE_JWT_SECRET` | Solo per progetti con firma HS256. Con le chiavi asimmetriche va lasciata vuota |

Con Docker, dalla radice del repository: `docker build -f backend/Dockerfile -t grocery-backend .`

## Test

```bash
cd backend && .venv/bin/ruff check . && .venv/bin/pytest   # serve PostgreSQL 16 locale (PG_BIN)
scripts/e2e.sh                                             # dalla radice: client dell'app contro PostgreSQL e PostgREST veri
```

La stessa prova end-to-end funziona su un progetto vero con tre account usa e getta: le istruzioni sono in `EndToEndTest.kt`.
