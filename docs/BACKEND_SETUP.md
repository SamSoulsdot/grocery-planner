# Configurare il backend

Requisiti: Python 3.12 o successivo, un progetto Supabase (o PostgreSQL 16).

## 1. Database

1. Creare un progetto su [supabase.com](https://supabase.com).
2. Applicare le migrazioni, in ordine, con la CLI (`supabase link` e poi `supabase db push`) o dal SQL Editor:
   `supabase/migrations/20261227000001_schema.sql` e `20261227000002_security.sql`.
3. In Authentication attivare l'accesso con email e password.

## 2. Variabili

```bash
cd backend
cp .env.example .env   # poi compilare
```

| Variabile | Dove si trova |
|---|---|
| `DATABASE_URL` | Supabase, pulsante Connect, "Session pooler" |
| `SUPABASE_URL` | Supabase, impostazioni API |
| `SUPABASE_JWT_SECRET` | Solo per progetti con firma HS256. Con le chiavi asimmetriche va lasciata vuota |

## 3. Avvio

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

## 4. Collegare l'app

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
