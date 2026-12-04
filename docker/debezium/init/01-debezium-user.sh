#!/bin/bash
# 01-debezium-user.sh — first-start setup of the CDC MySQL ("production") database.
#
# The mysql image runs every script in /docker-entrypoint-initdb.d once, the first time the
# container starts with an EMPTY data volume (an existing volume skips it; see docker/README.md).
# It creates:
#   - the "debezium" user that the connector logs in with (password: DEBEZIUM_DB_PASSWORD)
#   - the shadowbase_cdc.customers table that the connector watches
set -euo pipefail

if [ -z "${DEBEZIUM_DB_PASSWORD:-}" ]; then
  echo "[init] DEBEZIUM_DB_PASSWORD is not set; skipping the debezium user." >&2
  exit 0
fi

# Escape single quotes for SQL ('' inside '...').
PASSWORD_SQL=${DEBEZIUM_DB_PASSWORD//\'/\'\'}

mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" <<SQL
CREATE USER IF NOT EXISTS 'debezium'@'%' IDENTIFIED BY '${PASSWORD_SQL}';
GRANT SELECT, RELOAD, SHOW DATABASES, REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'debezium'@'%';
FLUSH PRIVILEGES;

CREATE DATABASE IF NOT EXISTS shadowbase_cdc;
CREATE TABLE IF NOT EXISTS shadowbase_cdc.customers (
  id INT AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(100),
  email VARCHAR(255)
);
SQL

echo "[init] created the debezium user and shadowbase_cdc.customers"
