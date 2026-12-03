# ShadowBase – Docker (CDC pipeline)

Docker setup for ShadowBase's **change data capture (CDC)** pipeline: a MySQL "production" database whose changes are read from its binlog by **Debezium** and written to **Kafka**.

```
MySQL 8.4 (binlog, ROW format) → Debezium MySQL connector (Kafka Connect :8083) → Kafka topic
                                                   shadowbase_mysql.shadowbase_cdc.customers
                                                                → replayer (not in Docker here) → sandbox PostgreSQL
```

The SQL Editor's shadow databases are **not** started here: the [backend](../backend/README.md) starts those itself with Testcontainers.

## What's in this folder

```
docker/
└── debezium/
    ├── docker-compose.yml       # Kafka, Debezium Connect and MySQL (with health checks)
    ├── connector-config.json    # The Debezium MySQL connector "shadowbase-mysql-connector"
    ├── validate-config.ps1      # Checks the compose file and connector JSON
    ├── health-check.ps1         # Checks the containers, the Connect API and the connector
    └── verify-insert-event.ps1  # Checks that an INSERT reached the Kafka topic
```

## Services

| Service | Container | Image | Host port(s) |
|---|---|---|---|
| Kafka (KRaft, no ZooKeeper) | `shadowbase-kafka` | `quay.io/debezium/kafka:3.7` | `9092`, `9094` |
| Debezium Connect | `shadowbase-debezium` | `quay.io/debezium/connect:3.7` | `8083` |
| MySQL (CDC source) | `shadowbase-mysql-cdc` | `mysql:8.4` | `3309` → 3306 |

- **Kafka:** containers use `kafka:9092`. Programs on your computer must use **`localhost:9094`**.
- **MySQL:** binlog is on (`ROW` format, full row images). Database `shadowbase_cdc` is created on first start, and data is kept in the `mysql_cdc_data` volume.
- **Debezium Connect** waits until Kafka is healthy before it starts.

## Prerequisites

- Docker Desktop, **running**.
- A `.env` file in the **repository root** (copy `.env.example`):

  ```powershell
  cd d:\ShadowBase
  Copy-Item .env.example .env
  notepad .env        # set MYSQL_ROOT_PASSWORD
  ```

  `.env` is in `.gitignore`. Never commit it.

All commands below run from the **repository root** (PowerShell).

## 1. Check the configuration (optional)

```powershell
.\docker\debezium\validate-config.ps1
```

## 2. Start the services

```powershell
docker compose --env-file .\.env -f .\docker\debezium\docker-compose.yml up -d
docker compose --env-file .\.env -f .\docker\debezium\docker-compose.yml ps
```

Wait until all three show `healthy` (about a minute the first time).

## 3. Prepare MySQL (first time only)

The connector logs in as a MySQL user called `debezium`, and watches the table `shadowbase_cdc.customers`. Neither is created automatically, so create them:

```powershell
docker exec -it shadowbase-mysql-cdc mysql -uroot -p
```

Enter your `MYSQL_ROOT_PASSWORD`, then run (choose your own password for `debezium`):

```sql
CREATE USER IF NOT EXISTS 'debezium'@'%' IDENTIFIED BY 'choose-a-password';
GRANT SELECT, RELOAD, SHOW DATABASES, REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'debezium'@'%';
FLUSH PRIVILEGES;

USE shadowbase_cdc;
CREATE TABLE IF NOT EXISTS customers (
  id INT AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(100),
  email VARCHAR(255)
);
EXIT;
```

## 4. Register the connector

`connector-config.json` keeps the password as the placeholder `${DEBEZIUM_DB_PASSWORD}`, so no secret is committed. Kafka Connect does not fill that placeholder in by itself, so replace it while sending the config:

```powershell
$env:DEBEZIUM_DB_PASSWORD = "choose-a-password"     # the password from step 3
$config = (Get-Content .\docker\debezium\connector-config.json -Raw).Replace('${DEBEZIUM_DB_PASSWORD}', $env:DEBEZIUM_DB_PASSWORD)
Invoke-RestMethod -Method Post -Uri http://localhost:8083/connectors -ContentType 'application/json' -Body $config
```

To change the config later, delete the connector first, then register it again:

```powershell
Invoke-RestMethod -Method Delete -Uri http://localhost:8083/connectors/shadowbase-mysql-connector
```

## 5. Check that it works

```powershell
Invoke-RestMethod http://localhost:8083/                                                   # Connect is up
Invoke-RestMethod http://localhost:8083/connectors                                         # registered connectors
Invoke-RestMethod http://localhost:8083/connectors/shadowbase-mysql-connector/status       # should be RUNNING
.\docker\debezium\health-check.ps1                                                         # all checks at once
```

Insert a row and confirm Debezium sent it to Kafka:

```powershell
docker exec -it shadowbase-mysql-cdc mysql -uroot -p -e "INSERT INTO shadowbase_cdc.customers (name, email) VALUES ('Asha', 'asha@example.com');"
.\docker\debezium\verify-insert-event.ps1 -Email asha@example.com
```

You should see `[PASS] Matching INSERT event found in Kafka.`

**Replay it onto a sandbox:** start the [replayer](../replayer/README.md#run-it) with `KAFKA_BOOTSTRAP_SERVERS=localhost:9094`. It reads this topic by default, replays each change on the active sandbox's database, and reports to the backend, so the Dashboard's counters and error console update.

In the app, the **Dashboard → CDC pipeline** panel reads this connector status (through the frontend's `/connect` proxy, which forwards to port 8083). With mock data off, they show **RUNNING** in green.

## Stop the services

```powershell
docker compose --env-file .\.env -f .\docker\debezium\docker-compose.yml down
```

This keeps the MySQL data. `down -v` also deletes the `mysql_cdc_data` volume, so only use it when you want to start from scratch.

## Troubleshooting

| Problem | Fix |
|---|---|
| `Set MYSQL_ROOT_PASSWORD in .env` | Create `.env` in the repo root and pass `--env-file .\.env` |
| Connector `FAILED`, "Access denied for user 'debezium'" | Do step 3, and register with the same password (step 4) |
| Connector status gives 404 | It isn't registered yet: do step 4 |
| A host program can't connect to Kafka | Use `localhost:9094` (not 9092) |
| `cd docker/debezium && docker compose up -d` fails | Windows PowerShell 5.1 has no `&&`, and the compose file needs the root `.env`: use the command in step 2 |

## Known limitations

- Only `shadowbase_cdc.customers` is captured. To capture more tables, add them to `table.include.list` in `connector-config.json`, and add their topics to the replayer's `KAFKA_TOPICS`.
