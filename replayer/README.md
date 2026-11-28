# ShadowBase – Stream Replayer

A small Java program that **replays database change events** from Kafka onto a **shadow database**, and reports every success or failure to the [backend](../backend/README.md) so the dashboard can show replayed queries, the error rate and live SQL errors.

```
Kafka topic "shadowbase-topic" → KafkaConsumerService → SqlReplayService → shadow PostgreSQL
                                                     └→ POST /api/metrics/record (backend :8080)
```

## How it works

1. **`KafkaConsumerService`** subscribes to the topic `shadowbase-topic` and polls it every second.
2. Each message is a JSON **`ShadowBaseMessage`**:

   ```json
   { "id": 101, "operation": "INSERT", "table": "student", "data": "101, 'Rohan', 20", "sandboxId": "073a3b7a" }
   ```

3. **`SqlReplayService`** turns it into SQL and runs it on the shadow database:

   | `operation` | SQL that is run |
   |---|---|
   | `INSERT` | `INSERT INTO <table> VALUES (<data>);` |
   | `UPDATE` | `UPDATE <table> SET <data> WHERE id = <id>;` |
   | `DELETE` | `DELETE FROM <table> WHERE id = <id>;` |

   Any other operation is reported as a failure ("Unsupported operation").

4. **`ReplayMetrics`** counts total, successful and failed replays and the error rate (printed to the console).
5. **`MessageProcessingService`** sends each result to the backend, `POST http://localhost:8080/api/metrics/record`, as `{ success, table, operation, sqlState, message }` (`sqlState` is `REPLAY_ERROR` for failures). If the backend can't be reached, it prints a warning and keeps going.

**`ProducerMain`** is a small demo that sends one sample `INSERT` message to the topic.

## Tech stack

| | |
|---|---|
| Language | Java **25** |
| Messaging | Apache Kafka client 4.3 |
| JSON | Jackson 2 |
| Database | PostgreSQL JDBC driver |
| Build / tests | Maven, JUnit 5 |

## Prerequisites

| Tool | Check with |
|---|---|
| Java JDK **25** | `java -version` |
| Maven 3.9+ | `mvn -version` |
| A Kafka broker reachable on **`localhost:9092`** | |
| A PostgreSQL database to replay into (default `localhost:5432/shadowbase`) | |
| *(optional)* the backend on `localhost:8080` for metrics | |

## Configuration

**Shadow database** – environment variables:

| Variable | Default |
|---|---|
| `SHADOWBASE_DB_URL` | `jdbc:postgresql://localhost:5432/shadowbase` |
| `SHADOWBASE_DB_USER` | `postgres` |
| `SHADOWBASE_DB_PASSWORD` | `postgres` |

**Kafka** – constants in `src/main/java/com/shadowbase/kafka/KafkaConfig.java`:

| Constant | Value |
|---|---|
| `BOOTSTRAP_SERVERS` | `localhost:9092` |
| `TOPIC` | `shadowbase-topic` |
| `GROUP_ID` | `shadowbase-consumer-group` |

The backend metrics URL (`http://localhost:8080/api/metrics/record`) is set in `MessageProcessingService.java`.

## Run it

**1. Start Kafka** (a single broker on port 9092 is enough):

```powershell
docker run -d --name kafka -p 9092:9092 apache/kafka:3.9.0
```

> The Kafka in [`docker/debezium`](../docker/README.md) listens for host programs on **`localhost:9094`**, not 9092. To use that one, change `BOOTSTRAP_SERVERS` in `KafkaConfig.java` to `localhost:9094`.

**2. Make sure the shadow database has the table** used by your messages. For the demo message:

```sql
CREATE TABLE student (id INT PRIMARY KEY, name VARCHAR(100), age INT);
```

**3. Start the consumer** (it keeps running and replays every message):

```powershell
cd replayer
$env:SHADOWBASE_DB_PASSWORD = "postgres"     # only if yours differs from the default
mvn compile exec:java "-Dexec.mainClass=com.shadowbase.main.ConsumerMain"
```

**4. In a second terminal, send the sample message:**

```powershell
cd replayer
mvn compile exec:java        # runs ProducerMain (the default main class)
```

The consumer prints the received message, the SQL it ran, and the result. The dashboard (live mode) shows the new replayed count.

## Tests

```powershell
cd replayer
mvn test
```

| Test | Needs |
|---|---|
| `ReplayerMetricsTest`, `ReplayerResultTest` | nothing (pure unit tests) |
| `SqlReplayerServiceTest` | PostgreSQL on `localhost:5432/shadowbase` with user `postgres` / `postgres` (it creates a `replayer_test_customers` table) |

## Folder structure

```
replayer/
├── pom.xml                                # Maven build (Java 25), exec + surefire plugins
└── src/
    ├── main/java/com/shadowbase/
    │   ├── kafka/
    │   │   ├── KafkaConfig.java           # Broker, topic, consumer group
    │   │   ├── KafkaConsumerService.java  # Polls the topic, hands messages on
    │   │   └── KafkaProducerService.java  # Sends ShadowBaseMessage as JSON
    │   ├── main/
    │   │   ├── ConsumerMain.java          # Start the replayer
    │   │   └── ProducerMain.java          # Send one sample message
    │   ├── model/ShadowBaseMessage.java   # The event format
    │   └── service/
    │       ├── MessageProcessingService.java  # Replay + report to the backend
    │       ├── SqlReplayService.java          # Build and run the SQL
    │       ├── ReplayMetrics.java             # Success / failure counters
    │       └── ReplayResult.java              # Result of one replay
    └── test/java/com/shadowbase/          # JUnit tests
```

## Known limitations

- **Not yet connected to Debezium.** The replayer reads `ShadowBaseMessage` JSON from `shadowbase-topic`. The Debezium pipeline in [`docker/debezium`](../docker/README.md) writes Debezium change events to `shadowbase_mysql.shadowbase_cdc.customers`, which the replayer does not read yet.
- The SQL is built by joining strings (`data` is inserted as it is), so only send trusted test data.
- `UPDATE` and `DELETE` assume the table's key column is called `id`.
- The Kafka settings and the backend URL are hard-coded (no environment variables yet).
- The backend has no security configuration yet, so `POST /api/metrics/record` may be rejected; the replay itself still works.
