#!/usr/bin/env bash
# Prova end-to-end: PostgreSQL usa e getta + migrazioni + PostgREST, il servizio usato da Supabase + client Android (moduli JVM).
# Solo l'accesso è simulato, perché Supabase Auth richiede un progetto.
# Requisiti: PostgreSQL 16, JDK 17+, backend/.venv e PostgREST: il programma "postgrest" oppure Docker.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
PG_BIN=${PG_BIN:-/usr/lib/postgresql/16/bin}
WORK=$(mktemp -d); chmod 755 "$WORK"
PG_PORT=${PG_PORT:-55433} REST_PORT=${REST_PORT:-8011} WEB_PORT=${WEB_PORT:-8012}
POSTGREST_IMAGE=${POSTGREST_IMAGE:-postgrest/postgrest:v14.18}
as_pg() { if [ "$(id -u)" = 0 ]; then (cd "$WORK" && runuser -u postgres -- "$@"); else "$@"; fi; }
cleanup() {
  kill ${REST_PID:-} ${WEB_PID:-} 2>/dev/null || true
  [ -z "${CONTAINER:-}" ] || docker rm -f "$CONTAINER" >/dev/null 2>&1 || true
  as_pg "$PG_BIN/pg_ctl" -D "$WORK/pg/data" stop -m immediate >/dev/null 2>&1 || true
  rm -rf "$WORK"
}
trap cleanup EXIT
mkdir "$WORK/pg"; [ "$(id -u)" = 0 ] && chown postgres "$WORK/pg"
as_pg "$PG_BIN/initdb" -D "$WORK/pg/data" -A trust -U postgres -E UTF8 >/dev/null
as_pg "$PG_BIN/pg_ctl" -D "$WORK/pg/data" -o "-p $PG_PORT -k $WORK/pg -c listen_addresses=127.0.0.1 -c fsync=off" -l "$WORK/pg/log" -w start >/dev/null
export DATABASE_URL="postgresql://postgres@127.0.0.1:$PG_PORT/postgres"
export POSTGREST_URL="http://127.0.0.1:$REST_PORT" SUPABASE_URL="http://127.0.0.1:$WEB_PORT" SUPABASE_JWT_SECRET="segreto-valido-solo-nei-test-0123456789"
for file in "$ROOT/backend/tests/supabase_shim.sql" "$ROOT"/supabase/migrations/*.sql; do
  "$PG_BIN/psql" -q -v ON_ERROR_STOP=1 "$DATABASE_URL" -f "$file"
done
cd "$ROOT/backend"
PY=${PYTHON:-.venv/bin/python}
$PY -m app.worker load >/dev/null
TODAY=$(date +%F)
printf 'ean;ingrediente;prezzo;quantita;unita;rilevato_il;offerta;prezzo_pieno;valida_dal;valida_al;riferimento\n;burro;1.99;250;g;%s;no;;;;e2e-1\n' "$TODAY" > "$WORK/listino.csv"
$PY -m app.worker import --chain lidl --file "$WORK/listino.csv" --source "Dato di prova e2e"
export PGRST_DB_URI="$DATABASE_URL" PGRST_DB_SCHEMAS=public PGRST_DB_ANON_ROLE=anon PGRST_JWT_SECRET="$SUPABASE_JWT_SECRET" \
  PGRST_JWT_AUD=authenticated PGRST_SERVER_HOST=127.0.0.1 PGRST_SERVER_PORT="$REST_PORT" PGRST_DB_MAX_ROWS=1000
if command -v "${POSTGREST:-postgrest}" >/dev/null; then
  "${POSTGREST:-postgrest}" >"$WORK/rest.log" 2>&1 & REST_PID=$!
else
  CONTAINER=$(docker run -d --network host $(env | sed -n 's/^\(PGRST_[A-Z_]*\)=.*/-e \1/p') "$POSTGREST_IMAGE")
fi
$PY -m uvicorn tests.fake_auth:app --port "$WEB_PORT" --no-access-log >"$WORK/web.log" 2>&1 & WEB_PID=$!
for _ in $(seq 120); do curl -fs --noproxy '*' "http://127.0.0.1:$WEB_PORT/rest/v1/chains?select=id" >/dev/null && break; sleep 0.25; done
cd "$ROOT/android"
E2E_URL="http://127.0.0.1:$WEB_PORT" ./gradlew :cloud:test --rerun --tests '*EndToEndTest' --console=plain "$@" || {
  tail -50 "$WORK/web.log"; [ -z "${CONTAINER:-}" ] && tail -50 "$WORK/rest.log" || docker logs --tail 50 "$CONTAINER"; exit 1; }
