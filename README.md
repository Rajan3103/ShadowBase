[![CI](https://github.com/Rajan3103/ShadowBase/actions/workflows/ci.yml/badge.svg)](https://github.com/Rajan3103/ShadowBase/actions/workflows/ci.yml)

# ShadowBase 🛡️
### Zero-Downtime Schema Migration Sandbox

> Test risky database schema changes against **real, live production traffic** in a safe, temporary clone — before they ever touch production.

![Status](https://img.shields.io/badge/status-in%20development-yellow)
![Java](https://img.shields.io/badge/Java-25-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1-green)
![React](https://img.shields.io/badge/React-19-blue)
![Kafka](https://img.shields.io/badge/Apache-Kafka-black)
![Testcontainers](https://img.shields.io/badge/Testcontainers-PostgreSQL%20%7C%20MySQL-2496ED)

---

## 📌 Table of Contents
- [The Problem](#-the-problem)
- [The Solution](#-the-solution)
- [Example Use Case](#-example-use-case)
- [How It Works](#️-how-it-works)
- [Features](#-features)
- [Tech Stack](#️-tech-stack)
- [Project Structure](#-project-structure)
- [Getting Started](#-getting-started)
- [Configuration](#️-configuration)
- [API Reference](#-api-reference)
- [Running Tests](#-running-tests)
- [Known Limitations](#️-known-limitations)
- [Development Roadmap](#️-development-roadmap)
- [Team](#-team)
- [Contribution Rules](#-contribution-rules)

---

## ❗ The Problem

Changing a database schema in a large production system is risky.
"Breaking changes" — such as **dropping a column**, **renaming a table**, **changing a constraint** or **merging two tables** — can cause cascading failures in live applications.

Testing these changes locally does not help much, because a local database **never sees real production traffic**. A migration can pass every local test and still break the live app.

## ✅ The Solution

**ShadowBase** creates a temporary **"shadow" copy** of the database, streams the **real changes happening in production** into it, and lets you apply your migration script to the shadow first.

If the new schema breaks anything, you see the **SQL errors live on a dashboard** — and fix your script **before** it reaches production.
Production is never modified.

## 💡 Example Use Case

A database admin wants to **merge two tables** (`customers` and `customer_profiles`).

1. Instead of running the change on production, they open **ShadowBase** and create a **sandbox**.
2. The backend spins up a **temporary PostgreSQL (or MySQL) clone** using **Testcontainers**, imports the schema and seeds it with data.
3. Change events from production are sent through **Kafka**.
4. The **Stream Replayer** replays that traffic against the shadow clone.
5. The admin writes the merge script in the browser's **Monaco SQL editor** and applies it to the shadow.
6. The **React dashboard** shows whether the shadowed traffic starts producing **SQL exceptions** on the new schema.
7. The admin fixes the script, re-tests, and only runs it on production once the error rate is **zero**.

## ⚙️ How It Works

```
 ┌────────────────────┐   change events   ┌──────────────┐   ┌──────────────────────────────┐
 │ Production DB      │ ────────────────► │  Debezium    │──►│ Kafka topic                  │
 │ (MySQL 8.4, Docker)│   (binlog / CDC)  │  (Docker)    │   │ shadowbase_mysql.            │
 └────────────────────┘                   └──────────────┘   │   shadowbase_cdc.customers   │
                                                             └──────────────┬───────────────┘
   (for testing: replayer/ProducerMain also publishes sample events) ───────┤
                                                                            ▼
                                                             ┌──────────────────────────────┐
                                                             │ Stream Replayer (replayer/)  │
                                                             │ finds the active sandbox via │
                                                             │ the backend, replays the SQL │
                                                             └───────┬──────────────┬───────┘
                                                 replays SQL on      │              │ metrics, errors,
                                                 the sandbox's DB    ▼              ▼ column usage
 ┌────────────────────┐ REST + login token  ┌──────────────────────────────────────────────┐
 │ React Developer UI │ ◄─────────────────► │ Spring Boot Backend (backend/)               │
 │ • Login (admin /   │ ◄── WebSocket push  │ • Login (JWT) + roles, Sandboxes + DBs       │
 │   client)          │                     │ • Schema import + data seeding               │
 │ • Monaco SQL editor│                     │ • Runs queries / migrations on the shadow DB │
 │ • Risk check       │                     │ • Migration risk analysis (JSqlParser)       │
 │ • Live dashboard   │                     │ • Metrics, replay errors, column usage       │
 └────────────────────┘                     └──────────────────────────────────────────────┘
```

**Flow in short:**
`Production changes (or the traffic generator) → Debezium → Kafka → Stream Replayer → Shadow DB (new schema) → errors & metrics → pushed to the React dashboard`

> **Note:** Debezium captures **row-level changes** (INSERT / UPDATE / DELETE), not the original SQL text. The Stream Replayer rebuilds equivalent SQL statements from these change events and executes them on the shadow database.

## ✨ Features

### Backend (`backend/`)
- **Login and roles** — `POST /api/auth/login` returns a JWT token; every endpoint checks the role (**ADMIN** / **CLIENT**), and clients only reach **their own sandboxes**. Passwords are BCrypt-hashed (change / reset / delete-user endpoints); the replayer uses a service key. API docs in **Swagger UI**.
- **Sandboxes** — create, start, stop and delete isolated environments, each owned by a user.
- **Shadow database containers** — PostgreSQL (`postgres:16-alpine`) and MySQL (`mysql:8.4`) containers started on demand with **Testcontainers**.
- **Schema import** — upload a `.sql` file and run it against a sandbox container, with import status and history.
- **Data seeding** — background jobs that copy data from a registered DataSource into a shadow container, with validation, progress per table and cancellation.
- **SQL execution** — run queries or migration scripts on a chosen container; returns columns, rows, row count, execution time and a message.
- **Users and DataSources** — manage user accounts and external source databases, test connections, and bind a DataSource to a container.
- **Migration risk analysis** — finds breaking operations in a script (DROP, RENAME, type changes, UPDATE/DELETE without WHERE, …). With **JSqlParser** and live column usage, dropping a **heavily queried column** is flagged as CRITICAL, with a suggested fix.
- **Metrics and column usage** — the replayer reports every replay result and the columns it touched; the API serves the counters, recent SQL errors and per-column usage to the dashboard (in memory), and **pushes** changes over a WebSocket (`/ws/metrics`).
- **Tables created automatically** — `schema.sql` runs at startup and creates whatever is missing.

### Stream Replayer (`replayer/`)
- Reads **Debezium CDC events** from the MySQL pipeline (and ShadowBase's own JSON events) from Kafka.
- Finds the **active sandbox** through the backend and replays each change as `INSERT` / `UPDATE` / `DELETE` SQL on its PostgreSQL container.
- Reports every result (metrics, SQL errors) and the columns used to the backend; skips duplicate events.
- Configured with environment variables; runs as a jar or a Docker image.

### Frontend (`frontend/`)
- **Login with two roles** — **Admin** (every page, plus a **Users** page to manage accounts) and **Client** (SQL Editor, Sandboxes, Dashboard). Checked by the backend (mock data off) or in the browser (mock data on). Demo accounts are shown on the login page.
- **Sandboxes page** — create sandboxes, start / stop / delete them, add PostgreSQL containers, import a schema, seed data, and pick the active sandbox.
- **SQL editor** — Monaco editor, container picker, **Ctrl+Enter** to run, **Apply Migration** with a safety confirmation, **Check Risk** (risky lines underlined, CRITICAL heavy-column warnings with suggested fixes), saved scripts, `.sql` import / export, layouts and focus mode.
- **Dashboard** — CDC pipeline status, live replay metrics and error-rate chart, column-usage chart, and a terminal-style **SQL error console** — from the backend (live) or mock data.
- **Data Sources** and **Settings** (admin) — test and link source databases; mock mode, dashboard data source and the heavy-column threshold.
- **Users** (admin) and **My account** (everyone) — add, delete and reset accounts; change your own password.
- **Mock mode (on by default)** — the whole UI works without a backend, using realistic fake data. Midnight Indigo dark theme.

## 🛠️ Tech Stack

| Layer | Technology |
|---|---|
| Backend language | Java 25 |
| Backend framework | Spring Boot 4.1 (Web MVC, Data JPA, Validation, Actuator) |
| Build tool | Maven (wrapper included in `backend/`) |
| Metadata database | MySQL (sandboxes, containers, users, jobs) |
| Shadow databases | PostgreSQL 16 and MySQL 8.4 via Testcontainers |
| Message streaming | Apache Kafka (`kafka-clients` 4.3) |
| Change Data Capture | Debezium MySQL Connector (Docker-based CDC setup) |
| SQL analysis | JSqlParser (migration risk, heavily queried columns) |
| Testing | JUnit 5 + Mockito + Testcontainers (backend, replayer); Vitest + Testing Library (frontend) |
| Frontend | React 19 + Vite 8 + React Router 7 |
| Code editor | Monaco Editor (`@monaco-editor/react`) |
| Charts | Recharts 3 |
| HTTP client | Axios |
| Containers | Docker |
| Version control / CI | Git + GitHub, GitHub Actions |

## 📁 Project Structure

```
ShadowBase/
├── backend/                          # Spring Boot application (Java 25, Maven)
│   ├── src/main/java/com/shadowbase/backend/
│   │   ├── controller/               # REST controllers (sandboxes, query, schema, seeding, users, datasources)
│   │   ├── service/                  # Business logic, Testcontainers services, seeding engine
│   │   ├── Entity/                   # JPA entities (Sandbox, Container, User, DataSource, SeedJob, ...)
│   │   ├── Repository/               # Spring Data repositories
│   │   ├── dto/                      # Request / response objects
│   │   ├── Exception/                # Custom exceptions + GlobalExceptionHandler
│   │   └── heap/                     # Heap-dump (HPROF) analysis APIs (experimental)
│   ├── src/main/resources/application.properties
│   └── pom.xml
├── replayer/                         # Kafka consumer + SQL replay (Java 21+, Maven)
│   ├── src/main/java/com/shadowbase/
│   │   ├── kafka/                    # KafkaConfig (env vars), producer and consumer services
│   │   ├── main/                     # ConsumerMain (the replayer), ProducerMain (test events)
│   │   ├── model/                    # ShadowBaseMessage (change event)
│   │   └── service/                  # CdcEventParser, SqlReplayService, sandbox lookup, metrics + column-usage reporting
│   ├── Dockerfile
│   └── pom.xml
├── frontend/                         # React + Vite application
│   ├── src/
│   │   ├── components/               # Sidebar, SqlEditor, ErrorConsole, PipelineStatus, ColumnUsagePanel, AuthProvider, ...
│   │   ├── pages/                    # Login, Editor, Sandboxes, DataSources, Dashboard, Users, Settings, NotFound
│   │   ├── services/                 # api.js (REST + mock), metrics.js, migrationRisk.js, auth.js, scripts.js
│   │   ├── test/                     # Test setup (Vitest); tests live in __tests__/ folders
│   │   ├── App.jsx                   # Login gate, layout and routes
│   │   └── index.css                 # All styles (Midnight Indigo theme)
│   ├── vite.config.js                # Dev server (proxies /api → :8080, /connect → :8083) + test config
│   └── package.json
├── docker/
│   └── debezium/                     # MySQL + Debezium + Kafka CDC stack (docker-compose, connector, checks)
├── docker-compose.yml                # The whole system in Docker (includes docker/debezium)
├── scripts/e2e-smoke.sh              # End-to-end check of the running stack
├── .github/workflows/                # CI: ci.yml (frontend, backend, replayer, docker) and e2e.yml (manual full-stack run)
└── README.md
```

Each folder has its own README with setup, configuration and testing details:

| Folder | README |
|---|---|
| `backend/` | [backend/README.md](backend/README.md) – Spring Boot API, configuration, full endpoint list, tests |
| `frontend/` | [frontend/README.md](frontend/README.md) – React UI, mock vs live mode, pages, browser storage |
| `replayer/` | [replayer/README.md](replayer/README.md) – Debezium / Kafka replayer, configuration, run (jar or Docker) and test |
| `docker/` | [docker/README.md](docker/README.md) – CDC pipeline: start, prepare MySQL, register the connector |

## 🚀 Getting Started

### Prerequisites

| Tool | Version | Check with |
|---|---|---|
| Java JDK | 25 (backend; the replayer needs 21+) | `java -version` |
| Maven | 3.9+ (only for `replayer/`) | `mvn -version` |
| Node.js | 20.19+ or 22.12+ | `node -v` |
| Docker Desktop | latest | `docker --version` |
| MySQL | 8.x | `mysql --version` |
| Git | latest | `git --version` |

> Docker Desktop must be **running** — every shadow database is a Docker container started by Testcontainers.
> The backend includes a Maven wrapper (`./mvnw`, or `mvnw.cmd` on Windows), so Maven itself is only needed for the replayer.

### 1. Clone the repository

```bash
git clone https://github.com/Rajan3103/ShadowBase.git
cd ShadowBase
```

### The quickest full demo: everything in Docker (one command)

Needs only **Docker Desktop** (running). From the repository root:

```powershell
Copy-Item .env.example .env              # first time: then edit the passwords in .env
docker compose up -d --build             # builds and starts all 9 services (first time: ~5–10 min)
docker compose --profile traffic up -d   # optional: fake production traffic every 2 s
```

| Open | What |
|---|---|
| **http://localhost:3000** | The app; sign in with `admin@shadowbase.dev` / `admin123` and click **Use the real backend** on the login page |
| http://localhost:8080/swagger-ui.html | API documentation (click **Authorize** and paste a login token) |
| http://localhost:8083/connectors | Kafka Connect (Debezium) |

- **Set up automatically:** the database tables, the demo accounts, the Debezium MySQL user, the `customers` table, and the connector registration.
- **Check that everything works:** run `bash scripts/e2e-smoke.sh` (Git Bash). It creates a sandbox, inserts rows into the production MySQL, and checks they arrive in the sandbox and in the metrics.
- **Stop:** `docker compose down` (add `-v` to delete the data).

The steps below run each part **without** Docker for the app itself, which is handier while developing.

### 2. Frontend only (quickest — no backend needed)

```bash
cd frontend
npm install
npm run dev
```

Open **http://localhost:5173** and sign in. The login page shows the demo accounts:

| Role | Email | Password | Sees |
|---|---|---|---|
| Admin | `admin@shadowbase.dev` | `admin123` | Every page, plus Users, Data Sources and Settings |
| Client | `client@shadowbase.dev` | `client123` | SQL Editor, Sandboxes and Dashboard |

**Mock mode** is on by default, so every page works with fake data.

### 3. Run the backend

1. Create an empty MySQL database called `shadowbase` (default login `root` / `root`, or set the variables in [Configuration](#️-configuration)). The tables are created automatically when the backend starts.
2. Make sure Docker Desktop is running.
3. Start the backend:

```bash
cd backend
./mvnw spring-boot:run
```

Backend runs at **http://localhost:8080**. On the first start it creates the tables and the demo accounts (`admin@shadowbase.dev` / `admin123`, `client@shadowbase.dev` / `client123`).

### 4. Connect the frontend to the backend

1. Start the frontend (`npm run dev`). The Vite dev server forwards every `/api` request to `http://localhost:8080`, so there are no CORS issues.
2. On the login page click **Use the real backend** (this turns mock data off), then sign in, e.g. as **admin**. The backend now checks your password and every request.
3. For a live dashboard, open **Settings → Dashboard data source → Live from backend** (as admin). The dashboard then gets pushed updates over the WebSocket.
4. Open **Sandboxes**, create a sandbox, add a container, and click **Use in editor**.

### 5. Run the Stream Replayer (optional)

For live shadow traffic, start the CDC pipeline ([docker/README.md](docker/README.md)), the backend, and a sandbox with a PostgreSQL container. Then start the replayer:

```powershell
cd replayer
$env:KAFKA_BOOTSTRAP_SERVERS = "localhost:9094"   # the Docker Kafka's port for programs on your computer
mvn -B package -DskipTests
java -jar target/replayer-1.0-SNAPSHOT.jar       # reads the Debezium topic and replays onto the active sandbox
```

Insert a row into the CDC MySQL database, or start the **traffic generator** for a steady stream of changes (`docker compose --env-file .\.env -f .\docker\debezium\docker-compose.yml --profile traffic up -d`, see [docker/README.md](docker/README.md#6-fake-production-traffic-optional)), and watch the Dashboard (mock data off). To send test events without MySQL, run `mvn compile exec:java` (ProducerMain) in a second terminal. Details: [replayer/README.md](replayer/README.md).

### Default ports

| Service | Port |
|---|---|
| React frontend (Vite dev server) | 5173 |
| React frontend (Docker, Nginx) | 3000 |
| Spring Boot backend (+ Swagger UI) | 8080 |
| MySQL (backend metadata) | 3306 locally, **3307** in Docker |
| Kafka (Docker CDC stack) | 9092 inside Docker, **9094** from your computer |
| Kafka Connect / Debezium | 8083 |
| MySQL (CDC "production" source) | 3309 |
| PostgreSQL (replayer target) | 5432 |
| Shadow databases | random (assigned by Testcontainers) |

## ⚙️ Configuration

**Backend** (`backend/src/main/resources/application.properties`, override with environment variables):

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/shadowbase` | Backend metadata database |
| `DB_USERNAME` | `root` | MySQL user |
| `DB_PASSWORD` | `root` | MySQL password |
| `JWT_SECRET` | built-in dev value | Signs login tokens — **set your own (32+ characters)** anywhere shared |
| `SHADOWBASE_SERVICE_KEY` | `shadowbase-local-dev-service-key` | Shared secret for the replayer (set the same value on both sides) |
| `SHADOWBASE_DEMO_ACCOUNTS` | `true` | Create the demo admin / client accounts at startup |

More backend settings (token lifetime, `SQL_INIT_MODE`, WebSocket origins): [backend/README.md → Configuration](backend/README.md#configuration).

Uploads are limited to **10 MB**; data seeding uses batches of 500 rows (max 5000) and a 1-hour timeout.

**Stream Replayer** (environment variables; full list in [replayer/README.md](replayer/README.md#configuration)):

| Variable | Default | Purpose |
|---|---|---|
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | Kafka broker (use `localhost:9094` with the Docker CDC stack) |
| `KAFKA_TOPICS` | `shadowbase-events,shadowbase-topic,shadowbase_mysql.shadowbase_cdc.customers` | Topics to replay |
| `BACKEND_URL` | `http://localhost:8080` | Backend for sandbox lookup, metrics and column usage |
| `SHADOWBASE_SANDBOX_ID` | *(none)* | Sandbox to replay into when an event has none |
| `SHADOWBASE_DB_URL` / `_USER` / `_PASSWORD` | `jdbc:postgresql://localhost:5432/shadowbase`, `postgres`, `postgres` | Fallback database when no sandbox is found |

**Frontend:** settings, login session and accounts are saved in the browser's localStorage from the UI. See [frontend/README.md → Browser storage](frontend/README.md#browser-storage-localstorage).

## 📡 API Reference

Base URL: `http://localhost:8080`. Errors return `{ timestamp, status, error, message }`.

**Sandboxes**

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/sandboxes` | Create a sandbox (`{ name, userId, initialContainers }`) |
| `GET` | `/api/sandboxes/{id}` | Get a sandbox and its containers |
| `GET` | `/api/sandboxes/user/{userId}` | List a user's sandboxes |
| `POST` | `/api/sandboxes/{id}/start` | Start all containers in a sandbox |
| `POST` | `/api/sandboxes/{id}/stop` | Stop all containers in a sandbox |
| `DELETE` | `/api/sandboxes/{id}` | Delete a sandbox (kept with status `DESTROYED`) |
| `POST` | `/api/sandboxes/{id}/containers` | Add a `POSTGRESQL` or `MYSQL` container |
| `GET` | `/api/sandboxes/{id}/containers` | List a sandbox's containers |

**SQL execution**

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/sandboxes/{sandboxId}/query` | Run SQL on the sandbox's default container |
| `POST` | `/api/sandboxes/{sandboxId}/containers/{containerId}/query` | Run SQL on a specific container |

Body: `{ sql, maxRows }` → `{ columns, rows, rowCount, executionTimeMs, message, hasResultSet }`

**Schema import** (each also available under `/api/sandboxes/{sandboxId}/containers/{containerId}/...`)

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/sandboxes/{sandboxId}/schema/import` | Upload and run a `.sql` file (multipart `file`) |
| `GET` | `/api/sandboxes/{sandboxId}/schema/status` | Latest import status |
| `GET` | `/api/sandboxes/{sandboxId}/schema/imports` | Import history |

**Data seeding**

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/sandboxes/{sandboxId}/data-seeds` | Start a seeding job |
| `POST` | `/api/sandboxes/{sandboxId}/data-seeds/validate` | Check a seeding request without copying data |
| `GET` | `/api/sandboxes/{sandboxId}/data-seeds` | Seeding history |
| `GET` | `/api/sandboxes/{sandboxId}/data-seeds/{jobId}` | Job status and per-table progress |
| `POST` | `/api/sandboxes/{sandboxId}/data-seeds/{jobId}/cancel` | Cancel a running job |

**Users**

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/users` | List users |
| `GET` | `/api/users/{id}` | Get a user |
| `POST` | `/api/users` | Create a user |
| `GET` | `/api/users/demo` | Get (or create) the demo user |

**DataSources**

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/datasources` | List registered source databases |
| `GET` | `/api/datasources/{id}` | Get a DataSource |
| `POST` | `/api/datasources` | Register a DataSource |
| `DELETE` | `/api/datasources/{id}` | Delete a DataSource |
| `POST` | `/api/sandboxes/{sandboxId}/containers/{containerId}/datasource/{dataSourceId}` | Bind an existing DataSource to a container |
| `POST` | `/api/sandboxes/{sandboxId}/containers/{containerId}/datasource` | Create a DataSource and bind it to a container |

**Heap-dump analysis** *(experimental)*

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/heap-dumps/analyze` | Upload a Java `.hprof` heap dump |
| `GET` | `/api/heap-dumps/{snapshotId}/summary` | Analysis summary |
| `GET` | `/api/heap-dumps/{snapshotId}/dominators` | Dominator tree |
| `GET` | `/api/heap-dumps/{snapshotId}/objects/{objectId}/retained-size` | Retained size of an object |
| `GET` | `/api/heap-dumps/{snapshotId}/objects/{objectId}/reference-chain` | Reference chain to a GC root |

**Migration analysis and column usage**

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/analysis/migration-risk` (also `/api/analysis`) | Check a script: `{ sql, heavilyQueriedThreshold? }` → risk counts and findings |
| `GET` | `/api/analysis/column-usage?table=customers` | Recent query count per column of a table |
| `POST` | `/api/analysis/column-usage` | Record usage: `{ table, column, count }` (sent by the replayer) |
| `POST` | `/api/analysis/column-usage/reset` | Clear all usage |

**Metrics** (the dashboard polls these)

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/metrics` | `{ replayed, failed, errorRate, lastUpdatedTs }` |
| `GET` | `/api/metrics/errors?limit=50` | Recent replay errors |
| `POST` | `/api/metrics/record` | Record one replay result (sent by the replayer) |
| `POST` | `/api/metrics/reset` | Reset the counters and errors |

The complete list, with request and response details, is in [backend/README.md](backend/README.md#api-reference).

## 🧪 Running Tests

```bash
# Backend: 203 tests (5 need Docker and are skipped without it)
cd backend
./mvnw test

# Stream Replayer: unit tests (add -Dgroups=integration for the PostgreSQL test)
cd replayer
mvn -B test

# Frontend: lint, Vitest tests, production build
cd frontend
npm run lint
npm test
npm run build
```

**CI:** GitHub Actions ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) runs four jobs on every push and on pull requests to `main`: the frontend (lint, tests, build), the backend (with Docker, so all tests run), the replayer, and **docker** (builds the three images and checks the compose files). The badge at the top shows the result for `main`. When a job fails, the run's **Summary** page lists the failing tests, and the test reports can be downloaded as artifacts. A separate **End-to-end (full stack)** workflow ([`e2e.yml`](.github/workflows/e2e.yml)) starts the whole system in Docker and runs `scripts/e2e-smoke.sh`; start it by hand under **Actions → End-to-end (full stack) → Run workflow** (it also runs weekly).

## ⚠️ Known Limitations

- **Development defaults for secrets.** `JWT_SECRET`, `SHADOWBASE_SERVICE_KEY` and the demo accounts work out of the box on one computer; change them (and set `SHADOWBASE_DEMO_ACCOUNTS=false`) anywhere shared.
- **No token revoking.** A login token stays valid until it expires (8 hours), even after a password change.
- **Mock-mode logins** (mock data on) are checked in the browser only, which is fine for demos without a backend but is not security.
- **Only the `customers` table is captured** by the CDC pipeline, and MySQL changes are replayed into **PostgreSQL** sandboxes, so MySQL-only syntax can fail there (it shows up as a replay error).
- **Metrics, replay errors and column usage are kept in memory** by the backend, so they reset when it restarts.
- **Multi-statement migrations:** a script is run with one JDBC `execute()` call. MySQL needs `allowMultiQueries=true` for several statements, and the statements are not wrapped in a transaction.

## 🗓️ Development Roadmap

| Week | Backend (Java, Testcontainers, Kafka) | Frontend (React, Monaco Editor) |
|---|---|---|
| **Week 1** | **Container Engine:** Testcontainers integration; REST endpoints to spin up, seed and destroy databases | **IDE Scaffolding:** Monaco Editor in React with SQL syntax highlighting |
| **Week 2** | **CDC Setup:** Debezium on mock production DB, streaming transaction logs to Kafka | **Metrics Dashboard:** "Queries Replayed" and "Error Rate" components |
| **Mid Review** | **Cloning Audit:** fresh DB spin-up, base schema applied, production logs intercepted | **UI Synchronization:** Monaco editor executes queries against backend container APIs |
| **Week 3** | **Traffic Replay:** Java consumer reads the Kafka stream and replays it on the shadow container | **Error Logging:** live console showing SQL exceptions from shadow traffic |
| **Week 4** | **AST Analysis (Bonus):** JSqlParser warns when a script drops a heavily queried column | **Refine & Polish:** layout toggles, save / export migration scripts |
| **Final Review** | Complete DevOps tool: Docker orchestration + Kafka CDC + Java backend | Polished developer tool UI |

### Progress

- [x] Testcontainers environment APIs (PostgreSQL + MySQL sandboxes)
- [x] Schema import and data seeding
- [x] SQL query / apply-migration API
- [x] Kafka producer / consumer
- [x] Stream Replayer (INSERT / UPDATE / DELETE replay + metrics)
- [x] Docker-based MySQL → Debezium → Kafka CDC pipeline
- [x] Production-to-shadow CDC replay (Debezium events → replayer → sandbox PostgreSQL)
- [x] Metrics, replay errors and column-usage APIs (polled by the dashboard)
- [x] JSqlParser analysis: heavily queried dropped columns (bonus)
- [x] Monaco SQL editor (container picker, Ctrl+Enter, Apply Migration, risk check, history)
- [x] Sandboxes management page, Data Sources page
- [x] Metrics dashboard and live error console (live or mock data)
- [x] Export / import scripts, layout toggles, focus mode
- [x] Frontend login with admin / client roles
- [x] Automated tests + GitHub Actions CI for all three projects
- [x] Backend security: login API (JWT), roles, Spring Security configuration, replayer service key
- [x] Table creation script for the backend metadata database (`schema.sql`, runs at startup)
- [x] Mock production traffic generator (`docker compose --profile traffic`)
- [x] WebSocket push for metrics (`/ws/metrics`, with polling as fallback)
- [x] Sandbox ownership (clients only see and use their own sandboxes)
- [x] Delete users, reset passwords (admin) and change your own password ("My account")
- [x] Swagger API docs, health endpoint, column-usage tables / batch APIs
- [x] Full stack in Docker (`docker compose up`), automatic Debezium setup, end-to-end smoke test (+ manual CI workflow)

## 👥 Team

| Name | Role | Main work | Branch |
|---|---|---|---|
| **Karthig Rajan S** | Team Lead + Frontend | React UI, Monaco editor, risk check, dashboard, error console, login and roles, frontend tests, CI; repo and merge management | `Karthig_Rajan_S` |
| **Yaswanth** | Backend – Sandboxes & APIs | Sandbox and container services, schema import, data seeding, SQL query, user and DataSource APIs | `yaswanth` |
| **Koteeswari R** | Backend – Database Environments | MySQL Testcontainers environments and lifecycle, multi-database sandbox containers | `Koteeswari_R` |
| **Rohan Naik** | Stream Replayer & Kafka | Kafka producer / consumer, Debezium event parsing, sandbox discovery, SQL replay, metrics and column-usage reporting | `Rohan` |

## 🤝 Contribution Rules

1. **Each member works on their own branch** (see [Team](#-team)) — never push directly to `main`.
2. **Commit every day** with a clear message, e.g. `feat(ui): add error console filter`.
3. Open a **Pull Request** to `main`; the Team Lead reviews and merges it.
4. Branches are merged into `main` **every Friday** for progress tracking.
5. Pull the latest `main` into your branch before starting new work:
   ```bash
   git checkout <your-branch>
   git pull origin main
   ```
6. **Don't commit build output** (`target/`, `dist/`, `node_modules/`).
7. Respond to team messages within **24 hours**.

### Commit message format

| Prefix | Use for |
|---|---|
| `feat:` | A new feature |
| `fix:` | A bug fix |
| `docs:` | README or documentation changes |
| `test:` | Adding or updating tests |
| `refactor:` | Code cleanup without changing behaviour |
| `chore:` | Build, config or project setup |

---

## 📄 License

This project was built as part of an internship program at **Infotact Solutions** for learning purposes.

---

<p align="center"><b>ShadowBase</b> — break your schema in the shadows, not in production.</p>

## MySQL Change Data Capture (CDC) - Docker + Debezium

ShadowBase includes a Docker-based MySQL Change Data Capture (CDC) environment using MySQL 8.4, Debezium Connect, and Apache Kafka.

### Services

| Service | Container | Host Port |
|---|---|---|
| Kafka | `shadowbase-kafka` | 9092, 9094 |
| Debezium Connect | `shadowbase-debezium` | 8083 |
| MySQL CDC | `shadowbase-mysql-cdc` | 3309 |

### Architecture

```text
MySQL 8.4
    |
    | Binary Log (ROW format)
    v
Debezium MySQL Connector
    |
    v
Apache Kafka
    |
    v
ShadowBase Java Replayer
```

### Configuration Files
- `docker/debezium/validate-config.ps1` - Validates the Debezium connector configuration.
- `docker/debezium/health-check.ps1` - Checks CDC containers, REST API, connector, and task health.
- `docker/debezium/docker-compose.yml` - Docker services, networking, persistent storage, health checks, and startup dependencies.
- `docker/debezium/connector-config.json` - MySQL Debezium connector configuration.
- `.env.example` - Example environment configuration.

### Prerequisites

- Docker Desktop installed and running.
- A local `.env` file in the repository root.
- `MYSQL_ROOT_PASSWORD` configured in `.env`.

Never commit the local `.env` file or expose database passwords.

### Start CDC Infrastructure

Run from the repository root:

```powershell
docker compose --env-file .\.env -f .\docker\debezium\docker-compose.yml up -d
```

### Verify Container Health

```powershell
docker compose --env-file .\.env -f .\docker\debezium\docker-compose.yml ps
```

Kafka, Debezium Connect, and MySQL CDC have Docker health checks. Debezium Connect waits for Kafka to become healthy before starting.

### Access Debezium REST API

Check the Debezium Connect service:

```powershell
Invoke-RestMethod http://localhost:8083/
```

List registered connectors:

```powershell
Invoke-RestMethod http://localhost:8083/connectors
```

Check the MySQL connector status:

```powershell
Invoke-RestMethod http://localhost:8083/connectors/shadowbase-mysql-connector/status
```

### Kafka Listeners

- Internal Docker applications: `kafka:9092`
- Applications running on the host: `localhost:9094`

### Stop CDC Infrastructure

```powershell
docker compose --env-file .\.env -f .\docker\debezium\docker-compose.yml down
```

The command preserves the named MySQL data volume. Avoid `down -v` unless you intentionally want to delete the stored CDC data.
