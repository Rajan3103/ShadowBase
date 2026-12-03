# ShadowBase – Backend

The Spring Boot REST API behind **ShadowBase**, a zero-downtime schema migration sandbox.
It creates disposable **shadow databases** (PostgreSQL or MySQL containers started with Testcontainers), imports schemas, seeds data, runs SQL and migration scripts against them, checks migrations for breaking changes, and collects replay metrics for the dashboard.

The [frontend](../frontend/README.md) talks to this API on **http://localhost:8080**.

## Features

- **Sandboxes** – create, start, stop and delete sandboxes; each sandbox holds one or more database containers (`POSTGRESQL` or `MYSQL`) started with Testcontainers.
- **SQL execution** – run a query or a whole migration script on a sandbox's default container or on a specific container; returns columns, rows, row count, execution time and a message.
- **Schema import** – upload a `.sql` file (max 10 MB) and run it on a container, with status and import history.
- **Data seeding** – background jobs that copy data from a registered DataSource into a shadow container, with validation, per-table progress and cancellation (batches of 500 rows, max 5000, 1-hour timeout).
- **Data sources** – save connections to source databases, test them (latency, database type), and link them to a container. Passwords are never returned.
- **Migration risk analysis** – checks a script for risky operations (DROP TABLE / COLUMN, RENAME, type changes, NOT NULL without DEFAULT, …) using regex rules and an AST check with **JSqlParser**. Dropping a column that live traffic still uses a lot (at or above `heavilyQueriedThreshold` recent queries) is reported as `DROPPED_HEAVILY_QUERIED_COLUMN`.
- **Column usage tracking** – every query run through the SQL execution endpoints records which columns it used; the risk check and the dashboard read these counts.
- **Replay metrics** – counts replayed and failed queries and keeps the last 500 replay errors; the [replayer](../replayer/README.md) posts results to `POST /api/metrics/record`.
- **Users** – create and list users, plus a default demo user.
- **Heap dump analysis** – upload a `.hprof` file and get a summary, retained sizes, reference chains and the dominator tree.

> Metrics, replay errors and column usage are kept **in memory**: they reset when the backend restarts.

## Tech stack

| | |
|---|---|
| Language | Java **25** |
| Framework | Spring Boot **4.1** (Web MVC, Data JPA, Data JDBC, Validation, Actuator, Security) |
| Metadata database | MySQL 8 (`mysql-connector-j`) |
| Shadow databases | Testcontainers (PostgreSQL, MySQL) |
| SQL parsing | JSqlParser 4.9 |
| Build | Maven (wrapper included: `mvnw` / `mvnw.cmd`) |
| Other | Lombok |

## Prerequisites

| Tool | Version | Check with |
|---|---|---|
| Java JDK | **25** (older JDKs fail with *"release version 25 not supported"*) | `java -version` |
| Docker Desktop | latest, **running** | `docker --version` |
| MySQL | 8.x on port 3306 | `mysql --version` |

You don't need to install Maven: use the wrapper (`.\mvnw.cmd` on Windows, `./mvnw` on macOS/Linux).

If several JDKs are installed, point the wrapper at JDK 25 for the current terminal (PowerShell):

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-25.x.x-hotspot"   # your JDK 25 folder
```

## Run it

1. Start Docker Desktop.
2. Create the metadata database:

   ```powershell
   mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS shadowbase;"
   ```

3. Create the tables (see [Known limitations](#known-limitations)). For local development you can let Hibernate create them instead, by setting this before step 4 (it only affects that terminal):

   ```powershell
   $env:SPRING_JPA_HIBERNATE_DDL_AUTO = "update"
   ```

4. Start the backend:

   ```powershell
   cd backend
   .\mvnw.cmd spring-boot:run        # macOS / Linux: ./mvnw spring-boot:run
   ```

The API runs at **http://localhost:8080**.

**Troubleshooting**

| Problem | Fix |
|---|---|
| `release version 25 not supported` | Maven is using an older JDK. Install JDK 25 and point `JAVA_HOME` to it (see Prerequisites) |
| About 100 `cannot find symbol` errors for classes like `SchemaService` on **Windows** | Your folder is still called `Service` (capital S) from before it was renamed in git; Windows ignores the case, but the Java compiler doesn't. Fix it once: `cd src\main\java\com\shadowbase\backend; Rename-Item Service service_tmp; Rename-Item service_tmp service`. `git status` stays clean |
| `No default constructor found` when the app starts | A `@Service` / `@Component` has several constructors and none is marked `@Autowired`. Mark the one Spring should use |
| Every `/api` call returns **401** | Spring Security is active without a configuration (see Known limitations) |

**Without a local MySQL:** `.\mvnw.cmd spring-boot:test-run` starts the app with `TestBackendApplication`, which uses a throw-away MySQL 8.4 container from Testcontainers (Docker must be running). Its data is lost when you stop the app.

## Configuration

`src/main/resources/application.properties` – override with environment variables:

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/shadowbase` | Metadata database |
| `DB_USERNAME` | `root` | MySQL user |
| `DB_PASSWORD` | `root` | MySQL password |

Other settings in the same file:

| Property | Value | Meaning |
|---|---|---|
| `spring.jpa.hibernate.ddl-auto` | `none` | Tables are **not** created automatically |
| `spring.servlet.multipart.max-file-size` | `10MB` | Largest schema / heap dump upload |
| `shadowbase.seeding.batch-size` | `500` | Rows per seeding batch (max `5000`) |
| `shadowbase.seeding.timeout-seconds` | `3600` | Seeding job timeout |

Example (PowerShell, for the current terminal):

```powershell
$env:DB_PASSWORD = "my-password"
.\mvnw.cmd spring-boot:run
```

## API reference

Errors return `{ timestamp, status, error, message }`.

### Sandboxes and containers

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/sandboxes` | Create a sandbox (`{ name, userId, initialContainers }`) |
| `GET` | `/api/sandboxes/{id}` | Get a sandbox and its containers |
| `GET` | `/api/sandboxes/user/{userId}` | List a user's sandboxes |
| `POST` | `/api/sandboxes/{id}/start` | Start all containers |
| `POST` | `/api/sandboxes/{id}/stop` | Stop all containers |
| `DELETE` | `/api/sandboxes/{id}` | Delete (the record is kept with status `DESTROYED`) |
| `POST` | `/api/sandboxes/{id}/containers` | Add a container (`{ databaseType, databaseName, username, password }`) |
| `GET` | `/api/sandboxes/{id}/containers` | List containers |

### SQL execution

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/sandboxes/{sandboxId}/query` | Run SQL on the default container |
| `POST` | `/api/sandboxes/{sandboxId}/containers/{containerId}/query` | Run SQL on a specific container |

Body `{ sql, containerId?, maxRows? }` (`maxRows` defaults to 1000) → `{ columns, rows, rowCount, executionTimeMs, message, hasResultSet }`

### Schema import

Each endpoint also exists under `/api/sandboxes/{sandboxId}/containers/{containerId}/…` for a specific container.

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/sandboxes/{sandboxId}/schema/import` | Upload a `.sql` file (multipart field `file`) |
| `GET` | `/api/sandboxes/{sandboxId}/schema/status` | Current schema status |
| `GET` | `/api/sandboxes/{sandboxId}/schema/imports` | Import history |

### Data seeding

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/sandboxes/{sandboxId}/data-seeds` | Start a seeding job |
| `POST` | `/api/sandboxes/{sandboxId}/data-seeds/validate` | Validate a seeding request |
| `GET` | `/api/sandboxes/{sandboxId}/data-seeds` | List jobs |
| `GET` | `/api/sandboxes/{sandboxId}/data-seeds/{jobId}` | Job progress |
| `POST` | `/api/sandboxes/{sandboxId}/data-seeds/{jobId}/cancel` | Cancel a job |

### Data sources

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/datasources` | List data sources |
| `GET` | `/api/datasources/{id}` | Get one |
| `POST` | `/api/datasources` | Create (`{ connectionName, host, port, databaseName, databaseUsername, databasePassword }`) |
| `DELETE` | `/api/datasources/{id}` | Delete |
| `POST` | `/api/datasources/{id}/test` | Test a saved data source |
| `POST` | `/api/datasources/test` | Test a connection before saving (same body as create) |
| `POST` | `/api/sandboxes/{sandboxId}/containers/{containerId}/datasource/{dataSourceId}` | Link a data source to a container |
| `POST` | `/api/sandboxes/{sandboxId}/containers/{containerId}/datasource` | Create a data source and link it to the container in one call |

Test response: `{ success, message, databaseType, latencyMs, host, port, databaseName }`

### Migration analysis and column usage

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/analysis/migration-risk` (also `/api/analysis`) | Check a script: body `{ sql, heavilyQueriedThreshold? }` |
| `GET` | `/api/analysis/column-usage?table=customers` | `{ "email": 120, "phone": 45 }` for one table |
| `POST` | `/api/analysis/column-usage` | Record usage: `{ table, column, count }` |
| `POST` | `/api/analysis/column-usage/reset` | Clear all usage |

Risk response: `{ totalRisks, highRisks, mediumRisks, lowRisks, hasBreakingRisks, findings: [{ level, rule, message, line, statement, table }] }`

### Metrics

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/metrics` | `{ replayed, failed, errorRate, lastUpdatedTs }` (`errorRate` is a percentage) |
| `GET` | `/api/metrics/errors?limit=50` | Recent replay errors: `[{ id, ts, table, operation, sqlState, message }]` |
| `POST` | `/api/metrics/record` | Record one replay result: `{ success, table, operation, sqlState, message }` |
| `POST` | `/api/metrics/reset` | Set the counters to 0 and clear the errors |

### Users

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/users` | List users |
| `GET` | `/api/users/{id}` | Get one |
| `POST` | `/api/users` | Create (`{ emailId, password }`) |
| `GET` | `/api/users/demo` | Get or create the demo user (the frontend also uses it as a health check) |

### Heap dumps

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/heap-dumps/analyze` | Upload a `.hprof` file (multipart) |
| `GET` | `/api/heap-dumps/{snapshotId}/summary` | Summary |
| `GET` | `/api/heap-dumps/{snapshotId}/objects/{objectId}/retained-size` | Retained size of an object |
| `GET` | `/api/heap-dumps/{snapshotId}/objects/{objectId}/reference-chain` | Path from a GC root |
| `GET` | `/api/heap-dumps/{snapshotId}/dominators` | Dominator tree |

## Tests

```powershell
cd backend
.\mvnw.cmd test
```

**157 tests.** They cover the controllers, the services (sandboxes, SQL execution, schema import, data sources, seeding, metrics, risk analysis, column usage) and the heap dump parser and algorithms.

**5 of them need Docker** and are **skipped** when Docker isn't running (`Skipped: 5`). These start the real Spring application against a MySQL container (Testcontainers):

| Test | Checks |
|---|---|
| `BackendApplicationTests` (2) | The whole application starts, and it can query MySQL |
| `SchemaImportIntegrationTest` (1) | A `.sql` file is imported into a real PostgreSQL container |
| `MigrationAnalysisWiringTest` (2) | Spring injects the usage tracker and the JSqlParser analysis, and dropping a heavily queried column gives `DROPPED_HEAVILY_QUERIED_COLUMN` |

With Docker Desktop running, success looks like `Tests run: 157, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`.

These are the only tests that catch **wiring** mistakes. For example, a `@Service` with two constructors and no `@Autowired` makes Spring fail with "No default constructor found". Unit tests create classes with `new`, so they never notice that.

**CI:** GitHub Actions runs `mvn -B test` on every push and pull request (the **backend** job in [`.github/workflows/ci.yml`](../.github/workflows/ci.yml)), with Docker, so all 157 run. If it fails, the run's **Summary** page lists each failing test class with its error, and the full reports can be downloaded as the **backend-test-reports** artifact.

## Folder structure

```
backend/
├── pom.xml                         # Maven build (Java 25, Spring Boot 4.1)
├── mvnw, mvnw.cmd                  # Maven wrapper
└── src/
    ├── main/
    │   ├── java/com/shadowbase/backend/
    │   │   ├── BackendApplication.java   # Entry point
    │   │   ├── controller/               # REST controllers (one per area above)
    │   │   ├── Service/                  # Business logic
    │   │   │   ├── adapter/              # PostgreSQL / MySQL dialect differences
    │   │   │   └── seeding/              # Data seeding engine and job worker
    │   │   ├── Entity/                   # JPA entities (sandbox, containers, users, …)
    │   │   ├── Repository/               # Spring Data repositories
    │   │   ├── dto/                      # Request / response objects
    │   │   ├── Exception/                # Custom exceptions + GlobalExceptionHandler
    │   │   └── heap/                     # Heap dump parser, algorithms, API
    │   └── resources/application.properties
    └── test/                             # JUnit + Testcontainers tests
```

## Known limitations

- **Security is not configured.** Spring Security is on the classpath without a configuration, so Spring Boot protects every endpoint with its default login (user `user`, password printed in the log at startup). The frontend sends no credentials, so its requests are rejected (the sidebar shows *Offline*) until a security configuration allows `/api/**`.
- **Tables are not created automatically.** `ddl-auto=none` and there is no schema script, so the metadata tables must exist before the backend can store data. The entities map to: `users`, `sandbox`, `containers`, `data_source`, `schema_imports`, `seed_jobs`, `seed_table_progress`.
- **Multi-statement scripts** run with one JDBC `execute()` call and are not wrapped in a transaction. MySQL needs `allowMultiQueries=true` for several statements.
- Metrics, replay errors and column usage are **in memory** only.
