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
- **Login and roles** – `POST /api/auth/login` checks an email and password (stored as BCrypt hashes) and returns a **JWT login token**. Every `/api` call needs a token; the user's role (**ADMIN** or **CLIENT**) decides what they may call. The replayer signs its calls with a **service key**. See [Security](#security).
- **Users** – create (admins) and list users with their role; demo accounts are created at startup.
- **Live metrics WebSocket** – `/ws/metrics` pushes metric changes and new replay errors to the dashboard as they happen (no polling needed).
- **Tables created automatically** – `schema.sql` creates the metadata tables at startup (only what's missing), and adds the `role` column to older databases.
- **Heap dump analysis** – upload a `.hprof` file and get a summary, retained sizes, reference chains and the dominator tree.

> Metrics, replay errors and column usage are kept **in memory**: they reset when the backend restarts.

## Tech stack

| | |
|---|---|
| Language | Java **25** |
| Framework | Spring Boot **4.1** (Web MVC, Data JPA, Data JDBC, Validation, Actuator, Security, OAuth2 Resource Server for JWT, WebSocket) |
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

3. *(Nothing to do for the tables:* `src/main/resources/schema.sql` *creates them when the backend starts.)*
4. Start the backend:

   ```powershell
   cd backend
   .\mvnw.cmd spring-boot:run        # macOS / Linux: ./mvnw spring-boot:run
   ```

The API runs at **http://localhost:8080**. On the first start it creates the tables and the demo accounts **admin@shadowbase.dev / admin123** and **client@shadowbase.dev / client123** (see the log).

Swagger UI (API documentation you can try out in the browser): **http://localhost:8080/swagger-ui.html**. Click **Authorize** and paste a login token to call protected endpoints.

Quick check (PowerShell):

```powershell
Invoke-RestMethod http://localhost:8080/api/auth/ping                       # { status: ok } — no login needed
$login = Invoke-RestMethod -Method Post http://localhost:8080/api/auth/login -ContentType 'application/json' -Body '{"email":"admin@shadowbase.dev","password":"admin123"}'
Invoke-RestMethod http://localhost:8080/api/metrics -Headers @{ Authorization = "Bearer $($login.token)" }
```

**Troubleshooting**

| Problem | Fix |
|---|---|
| `release version 25 not supported` | Maven is using an older JDK. Install JDK 25 and point `JAVA_HOME` to it (see Prerequisites) |
| About 100 `cannot find symbol` errors for classes like `SchemaService` on **Windows** | Your folder is still called `Service` (capital S) from before it was renamed in git; Windows ignores the case, but the Java compiler doesn't. Fix it once: `cd src\main\java\com\shadowbase\backend; Rename-Item Service service_tmp; Rename-Item service_tmp service`. `git status` stays clean |
| `No default constructor found` when the app starts | A `@Service` / `@Component` has several constructors and none is marked `@Autowired`. Mark the one Spring should use |
| Every `/api` call returns **401** | Sign in first (`POST /api/auth/login`) and send `Authorization: Bearer <token>`. Tokens expire after 8 hours, and stop working if `JWT_SECRET` changes |
| **403** | Signed in, but your role may not do this (e.g. a client calling `/api/datasources`). See [Security](#security) |
| The replayer's metrics don't arrive (401 in its log) | Its `SHADOWBASE_SERVICE_KEY` must equal the backend's |
| `Table '...' doesn't exist` / `Unknown column 'role'` | `schema.sql` didn't run: check `SQL_INIT_MODE` isn't `never`, and that the DB user may create tables |

**With Docker (no Java or MySQL needed on your computer):** the `Dockerfile` builds the backend (Java 25) into a small image. The easiest way is the full stack from the repository root: `docker compose up -d --build` (see the [root README](../README.md)). It starts the backend with its own MySQL, and gives it the Docker socket so it can still create sandbox containers.

**Without a local MySQL:** `.\mvnw.cmd spring-boot:test-run` starts the app with `TestBackendApplication`, which uses a throw-away MySQL 8.4 container from Testcontainers (Docker must be running). Its data is lost when you stop the app.

## Configuration

`src/main/resources/application.properties` – override with environment variables:

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/shadowbase` | Metadata database |
| `DB_USERNAME` | `root` | MySQL user |
| `DB_PASSWORD` | `root` | MySQL password |
| `JWT_SECRET` | built-in dev value (a warning is logged) | Signs the login tokens. **Set your own (32+ characters)** anywhere shared. Changing it signs everyone out |
| `JWT_TOKEN_HOURS` | `8` | How long a login lasts |
| `SHADOWBASE_SERVICE_KEY` | `shadowbase-local-dev-service-key` | Shared secret the replayer sends; must match the replayer's setting. Change it anywhere shared |
| `SHADOWBASE_DEMO_ACCOUNTS` | `true` | Create the two demo accounts at startup; set `false` outside demos |
| `SQL_INIT_MODE` | `always` | Run `schema.sql` at startup; `never` if you manage the tables yourself |
| `WEBSOCKET_ALLOWED_ORIGINS` | `http://localhost:*,http://127.0.0.1:*` | Pages allowed to open `/ws/metrics` |

Other settings in the same file:

| Property | Value | Meaning |
|---|---|---|
| `spring.jpa.hibernate.ddl-auto` | `none` | Hibernate doesn't change tables; `schema.sql` creates them |
| `spring.servlet.multipart.max-file-size` | `10MB` | Largest schema / heap dump upload |
| `shadowbase.seeding.batch-size` | `500` | Rows per seeding batch (max `5000`) |
| `shadowbase.seeding.timeout-seconds` | `3600` | Seeding job timeout |

Example (PowerShell, for the current terminal):

```powershell
$env:DB_PASSWORD = "my-password"
.\mvnw.cmd spring-boot:run
```

## Security

Every request is checked by `security/SecurityConfig.java`:

1. **People** sign in with `POST /api/auth/login` `{ "email", "password" }` and get `{ token, tokenType: "Bearer", expiresAt, user: { id, emailId, role } }`. They send the token on every call: `Authorization: Bearer <token>`. The token is a JWT signed with `JWT_SECRET`, holding the email, user ID and role, and it lasts 8 hours.
2. **The replayer** sends the header `X-ShadowBase-Service-Key: <SHADOWBASE_SERVICE_KEY>` and gets the role **SERVICE**.
3. No / bad / expired credentials → **401**. Signed in but the wrong role → **403**. Both answer `{ status, error, message }`.

| Who | May call |
|---|---|
| Everyone (no login) | `POST /api/auth/login`, `GET /api/auth/ping`, `GET /api/health`, `/actuator/health`, Swagger UI (`/swagger-ui.html`, `/v3/api-docs`) |
| **CLIENT** | All other `/api/**` endpoints: **their own** sandboxes (and everything inside them: containers, SQL, schema import, seeding), risk analysis, column usage, metrics (incl. reset), `GET /api/users`, changing their own password |
| **ADMIN** | Everything a client may, on **every** sandbox, plus `/api/datasources/**`, linking data sources to containers, creating / deleting users and resetting passwords, `/api/heap-dumps/**`, `POST /api/metrics/record` |
| **SERVICE** (replayer) | `POST /api/metrics/record`, `POST /api/analysis/column-usage` (+ `/batch`), **reading** any sandbox (`GET /api/sandboxes/**`), `GET /api/users/**` |

**Sandbox ownership** (`security/SandboxAccessRules.java`): every address under `/api/sandboxes/{id}/...` checks that a client owns that sandbox (the sandbox's user = the user in the token), otherwise **403**. `GET /api/sandboxes/user/{userId}` only works for your own `userId`. A client who creates a sandbox always becomes its owner, whatever `userId` the request names. A sandbox ID that doesn't exist still gets the normal 404.

- Passwords are stored as **BCrypt** hashes. Accounts created before this (plain-text passwords) still work: the password is hashed the first time that user logs in.
- No cookies or server sessions are used (each request carries its token), so CSRF protection is off.
- The WebSocket `/ws/metrics` takes the token in the address (`?token=...`), because browsers can't send headers there. It is checked before the socket opens.

## API reference

Errors return `{ timestamp, status, error, message }`.

### Health check

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/health` | Returns `{ status: "UP" }` (used by frontend status indicator and liveness checks) |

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
| `GET` | `/api/analysis/column-usage?table=customers` | `{ "email": 120, "phone": 45 }` for one table; without `table`: every table |
| `GET` | `/api/analysis/column-usage/tables` | Tables that have usage data, e.g. `["customers"]` (the Dashboard's table picker) |
| `POST` | `/api/analysis/column-usage` | Record usage: `{ table, column, count }` |
| `POST` | `/api/analysis/column-usage/batch` | Record many at once: `{ "customers": { "email": 3, "name": 1 } }` |
| `POST` | `/api/analysis/column-usage/reset` | Clear all usage |

Risk response: `{ totalRisks, highRisks, mediumRisks, lowRisks, hasBreakingRisks, findings: [{ level, rule, message, line, statement, table }] }`

### Metrics

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/metrics` | `{ replayed, failed, errorRate, lastUpdatedTs }` (`errorRate` is a percentage) |
| `GET` | `/api/metrics/errors?limit=50` | Recent replay errors: `[{ id, ts, table, operation, sqlState, message }]` |
| `POST` | `/api/metrics/record` | Record one replay result: `{ success, table, operation, sqlState, message }` |
| `POST` | `/api/metrics/reset` | Set the counters to 0 and clear the errors |

### Login

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/auth/login` | `{ email, password }` → `{ token, tokenType, expiresAt, user }`; wrong login → 401 `"Wrong email or password."` |
| `GET` | `/api/auth/me` | The user behind the token |
| `GET` | `/api/auth/ping` | `{ status: "ok" }` without logging in (the frontend's backend-status check) |
| `POST` | `/api/auth/password` | Change your own password: `{ currentPassword, newPassword }` (6+ characters) → 204; wrong current password → 400 |
| `GET` | `/api/health` | `{ status: "UP" }` without logging in |

### Users

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/users` | List users (`{ id, emailId, role, createdAt, updatedAt }`) |
| `GET` | `/api/users/{id}` | Get one |
| `POST` | `/api/users` | Create, **admins only** (`{ emailId, password, role? }`, role `ADMIN` / `CLIENT`, default `CLIENT`) |
| `GET` | `/api/users/demo` | Get or create the demo user |
| `DELETE` | `/api/users/{id}` | Delete a user, **admins only** → 204. Refused with **409** for yourself, the last admin, or a user who still owns sandboxes |
| `PUT` | `/api/users/{id}/password` | Set a new password, **admins only**: `{ newPassword }` → 204 |

### Live metrics (WebSocket)

`ws://localhost:8080/ws/metrics?token=<login token>`. Once connected you receive the current metrics and recent errors, then every change about a second after it happens:

```json
{ "type": "metrics", "data": { "replayed": 120, "failed": 3, "errorRate": 2.5, "lastUpdatedTs": 1764590400000 } }
{ "type": "error",   "data": { "id": "...", "ts": 1764590400000, "table": "customers", "operation": "INSERT", "sqlState": "42703", "message": "..." } }
```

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

**203 tests.** They cover the controllers, the services (sandboxes, SQL execution, schema import, data sources, seeding, metrics, risk analysis, column usage), the heap dump parser and algorithms, and the security and WebSocket code:

- `SecurityRulesTest` sends real HTTP requests through the real security rules (no database needed): no token → 401, client on an admin endpoint → 403, the replayer's service key, and so on.
- `SandboxOwnershipTest`: a client's own sandbox → 200, someone else's → 403, admins see all, the replayer may only read, and a client always owns what they create.
- `UserAccountManagementTest`: deleting users (not yourself / the last admin / an owner of sandboxes) and changing / resetting passwords.
- `AuthServiceTest` and `JwtServiceTest` cover passwords and tokens, including the plain-text upgrade.
- `MetricsWebSocketHandlerTest` covers what the socket sends, and that it refuses connections without a valid token.

**5 of them need Docker** and are **skipped** when Docker isn't running (`Skipped: 5`). These start the real Spring application against a MySQL container (Testcontainers):

| Test | Checks |
|---|---|
| `BackendApplicationTests` (2) | The whole application starts, and it can query MySQL |
| `SchemaImportIntegrationTest` (1) | A `.sql` file is imported into a real PostgreSQL container |
| `MigrationAnalysisWiringTest` (2) | Spring injects the usage tracker and the JSqlParser analysis, and dropping a heavily queried column gives `DROPPED_HEAVILY_QUERIED_COLUMN` |

With Docker Desktop running, success looks like `Tests run: 203, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`. The Docker tests also run `schema.sql` on a real MySQL.

These are the only tests that catch **wiring** mistakes. For example, a `@Service` with two constructors and no `@Autowired` makes Spring fail with "No default constructor found". Unit tests create classes with `new`, so they never notice that.

**CI:** GitHub Actions runs `mvn -B test` on every push and pull request (the **backend** job in [`.github/workflows/ci.yml`](../.github/workflows/ci.yml)), with Docker, so all 203 run. If it fails, the run's **Summary** page lists each failing test class with its error, and the full reports can be downloaded as the **backend-test-reports** artifact.

## Folder structure

```
backend/
├── pom.xml                         # Maven build (Java 25, Spring Boot 4.1)
├── mvnw, mvnw.cmd                  # Maven wrapper
├── Dockerfile                      # Build + run image (Java 25); used by the root docker-compose.yml
└── src/
    ├── main/
    │   ├── java/com/shadowbase/backend/
    │   │   ├── BackendApplication.java   # Entry point
    │   │   ├── controller/               # REST controllers (one per area above, incl. AuthController)
    │   │   ├── security/                 # SecurityConfig (rules), sandbox ownership, JWT login tokens, replayer service key, demo accounts
    │   │   ├── config/                   # OpenApiConfig (Swagger UI)
    │   │   ├── websocket/                # /ws/metrics live push + token check
    │   │   ├── service/                  # Business logic
    │   │   │   ├── adapter/              # PostgreSQL / MySQL dialect differences
    │   │   │   └── seeding/              # Data seeding engine and job worker
    │   │   ├── Entity/                   # JPA entities (sandbox, containers, users, …)
    │   │   ├── Repository/               # Spring Data repositories
    │   │   ├── dto/                      # Request / response objects
    │   │   ├── Exception/                # Custom exceptions + GlobalExceptionHandler
    │   │   └── heap/                     # Heap dump parser, algorithms, API
    │   └── resources/
    │       ├── application.properties
    │       └── schema.sql                # Creates the metadata tables at startup
    └── test/                             # JUnit + Testcontainers tests
```

## Known limitations

- **Development defaults for secrets.** `JWT_SECRET` and `SHADOWBASE_SERVICE_KEY` have built-in values so everything works on one computer. Anywhere shared, set your own, and set `SHADOWBASE_DEMO_ACCOUNTS=false`.
- **No token revoking.** A token stays valid until it expires (8 h) or `JWT_SECRET` changes, even after a password change or a deleted user.
- **Sandboxes from before ownership** that have no owner can only be opened by admins.
- **`schema.sql` must follow the entities.** If you change an entity, update `schema.sql` too, or the backend fails on the missing / wrong column. It only adds missing tables and the `role` column; it doesn't change existing columns.
- **Multi-statement scripts** run with one JDBC `execute()` call and are not wrapped in a transaction. MySQL needs `allowMultiQueries=true` for several statements.
- Metrics, replay errors and column usage are **in memory** only.
