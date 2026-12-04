#!/usr/bin/env bash
# e2e-smoke.sh — checks that the whole ShadowBase pipeline works, end to end.
#
# Start the full stack first (repository root):   docker compose up -d --build
# Then run (Git Bash on Windows, or any bash):    bash scripts/e2e-smoke.sh
#
# What it does, step by step (it stops with "FAIL" at the first problem):
#   1. waits for the backend and the frontend
#   2. signs in as the demo admin (POST /api/auth/login)
#   3. waits until the Debezium connector is RUNNING
#   4. creates a sandbox with a PostgreSQL container and a "customers" table in it
#   5. inserts rows into the "production" MySQL (shadowbase_cdc.customers)
#   6. waits until the replayer has replayed them: the rows must appear in the SANDBOX
#      database, and the dashboard metrics (GET /api/metrics) must count them
#
# Settings (environment variables):
#   BACKEND_URL (http://localhost:8080)   FRONTEND_URL (http://localhost:3000)
#   CONNECT_URL (http://localhost:8083)   MYSQL_ROOT_PASSWORD (read from .env if not set)
#   ADMIN_EMAIL / ADMIN_PASSWORD (the demo admin)   ROWS (5)
set -uo pipefail

BACKEND_URL="${BACKEND_URL:-http://localhost:8080}"
FRONTEND_URL="${FRONTEND_URL:-http://localhost:3000}"
CONNECT_URL="${CONNECT_URL:-http://localhost:8083}"
ADMIN_EMAIL="${ADMIN_EMAIL:-admin@shadowbase.dev}"
ADMIN_PASSWORD="${ADMIN_PASSWORD:-admin123}"
ROWS="${ROWS:-5}"
CDC_CONTAINER="${CDC_CONTAINER:-shadowbase-mysql-cdc}"

# MYSQL_ROOT_PASSWORD from .env, if it isn't in the environment.
if [ -z "${MYSQL_ROOT_PASSWORD:-}" ] && [ -f .env ]; then
  MYSQL_ROOT_PASSWORD=$(grep -E '^MYSQL_ROOT_PASSWORD=' .env | head -1 | cut -d= -f2- | tr -d '\r')
fi

PY=$(command -v python3 || command -v python)
step() { echo; echo "==> $*"; }
ok()   { echo "    ok: $*"; }
fail() { echo "    FAIL: $*" >&2; exit 1; }
# json <field path> : reads JSON from stdin and prints a field, e.g. json token / json user.id
json() { "$PY" -c "import json,sys; d=json.load(sys.stdin)
for k in sys.argv[1].split('.'): d = d[int(k)] if isinstance(d, list) else d[k]
print(d)" "$1"; }
# wait_for <seconds> <description> <command...> : retries the command every 3 s
wait_for() {
  local limit=$1 what=$2; shift 2
  local waited=0
  until "$@" >/dev/null 2>&1; do
    waited=$((waited + 3))
    [ "$waited" -ge "$limit" ] && fail "timed out after ${limit}s waiting for $what"
    sleep 3
  done
  ok "$what"
}
api() { # api <METHOD> <path> [json body]  (uses $TOKEN)
  if [ $# -ge 3 ]; then
    curl -fsS -X "$1" "$BACKEND_URL$2" -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d "$3"
  else
    curl -fsS -X "$1" "$BACKEND_URL$2" -H "Authorization: Bearer $TOKEN"
  fi
}

step "1. Backend and frontend are up"
wait_for 300 "backend answers $BACKEND_URL/api/auth/ping" curl -fs "$BACKEND_URL/api/auth/ping"
wait_for 120 "frontend answers $FRONTEND_URL" curl -fs "$FRONTEND_URL/"
wait_for 60 "frontend forwards /api to the backend" curl -fs "$FRONTEND_URL/api/auth/ping"

step "2. Sign in as $ADMIN_EMAIL"
LOGIN=$(curl -fsS -X POST "$BACKEND_URL/api/auth/login" -H 'Content-Type: application/json' \
  -d "{\"email\":\"$ADMIN_EMAIL\",\"password\":\"$ADMIN_PASSWORD\"}") || fail "login failed"
TOKEN=$(echo "$LOGIN" | json token)
ADMIN_ID=$(echo "$LOGIN" | json user.id)
ok "token received (user $ADMIN_ID)"
code=$(curl -s -o /dev/null -w '%{http_code}' "$BACKEND_URL/api/metrics")
[ "$code" = "401" ] || fail "GET /api/metrics without a token should be 401, got $code"
ok "the API refuses calls without a token (401)"

step "3. Debezium connector is RUNNING"
connector_running() {
  curl -fs "$CONNECT_URL/connectors/shadowbase-mysql-connector/status" | grep -q '"state":"RUNNING"'
}
wait_for 300 "connector shadowbase-mysql-connector RUNNING" connector_running

step "4. Sandbox with a PostgreSQL container and a customers table"
SANDBOX=$(api POST /api/sandboxes "{\"name\":\"e2e-$(date +%s)\",\"userId\":\"$ADMIN_ID\",\"initialContainers\":[]}") \
  || fail "could not create a sandbox"
SANDBOX_ID=$(echo "$SANDBOX" | json id)
ok "sandbox $SANDBOX_ID"
api POST "/api/sandboxes/$SANDBOX_ID/containers" \
  '{"databaseType":"POSTGRESQL","databaseName":"shop","username":"shadow","password":"shadow"}' >/dev/null \
  || fail "could not add a PostgreSQL container (does the backend have the Docker socket?)"
container_running() { api GET "/api/sandboxes/$SANDBOX_ID/containers" | grep -q '"status":"RUNNING"'; }
wait_for 240 "PostgreSQL container RUNNING" container_running
api POST "/api/sandboxes/$SANDBOX_ID/query" \
  '{"sql":"CREATE TABLE IF NOT EXISTS customers (id INT PRIMARY KEY, name VARCHAR(100), email VARCHAR(255))"}' >/dev/null \
  || fail "could not create the customers table in the sandbox"
ok "customers table created in the sandbox"
BEFORE=$(api GET /api/metrics | json replayed)
ok "metrics before: replayed=$BEFORE"
# Give the replayer time to discover the new sandbox (it re-checks every 5 s).
sleep 10

step "5. Insert $ROWS rows into the production MySQL"
[ -n "${MYSQL_ROOT_PASSWORD:-}" ] || fail "MYSQL_ROOT_PASSWORD is not set (and not found in .env)"
VALUES=""
for n in $(seq 1 "$ROWS"); do
  VALUES="$VALUES${VALUES:+,}('E2E User $n','e2e$n.$(date +%s)@example.com')"
done
docker exec -e MYSQL_PWD="$MYSQL_ROOT_PASSWORD" "$CDC_CONTAINER" \
  mysql -uroot shadowbase_cdc -e "INSERT INTO customers (name, email) VALUES $VALUES;" \
  || fail "could not insert into $CDC_CONTAINER"
ok "inserted $ROWS rows"

step "6. Rows replayed into the sandbox and counted by the dashboard metrics"
rows_in_sandbox() {
  local count
  count=$(api POST "/api/sandboxes/$SANDBOX_ID/query" \
    "{\"sql\":\"SELECT COUNT(*) FROM customers WHERE name LIKE 'E2E User %'\"}" | json rows.0.0)
  [ "${count:-0}" -ge "$ROWS" ]
}
wait_for 180 "the $ROWS rows are in the sandbox database" rows_in_sandbox
metrics_counted() { [ "$(api GET /api/metrics | json replayed)" -ge $((BEFORE + ROWS)) ]; }
wait_for 60 "GET /api/metrics counts them" metrics_counted

echo
echo "PASS: production MySQL → Debezium → Kafka → replayer → sandbox PostgreSQL → metrics"
