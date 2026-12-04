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
    ├── traffic-generator.sh     # Fake production traffic (the optional "traffic-generator" service)
    ├── register-connector.sh    # Registers the connector (run by the "connector-init" service)
    ├── init/01-debezium-user.sh # First start: creates the debezium user and the customers table
    └── verify-insert-event.ps1  # Checks that an INSERT reached the Kafka topic
```

## Services

| Service | Container | Image | Host port(s) |
|---|---|---|---|
| Kafka (KRaft, no ZooKeeper) | `shadowbase-kafka` | `quay.io/debezium/kafka:3.7` | `9092`, `9094` |
| Debezium Connect | `shadowbase-debezium` | `quay.io/debezium/connect:3.7` | `8083` |
| MySQL (CDC source) | `shadowbase-mysql-cdc` | `mysql:8.4` | `3309` → 3306 |
| Connector setup *(runs once, then exits)* | `shadowbase-connector-init` | `curlimages/curl` | — |
| Traffic generator *(optional, profile `traffic`)* | `shadowbase-traffic-generator` | `mysql:8.4` | — |

- **Kafka:** containers use `kafka:9092`. Programs on your computer must use **`localhost:9094`**.
- **MySQL:** binlog is on (`ROW` format, full row images). Database `shadowbase_cdc` is created on first start, and data is kept in the `mysql_cdc_data` volume.
- **Debezium Connect** waits until Kafka is healthy before it starts.

## Prerequisites

- Docker Desktop, **running**.
- A `.env` file in the **repository root** (copy `.env.example`):

  ```powershell
  cd d:\ShadowBase
  Copy-Item .env.example .env
  notepad .env        # set MYSQL_ROOT_PASSWORD and DEBEZIUM_DB_PASSWORD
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

Wait until `kafka`, `connect` and `mysql-cdc` show `healthy` (about a minute the first time); `connector-init` then runs once and exits.

> **The whole system at once:** the `docker-compose.yml` in the repository root includes this stack and adds the backend, replayer and frontend: `docker compose up -d --build` (see the [root README](../README.md)).

## 3. Debezium user, table and connector (automatic)

Nothing to do by hand any more:

- **On the first start** (empty `mysql_cdc_data` volume), `init/01-debezium-user.sh` creates the MySQL user **`debezium`** with the replication permissions it needs. Its password is `DEBEZIUM_DB_PASSWORD` from `.env`. The script also creates the table **`shadowbase_cdc.customers`**.
- **On every start**, the one-shot **`connector-init`** service waits for Kafka Connect, then registers the connector. It fills the password into `connector-config.json` (which keeps only the `${DEBEZIUM_DB_PASSWORD}` placeholder, so no secret is committed). If the connector already exists, it updates its config instead. Check it with `docker logs shadowbase-connector-init`: you should see `registered connector shadowbase-mysql-connector`.

> **Already had the stack running before this?** Your existing volume skips the first-start script, so your `debezium` user keeps its old password. Put that password in `.env` as `DEBEZIUM_DB_PASSWORD`, and `connector-init` will use it. Or start from scratch with `down -v` (this deletes the CDC test data).

**The manual way** (only if you start the containers without compose):

```powershell
docker exec -it shadowbase-mysql-cdc mysql -uroot -p      # then run the SQL in init/01-debezium-user.sh
$env:DEBEZIUM_DB_PASSWORD = "your-debezium-password"
$config = (Get-Content .\docker\debezium\connector-config.json -Raw).Replace('${DEBEZIUM_DB_PASSWORD}', $env:DEBEZIUM_DB_PASSWORD)
Invoke-RestMethod -Method Post -Uri http://localhost:8083/connectors -ContentType 'application/json' -Body $config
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

## 6. Fake production traffic (optional)

Instead of inserting rows by hand, start the **traffic generator**. It behaves like a busy app: about every 2 seconds it changes `shadowbase_cdc.customers`. Roughly 60% of changes are INSERTs, 30% UPDATEs and 10% DELETEs, and it never deletes below 20 rows. Every change flows through Debezium → Kafka → [replayer](../replayer/README.md) → sandbox, and shows up on the Dashboard.

```powershell
docker compose --env-file .\.env -f .\docker\debezium\docker-compose.yml --profile traffic up -d
docker logs -f shadowbase-traffic-generator          # [traffic] INSERT  Asha Iyer <asha.iyer42@example.com> ...
docker compose --env-file .\.env -f .\docker\debezium\docker-compose.yml stop traffic-generator
```

It creates the `customers` table if needed. Settings (put them in `.env`):

| Variable | Default | Meaning |
|---|---|---|
| `TRAFFIC_INTERVAL_SECONDS` | `2` | Pause between changes |
| `TRAFFIC_COUNT` | `0` | Stop after this many changes (`0` = run until stopped) |

Without `--profile traffic` the generator doesn't start, so the normal `up -d` stays unchanged.

The **sandbox** needs a matching table for the replayed changes, for example (run it in the SQL Editor on the sandbox's PostgreSQL container):

```sql
CREATE TABLE customers (id INT PRIMARY KEY, name VARCHAR(100), email VARCHAR(255));
```

## Stop the services

```powershell
docker compose --env-file .\.env -f .\docker\debezium\docker-compose.yml down
```

This keeps the MySQL data. `down -v` also deletes the `mysql_cdc_data` volume, so only use it when you want to start from scratch.

## Troubleshooting

| Problem | Fix |
|---|---|
| `Set MYSQL_ROOT_PASSWORD in .env` | Create `.env` in the repo root and pass `--env-file .\.env` |
| Connector `FAILED`, "Access denied for user 'debezium'" | `DEBEZIUM_DB_PASSWORD` in `.env` doesn't match the `debezium` user's password (an older volume). Fix `.env`, then `docker compose ... up -d connector-init` |
| Connector status gives 404 | `connector-init` hasn't run or failed: `docker logs shadowbase-connector-init` |
| A host program can't connect to Kafka | Use `localhost:9094` (not 9092) |
| `traffic-generator` exits with `$'\r': command not found` | The script was saved with Windows line endings. `.gitattributes` keeps `*.sh` as LF; run `git rm --cached docker/debezium/traffic-generator.sh` then `git checkout -- docker/debezium/traffic-generator.sh`, or save it with LF in your editor |
| `cd docker/debezium && docker compose up -d` fails | Windows PowerShell 5.1 has no `&&`, and the compose file needs the root `.env`: use the command in step 2 |

## Known limitations

- Only `shadowbase_cdc.customers` is captured. To capture more tables, add them to `table.include.list` in `connector-config.json`, and add their topics to the replayer's `KAFKA_TOPICS`.
