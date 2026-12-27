#!/usr/bin/env bash
# Prova end-to-end: PostgreSQL usa e getta + migrazioni + backend reale + client Android (moduli JVM).
# Solo l'accesso è simulato, perché Supabase Auth richiede un progetto. Requisiti: PostgreSQL 16, JDK 17+, backend/.venv
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
PG_BIN=${PG_BIN:-/usr/lib/postgresql/16/bin}
WORK=$(mktemp -d); chmod 755 "$WORK"
PG_PORT=${PG_PORT:-55433} API_PORT=${API_PORT:-8011} AUTH_PORT=${AUTH_PORT:-8012}
as_pg() { if [ "$(id -u)" = 0 ]; then (cd "$WORK" && runuser -u postgres -- "$@"); else "$@"; fi; }
cleanup() {
  kill ${API_PID:-} ${AUTH_PID:-} 2>/dev/null || true
  as_pg "$PG_BIN/pg_ctl" -D "$WORK/pg/data" stop -m immediate >/dev/null 2>&1 || true
  rm -rf "$WORK"
}
trap cleanup EXIT
mkdir "$WORK/pg"; [ "$(id -u)" = 0 ] && chown postgres "$WORK/pg"
as_pg "$PG_BIN/initdb" -D "$WORK/pg/data" -A trust -U postgres -E UTF8 >/dev/null
as_pg "$PG_BIN/pg_ctl" -D "$WORK/pg/data" -o "-p $PG_PORT -k $WORK/pg -c listen_addresses=127.0.0.1 -c fsync=off" -l "$WORK/pg/log" -w start >/dev/null
export DATABASE_URL="postgresql://postgres@127.0.0.1:$PG_PORT/postgres"
export SUPABASE_URL="http://127.0.0.1:$AUTH_PORT" SUPABASE_JWT_SECRET="segreto-valido-solo-nei-test-0123456789"
for file in "$ROOT/backend/tests/supabase_shim.sql" "$ROOT"/supabase/migrations/*.sql; do
  "$PG_BIN/psql" -q -v ON_ERROR_STOP=1 "$DATABASE_URL" -f "$file"
done
cd "$ROOT/backend"
PY=${PYTHON:-.venv/bin/python}
$PY -m app.worker load >/dev/null
TODAY=$(date +%F)
printf 'ean;ingrediente;prezzo;quantita;unita;rilevato_il;offerta;prezzo_pieno;valida_dal;valida_al;riferimento\n;burro;1.99;250;g;%s;no;;;;e2e-1\n' "$TODAY" > "$WORK/listino.csv"
$PY -m app.worker import --chain lidl --file "$WORK/listino.csv" --source "Dato di prova e2e"
$PY -m uvicorn app.main:create_app --factory --port "$API_PORT" --no-access-log >"$WORK/api.log" 2>&1 & API_PID=$!
$PY -m uvicorn tests.fake_auth:app --port "$AUTH_PORT" --no-access-log >"$WORK/auth.log" 2>&1 & AUTH_PID=$!
for _ in $(seq 60); do curl -fs --noproxy '*' "http://127.0.0.1:$API_PORT/health" >/dev/null && curl -s --noproxy '*' "http://127.0.0.1:$AUTH_PORT/" >/dev/null && break; sleep 0.25; done
cd "$ROOT/android"
E2E_API_URL="http://127.0.0.1:$API_PORT" E2E_AUTH_URL="http://127.0.0.1:$AUTH_PORT" \
  ./gradlew :cloud:test --rerun --tests '*EndToEndTest' --console=plain "$@" || { tail -50 "$WORK/api.log"; exit 1; }
