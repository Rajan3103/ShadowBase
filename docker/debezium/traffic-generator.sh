#!/usr/bin/env bash
# traffic-generator.sh — pretends to be a busy production application.
#
# It keeps changing rows in the "production" MySQL table shadowbase_cdc.customers:
# mostly INSERTs, some UPDATEs, a few DELETEs. Debezium sees every change in the binlog and
# sends it to Kafka, the replayer replays it onto the sandbox, and the dashboard counts it.
#
# Normally it runs as the "traffic-generator" service of docker-compose.yml (profile "traffic"):
#   docker compose --env-file .\.env -f .\docker\debezium\docker-compose.yml --profile traffic up -d
#
# Settings (environment variables):
#   MYSQL_HOST / MYSQL_PORT        where MySQL is            (default mysql-cdc / 3306)
#   MYSQL_USER / MYSQL_PASSWORD    login                     (default root / required)
#   MYSQL_DATABASE                 database                  (default shadowbase_cdc)
#   TRAFFIC_INTERVAL_SECONDS       pause between changes     (default 2)
#   TRAFFIC_COUNT                  stop after this many changes; 0 = run forever (default 0)
#   TRAFFIC_MIN_ROWS               never DELETE below this many rows (default 20)

set -u

HOST="${MYSQL_HOST:-mysql-cdc}"
PORT="${MYSQL_PORT:-3306}"
USER_NAME="${MYSQL_USER:-root}"
DATABASE="${MYSQL_DATABASE:-shadowbase_cdc}"
INTERVAL="${TRAFFIC_INTERVAL_SECONDS:-2}"
COUNT="${TRAFFIC_COUNT:-0}"
MIN_ROWS="${TRAFFIC_MIN_ROWS:-20}"

if [ -z "${MYSQL_PASSWORD:-}" ]; then
  echo "[traffic] MYSQL_PASSWORD is not set." >&2
  exit 1
fi
# MYSQL_PWD gives the password to the mysql client without putting it on the command line.
export MYSQL_PWD="$MYSQL_PASSWORD"

# Runs one SQL text and prints the result without headers.
sql() {
  mysql -h "$HOST" -P "$PORT" -u "$USER_NAME" --batch --skip-column-names "$DATABASE" -e "$1"
}

# 1. Wait until MySQL answers (it may still be starting).
for attempt in $(seq 1 60); do
  if sql "SELECT 1" >/dev/null 2>&1; then
    break
  fi
  echo "[traffic] waiting for MySQL at $HOST:$PORT ($attempt/60)..."
  sleep 2
done
if ! sql "SELECT 1" >/dev/null 2>&1; then
  echo "[traffic] MySQL at $HOST:$PORT did not answer. Giving up." >&2
  exit 1
fi

# 2. Make sure the table exists (same columns as in docker/README.md).
sql "CREATE TABLE IF NOT EXISTS customers (
       id INT AUTO_INCREMENT PRIMARY KEY,
       name VARCHAR(100),
       email VARCHAR(255)
     );"

FIRST_NAMES=(Asha Ravi Meena Arjun Divya Kiran Priya Rohan Sneha Vikram Anita Karthik Lakshmi Naveen Pooja)
LAST_NAMES=(Iyer Sharma Reddy Nair Gupta Rao Menon Patel Das Pillai)

random_name() {
  echo "${FIRST_NAMES[$((RANDOM % ${#FIRST_NAMES[@]}))]} ${LAST_NAMES[$((RANDOM % ${#LAST_NAMES[@]}))]}"
}

echo "[traffic] writing to $DATABASE.customers on $HOST:$PORT every ${INTERVAL}s (count: ${COUNT:-0}, 0 = forever). Ctrl+C or 'docker compose stop traffic-generator' to stop."

done_count=0
while [ "$COUNT" -eq 0 ] || [ "$done_count" -lt "$COUNT" ]; do
  rows=$(sql "SELECT COUNT(*) FROM customers;" 2>/dev/null || echo 0)
  dice=$((RANDOM % 100))

  if [ "$rows" -lt 1 ] || [ "$dice" -lt 60 ]; then
    # 60%: a new customer signs up.
    name=$(random_name)
    email="$(echo "$name" | tr 'A-Z ' 'a-z.')$((RANDOM % 1000))@example.com"
    sql "INSERT INTO customers (name, email) VALUES ('$name', '$email');" \
      && echo "[traffic] INSERT  $name <$email>"
  elif [ "$dice" -lt 90 ] || [ "$rows" -le "$MIN_ROWS" ]; then
    # 30%: a customer changes their email address.
    id=$(sql "SELECT id FROM customers ORDER BY RAND() LIMIT 1;")
    email="user$((RANDOM % 10000))@example.com"
    sql "UPDATE customers SET email = '$email' WHERE id = $id;" \
      && echo "[traffic] UPDATE  id=$id email=$email"
  else
    # 10%: a customer leaves (only when there are enough rows).
    id=$(sql "SELECT id FROM customers ORDER BY RAND() LIMIT 1;")
    sql "DELETE FROM customers WHERE id = $id;" \
      && echo "[traffic] DELETE  id=$id"
  fi

  done_count=$((done_count + 1))
  sleep "$INTERVAL"
done

echo "[traffic] done: $done_count changes."
