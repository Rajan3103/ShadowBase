# ShadowBase – Stream Replayer

A Java program that **replays live database changes onto a shadow database**. It reads change events from Kafka (Debezium CDC events from the MySQL "production" database, or ShadowBase's own JSON events), turns each one into SQL, and runs it on the PostgreSQL container of the active sandbox. Every result is reported to the [backend](../backend/README.md), so the dashboard shows replayed queries, the error rate, live SQL errors and column usage.

```
MySQL (binlog) → Debezium → Kafka ─┐
ProducerMain (test events) → Kafka ┤→ KafkaConsumerService → CdcEventParser → SqlReplayService → sandbox PostgreSQL
                                   │                                         ├→ POST /api/metrics/record          (backend :8080)
                                   │                                         └→ POST /api/analysis/column-usage   (backend :8080)
                                   └ the sandbox's database is found via GET /api/sandboxes/... on the backend
```

## How it works

1. **`KafkaConsumerService`** subscribes to every topic in `KAFKA_TOPICS` (by default `shadowbase-events`, `shadowbase-topic` and the Debezium topic `shadowbase_mysql.shadowbase_cdc.customers`) and polls them. A shutdown hook stops it cleanly on Ctrl+C.
2. **`CdcEventParser`** understands three kinds of message:

   | Kind | Example | Becomes |
   |---|---|---|
   | **Debezium CDC event** (wrapped in `payload` or not) | `{ "op": "c", "after": {...}, "source": { "table": "customers" } }` | `op` `c` / `r` → INSERT, `u` → UPDATE, `d` → DELETE; the row's columns and values become the SQL data |
   | **ShadowBase event** (what `ProducerMain` sends) | `{ "eventId": "e-1", "id": 101, "operation": "INSERT", "table": "customers", "data": "101, 'Rohan', 'rohan@shadowbase.dev'", "sandboxId": "..." }` | Used as it is |
   | **Control event** | `{ "eventType": "SANDBOX_STOPPED", "sandboxId": "..." }` | `SANDBOX_CREATED` / `STARTED` / `STOPPED` / `DELETED`: forgets the cached connection for that sandbox, so the next event looks it up again (no SQL is run) |

3. **Which database?** **`SandboxConnectionService`** uses the event's `sandboxId` (or `SHADOWBASE_SANDBOX_ID`). It asks the backend for that sandbox's running container (`GET /api/sandboxes/{id}/containers`) and connects to it; the answer is cached. If there's no sandbox ID, **`SandboxDiscoveryService`** finds the latest sandbox created in the frontend (`/api/users` → `/api/sandboxes/user/{userId}`, refreshed every 5 seconds). If the backend can't be reached, it falls back to `SHADOWBASE_DB_URL`.
4. **`SqlReplayService`** builds and runs the SQL:

   | Operation | SQL |
   |---|---|
   | INSERT | `INSERT INTO <table> (<columns>) VALUES (<data>);` (columns only when the event has them) |
   | UPDATE | `UPDATE <table> SET <data> WHERE id = <id>;` |
   | DELETE | `DELETE FROM <table> WHERE id = <id>;` |

5. **`MessageProcessingService`** ties it together. It **skips duplicates** (an `eventId` it has already seen), reports each result to `POST /api/metrics/record` as `{ success, table, operation, sqlState, message }`, and has **`ColumnUsageReporter`** send the columns each event touched to `POST /api/analysis/column-usage`. These reports power the dashboard and the "heavily queried column" warnings. If the backend can't be reached, it prints a warning and keeps going.
6. **`ReplayMetrics`** counts total / successful / failed replays and the error rate (printed to the console).

**`ProducerMain`** sends four test events for the `customers` table: 2 INSERTs, 1 UPDATE and 1 DELETE. It uses the sandbox ID from its first argument, from `SHADOWBASE_SANDBOX_ID`, or the one found from the backend.

## Tech stack

| | |
|---|---|
| Language | Java **21** (builds and runs on 21 or newer, e.g. 25) |
| Messaging | Apache Kafka client 4.3 |
| JSON | Jackson 2.18 |
| Database | PostgreSQL JDBC driver |
| Build / tests | Maven (shade plugin builds one runnable jar), JUnit 5 |
| Container | `Dockerfile` (Temurin 21) |

## Prerequisites

| Tool | Check with |
|---|---|
| Java JDK **21+** | `java -version` |
| Maven 3.9+ | `mvn -version` |
| A Kafka broker | the [Docker CDC stack](../docker/README.md) (host port **9094**), or a single broker on 9092 |
| The [backend](../backend/README.md) on `localhost:8080` | to find sandboxes and to show metrics (optional, but needed for the dashboard) |
| A sandbox with a **running PostgreSQL container** | create it in the frontend (Sandboxes page), or set `SHADOWBASE_DB_URL` |

## Configuration

Everything is set with **environment variables** (defaults in brackets):

| Variable | Default | Purpose |
|---|---|---|
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | Kafka broker(s). Use **`localhost:9094`** with the Docker CDC stack |
| `KAFKA_TOPICS` | `shadowbase-events,shadowbase-topic,shadowbase_mysql.shadowbase_cdc.customers` | Topics the consumer reads (comma-separated) |
| `KAFKA_TOPIC` | `shadowbase-topic` | Topic `ProducerMain` writes to |
| `KAFKA_GROUP_ID` | `shadowbase-consumer-group` | Consumer group |
| `BACKEND_URL` | `http://localhost:8080` | Backend for sandbox lookup, metrics and column usage |
| `SHADOWBASE_SERVICE_KEY` | `shadowbase-local-dev-service-key` | Sent as `X-ShadowBase-Service-Key` on every backend call. Must equal the backend's `SHADOWBASE_SERVICE_KEY` (same default), or the backend answers 401 |
| `SHADOWBASE_SANDBOX_ID` | *(none)* | Replay into this sandbox when an event has no sandbox ID |
| `SHADOWBASE_USER_ID` | *(none)* | Whose sandboxes the discovery looks at (default: the first user, then the demo user) |
| `SHADOWBASE_DB_URL` | `jdbc:postgresql://localhost:5432/shadowbase` | Fallback database when no sandbox can be found |
| `SHADOWBASE_DB_USER` / `SHADOWBASE_DB_PASSWORD` | `postgres` / `postgres` | Login for the fallback database |

## Run it

**With the full pipeline** (Docker CDC stack + backend + a sandbox created in the frontend):

```powershell
cd replayer
$env:KAFKA_BOOTSTRAP_SERVERS = "localhost:9094"   # the Docker Kafka's port for host programs
mvn -B package -DskipTests                       # builds target/replayer-1.0-SNAPSHOT.jar
java -jar target/replayer-1.0-SNAPSHOT.jar       # starts the consumer (ConsumerMain)
```

Now insert a row into the CDC MySQL database (see [docker/README.md → Check that it works](../docker/README.md#5-check-that-it-works)). The replayer prints the event and the SQL it ran, and the Dashboard's counters go up.

**Send test events without MySQL/Debezium**, in a second terminal:

```powershell
cd replayer
$env:KAFKA_BOOTSTRAP_SERVERS = "localhost:9094"
mvn compile exec:java                             # ProducerMain (optionally: "-Dexec.args=<sandboxId>")
```

The sandbox database needs a matching table, for example:

```sql
CREATE TABLE customers (id INT PRIMARY KEY, name VARCHAR(100), email VARCHAR(255));
```

**With the whole system in Docker:** `docker compose up -d --build` in the repository root starts the replayer too, already connected to Kafka (`kafka:9092`), the backend and the service key.

**With Docker, on its own:**

```powershell
cd replayer
docker build -t shadowbase-replayer .
docker run --rm -e KAFKA_BOOTSTRAP_SERVERS=host.docker.internal:9094 -e BACKEND_URL=http://host.docker.internal:8080 shadowbase-replayer
```

(Inside a container, `localhost` is the container itself; `host.docker.internal` is your computer.)

## Tests

```powershell
cd replayer
mvn -B test                          # unit tests: no Kafka, database or backend needed
mvn -B test "-Dgroups=integration"   # integration test: needs PostgreSQL (below)
```

| Test | Covers |
|---|---|
| `CdcEventParserTest` | Debezium `c` / `r` / `u` / `d` events, ShadowBase events, control events |
| `MessageProcessingServiceTest` | The pipeline, metrics and column-usage reporting, control events, duplicate `eventId`s, backend down |
| `SqlReplayServiceSandboxTest` | Choosing the sandbox database, SQL building |
| `SandboxConnectionServiceTest`, `SandboxDiscoveryServiceTest` | Finding the sandbox via the backend, caching, fallbacks |
| `ColumnUsageReporterTest` | Which columns are reported for INSERT / UPDATE / DELETE |
| `BackendAuthTest` | Every backend request carries the service key |
| `KafkaConsumerServiceTest`, `KafkaProducerServiceTest` | Valid messages are processed, empty (tombstone) and broken JSON are skipped; messages are published as JSON |
| `ReplayerMetricsTest`, `ReplayerResultTest` | Counters and results |
| `SqlReplayerServiceTest` *(tag `integration`)* | Real SQL on PostgreSQL at `localhost:5432/shadowbase` (`postgres` / `postgres`) |

Integration tests are excluded from the normal run (`excludedGroups` in `pom.xml`). On GitHub, the unit tests run in the **replayer** job of `.github/workflows/ci.yml` (with a PostgreSQL service for the integration test setup), and the Docker image is built by its **docker** job.

## Folder structure

```
replayer/
├── pom.xml                                  # Java 21, Kafka, Jackson, PostgreSQL; shade (runnable jar), exec, surefire
├── Dockerfile                               # Builds the jar, runs ConsumerMain on Temurin 21
└── src/
    ├── main/java/com/shadowbase/
    │   ├── kafka/
    │   │   ├── KafkaConfig.java             # Broker, topics, group (from environment variables)
    │   │   ├── KafkaConsumerService.java    # Polls the topics, hands each message on
    │   │   └── KafkaProducerService.java    # Sends ShadowBaseMessage JSON
    │   ├── main/
    │   │   ├── ConsumerMain.java            # Start the replayer (the jar's main class)
    │   │   └── ProducerMain.java            # Send 4 test events
    │   ├── model/ShadowBaseMessage.java     # One change event (eventId, operation, table, data, columns, sandboxId)
    │   └── service/
    │       ├── CdcEventParser.java          # Debezium / ShadowBase / control JSON → ShadowBaseMessage
    │       ├── MessageProcessingService.java# Dedupe → replay → report metrics and column usage
    │       ├── SqlReplayService.java        # Build and run the SQL on the sandbox database
    │       ├── SandboxConnectionService.java# sandboxId → JDBC connection (via the backend, cached)
    │       ├── SandboxDiscoveryService.java # Find the active sandbox from the backend
    │       ├── ColumnUsageReporter.java     # POST column usage to the backend
    │       ├── BackendAuth.java             # Adds the service key to every backend request
    │       ├── ReplayMetrics.java           # Success / failure counters
    │       └── ReplayResult.java            # Result of one replay
    └── test/java/com/shadowbase/            # JUnit tests (see above)
```

## Known limitations

- **SQL is built by joining strings** (`data` is inserted as it is), so only replay trusted traffic.
- `UPDATE` and `DELETE` assume the table's key column is called `id`.
- Only the `customers` table is captured by the Debezium connector (see [docker/README.md](../docker/README.md)); more tables need `table.include.list` and `KAFKA_TOPICS` changes.
- MySQL events are replayed into **PostgreSQL** sandboxes, so MySQL-only syntax or types can fail there. Those failures show up as replay errors on the dashboard.
- Duplicate detection keeps `eventId`s **in memory**, so it resets when the replayer restarts.
- The backend is secured: the replayer signs its calls with `SHADOWBASE_SERVICE_KEY`. If the keys don't match, the backend answers 401. Sandbox discovery then falls back to `SHADOWBASE_DB_URL` and metrics are not recorded; the replay itself still runs.
