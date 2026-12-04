#!/bin/sh
# register-connector.sh — registers the Debezium MySQL connector with Kafka Connect.
#
# Runs once as the "connector-init" service (docker-compose.yml) after Kafka Connect is up.
# connector-config.json keeps the password as the placeholder ${DEBEZIUM_DB_PASSWORD} (no secret
# in git); this script fills it in from the environment and sends the config.
#   - not registered yet  → POST /connectors               (create it)
#   - already registered  → PUT  /connectors/<name>/config  (update it, e.g. a new password)
set -eu

CONNECT_URL="${CONNECT_URL:-http://connect:8083}"
CONFIG_FILE="${CONFIG_FILE:-/config/connector-config.json}"
NAME="shadowbase-mysql-connector"

if [ -z "${DEBEZIUM_DB_PASSWORD:-}" ]; then
  echo "[connector-init] DEBEZIUM_DB_PASSWORD is not set." >&2
  exit 1
fi

# 1. Wait for Kafka Connect (up to ~3 minutes).
i=0
until curl -fs "$CONNECT_URL/" >/dev/null 2>&1; do
  i=$((i + 1))
  if [ "$i" -gt 60 ]; then
    echo "[connector-init] Kafka Connect at $CONNECT_URL did not answer." >&2
    exit 1
  fi
  echo "[connector-init] waiting for Kafka Connect..."
  sleep 3
done

# 2. Fill in the password.
#    awk reads it from the environment (ENVIRON: nothing in it counts as a special character),
#    puts a backslash before any backslash or double quote (so the JSON stays valid), and
#    replaces the placeholder by plain text search (index/substr), not by a pattern.
FULL_CONFIG=$(awk -f /dev/stdin "$CONFIG_FILE" <<'AWK'
BEGIN {
  pw = ENVIRON["DEBEZIUM_DB_PASSWORD"]
  backslash = sprintf("%c", 92)
  quote = sprintf("%c", 34)
  safe = ""
  for (k = 1; k <= length(pw); k++) {
    c = substr(pw, k, 1)
    if (c == backslash || c == quote) safe = safe backslash c
    else safe = safe c
  }
  placeholder = "${DEBEZIUM_DB_PASSWORD}"
}
{
  line = $0
  result = ""
  while ((i = index(line, placeholder)) > 0) {
    result = result substr(line, 1, i - 1) safe
    line = substr(line, i + length(placeholder))
  }
  print result line
}
AWK
)

# 3. Create, or update if it already exists.
status=$(curl -s -o /dev/null -w '%{http_code}' "$CONNECT_URL/connectors/$NAME")
if [ "$status" = "200" ]; then
  # PUT wants only the inner "config" object: keep what follows "config": and drop the last }.
  INNER=$(printf '%s' "$FULL_CONFIG" | tr -d '\n' | sed -e 's/^.*"config"[[:space:]]*:[[:space:]]*//' -e 's/}[[:space:]]*$//')
  curl -fsS -X PUT -H 'Content-Type: application/json' --data "$INNER" "$CONNECT_URL/connectors/$NAME/config" >/dev/null
  echo "[connector-init] updated connector $NAME"
else
  curl -fsS -X POST -H 'Content-Type: application/json' --data "$FULL_CONFIG" "$CONNECT_URL/connectors" >/dev/null
  echo "[connector-init] registered connector $NAME"
fi
