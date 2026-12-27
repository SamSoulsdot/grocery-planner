# Configurare il backend

Ci sono due strade: servizi gratuiti, adatti a un uso personale, oppure un proprio server.

## Uso personale, gratis

Supabase conserva i dati, [Render](https://render.com) esegue il backend, GitHub Actions prepara il database e aggiorna i prezzi ogni notte.
Le password si inseriscono solo nei pannelli dei servizi, mai nel repository o in chat.

1. **Password del database.** Supabase, Database, Settings: generare una password di sole lettere e numeri. Poi pulsante Connect,
   "Session pooler": copiare l'indirizzo e mettere la password al posto di `[YOUR-PASSWORD]`. È il valore di `DATABASE_URL`.
2. **GitHub.** Nel repository, Settings, Secrets and variables, Actions: creare il segreto `DATABASE_URL`. Poi Actions, "Dati Supabase",
   Run workflow: crea le tabelle e carica catalogo, negozi, prodotti e prezzi. Si può ripetere senza danni.
3. **Render.** New, Blueprint, scegliere il repository: legge `render.yaml`. Inserire `DATABASE_URL` e `SUPABASE_URL`.
   Controllo: `https://NOME.onrender.com/health` deve rispondere `"status":"ok"`.
4. **Codice per la password dimenticata.** Supabase, Authentication, Emails, "Reset password": nel testo inserire `{{ .Token }}`,
   per esempio `Il tuo codice è {{ .Token }}`. Senza questa modifica l'email contiene un link che l'app non usa.
5. **App.** Compilare con i valori della sezione "Collegare l'app".
6. **Dopo aver creato il proprio account**, in Authentication disattivare le nuove registrazioni: nessun altro potrà iscriversi.

Limiti di questa strada:

- Render si ferma dopo 15 minuti senza richieste e riparte in circa un minuto. L'app intanto funziona con i dati sul telefono.
- Supabase, senza un proprio servizio SMTP, invia 2 email all'ora e solo agli indirizzi del team del progetto.
- Il piano gratuito di Supabase non ha backup. "Esporta i miei dati", nell'app, salva una copia dei propri.
- GitHub sospende i lavori programmati dopo 60 giorni senza modifiche al repository: si riattivano dalla pagina Actions.

## Un proprio server

Requisiti: Python 3.12 o successivo, un progetto Supabase (o PostgreSQL 16).

### 1. Database

1. Creare un progetto su [supabase.com](https://supabase.com).
2. Applicare le migrazioni, in ordine, con la CLI (`supabase link` e poi `supabase db push`) o dal SQL Editor:
   `supabase/migrations/20261227000001_schema.sql` e `20261227000002_security.sql`.
3. In Authentication attivare l'accesso con email e password.

### 2. Variabili

```bash
cd backend
cp .env.example .env   # poi compilare
```

| Variabile | Dove si trova |
|---|---|
| `DATABASE_URL` | Supabase, pulsante Connect, "Session pooler" |
| `SUPABASE_URL` | Supabase, impostazioni API |
| `SUPABASE_JWT_SECRET` | Solo per progetti con firma HS256. Con le chiavi asimmetriche va lasciata vuota |

### 3. Avvio

```bash
python3 -m venv .venv
.venv/bin/pip install -e ".[dev]"
set -a; . ./.env; set +a
.venv/bin/python -m app.worker load
.venv/bin/uvicorn app.main:create_app --factory --port 8000
```

`load` carica catene, negozi, prodotti e catalogo e si può ripetere. Controllo: `curl http://localhost:8000/health`. La documentazione
interattiva è su `/docs`.

Con Docker, dalla radice del repository: `docker build -f backend/Dockerfile -t grocery-backend .`

In produzione servono HTTPS davanti al servizio e un secondo processo `python -m app.worker run`.

## Collegare l'app

In `android/local.properties`:

```properties
grocery.api.url=https://api.esempio.it
grocery.supabase.url=https://xxxx.supabase.co
grocery.supabase.key=chiave_publishable
```

Senza questi valori l'app funziona solo sul telefono e lo dichiara nella schermata Account.

## Test

```bash
cd backend && .venv/bin/ruff check . && .venv/bin/pytest   # serve PostgreSQL 16 locale (PG_BIN)
scripts/e2e.sh                                             # dalla radice: client Android contro backend reale
```
