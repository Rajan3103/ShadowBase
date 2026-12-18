#!/bin/bash
# 01-debezium-user.sh — first-start setup of the CDC MySQL ("production") database.
#
# The mysql image runs every script in /docker-entrypoint-initdb.d once, the first time the
# container starts with an EMPTY data volume (an existing volume skips it; see docker/README.md).
# It creates:
#   - the "debezium" user that the connector logs in with (password: DEBEZIUM_DB_PASSWORD)
#   - the shadowbase_cdc.customers table that the connector watches
#
# IMPORTANT: the mysql image *sources* .sh files that aren't executable, i.e. runs them inside
# its own startup script. So this file must NOT use "set -u / -e" or "exit": those would change
# or stop MySQL's own startup (that made the container exit with code 1). Everything is inside
# a function, and errors are reported with "return".

shadowbase_create_debezium_user() {
  if [ -z "${DEBEZIUM_DB_PASSWORD:-}" ]; then
    echo "[init] DEBEZIUM_DB_PASSWORD is not set; skipping the debezium user." >&2
    return 0
  fi

  # Escape single quotes for SQL ('' inside '...').
  local password_sql=${DEBEZIUM_DB_PASSWORD//\'/\'\'}

  if mysql -uroot -p"${MYSQL_ROOT_PASSWORD:-}" <<SQL
CREATE USER IF NOT EXISTS 'debezium'@'%' IDENTIFIED BY '${password_sql}';
GRANT SELECT, RELOAD, SHOW DATABASES, REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'debezium'@'%';
FLUSH PRIVILEGES;

CREATE DATABASE IF NOT EXISTS shadowbase_cdc;
CREATE TABLE IF NOT EXISTS shadowbase_cdc.customers (
  id INT AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(100),
  email VARCHAR(255)
);
SQL
  then
    echo "[init] created the debezium user and shadowbase_cdc.customers"
  else
    echo "[init] could not create the debezium user (see the MySQL error above)" >&2
    return 1
  fi
}

shadowbase_create_debezium_user
