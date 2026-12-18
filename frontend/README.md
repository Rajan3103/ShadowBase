# ShadowBase – Frontend

The browser UI for **ShadowBase**, a zero-downtime schema migration sandbox.
Write and test migration scripts against shadow database containers, check them for breaking changes, and watch live shadow-traffic errors before anything reaches production.

It talks to the [backend](../backend/README.md) on port 8080 and to Kafka Connect (the [CDC pipeline](../docker/README.md)) on port 8083. With **mock mode** (the default) it works without either.

## Features

- **Login with two roles** (every page needs a login; `/` opens the SQL Editor after signing in)
  - **Admin / Client** tabs on the login page; an account can only sign in on its own tab
  - Demo accounts: **admin@shadowbase.dev / admin123** and **client@shadowbase.dev / client123** (the **Fill in** button types them for you)
  - **Admin**: every page. **Client**: SQL Editor, Sandboxes and Dashboard only. A client who opens an admin page by its address sees **Admins only**
  - After signing in you go back to the page you tried to open; after **Log out** the next person starts on the SQL Editor
  - The sidebar shows the signed-in email, a role badge and **Log out**
  - **Mock data off → the backend checks the login** (`POST /api/auth/login`) and returns a token. The app sends it on every request (`Authorization: Bearer …`), and the backend enforces the roles on every endpoint.
    - Signing in also selects your own user, so the Sandboxes page shows your sandboxes.
    - If the token expires or becomes invalid, you are sent back to the login page with a message.
  - **Mock data on → checked in this browser** (no backend needed; demo only, see [Known limitations](#known-limitations))
  - A link at the bottom of the login page switches between the two, so you're never locked out when the backend is down
- **Users** (admin only)
  - Every account with its role and creation date, and **Add account** (email, password of 6+ characters, role)
  - **Delete** (not yourself or the last admin) in both modes
  - Mock data off: the real backend accounts (passwords hashed with BCrypt by the backend), plus **Reset password** for a user who forgot theirs. The backend refuses to delete a user who still owns sandboxes, and shows why
  - Mock data on: the browser's accounts (passwords stored as SHA-256 hashes)
- **My account** (everyone)
  - Shows who you are and lets you **change your password** (current password + new one twice). Checked by the backend (`POST /api/auth/password`), or in the browser with mock data on
- **SQL Editor**
  - Choose the target container in the active sandbox
  - Run queries (button or **Ctrl+Enter** / **Cmd+Enter**) and see results with a row count, time and message
  - **Apply Migration** with an in-page safety confirmation
  - **Check Risk**: lists risky operations (DROP, RENAME, type changes, …) with level, line, table and statement; click a finding to jump to its line. Risky lines are underlined in the editor. Apply Migration requires a tick-box when there are high / breaking risks
  - **Heavily queried columns**: dropping a column that live traffic still uses (at least the threshold from Settings) shows a bold **CRITICAL** finding on top, a usage bar (`120 queries · threshold 50`) and a red banner
  - Each finding shows its table and column as tags; the summary adds "· N heavily queried column(s) dropped"
  - **Suggested fix**: findings can include a fix (from the server, or from the local check). **Copy** it, or **Insert below** to add it at the end of the script (plain-English advice is added as `--` comment lines)
  - **Demo scripts**: 10 ready-made examples, from safe to breaking, plus setup and reset (see [docs/DEMO.md](../docs/DEMO.md))
  - History of the last 20 scripts you ran
  - Save, load and delete named scripts; **Open** a `.sql` file and **Export** to `.sql`
  - Layouts: **Split**, **Side by side**, **Editor only**, plus **Focus mode** (hides the sidebar, Esc to exit)
- **Sandboxes**
  - Create, start, stop and delete sandboxes
  - Add containers and see their status and JDBC URLs
  - Import a schema (`.sql`) and seed data
  - Pick the active sandbox for the editor and dashboard
- **Data Sources** (admin only; DataSource Diagnostics)
  - Table of saved database connections with their linked container
  - **Test** one connection or **Test all** ("3 of 4 connected"), with latency (green < 50 ms, amber < 200 ms, red otherwise), database type and message
  - **Link to active container** and **Delete** (with an inline confirm)
  - **Add data source** form with **Test connection** before saving (the password is never shown or stored in the browser)
- **Dashboard**
  - **CDC pipeline status**: MySQL source (binlog) → Debezium connector → Kafka topic → Replayer → Shadow DB, each with a coloured status; the connector status comes from Kafka Connect every 10 seconds (**Check now** to refresh); a failed task shows its error under **Details**, and an unregistered connector shows how to register it
  - Live metrics: queries replayed, failed queries, error rate and status
  - Badge showing the data source: Mock data / Live / Live unavailable (fallback); "Last updated" time and a pulse dot while live
  - Error-rate chart with a 5% warning line
  - **Reset**: in live mode also resets the backend counters and clears the console
  - **Column usage**: bar chart of how many recent queries used each column of a table (red at or above the heavy threshold), refreshed every 10 seconds, with **Reset usage**. Pick the table from a dropdown of tracked tables, or **Custom…** to type any name
  - Live SQL error console with filters and a **Copy** button per line (can be shown or hidden)
- **Settings** (admin only)
  - Turn mock mode on or off
  - Dashboard data source: Mock or Live from backend
  - **Heavily queried threshold (queries)**: default 50; dropping a column used by at least this many recent queries is CRITICAL (used by the risk check and the column usage chart)
  - Choose, enter or create a user ID
- **Across the app**
  - **Faster start:** the big pages (Editor, Dashboard, …) are separate files that download the first time you open them (`React.lazy`), so the first load is smaller; "Loading..." shows meanwhile
  - **Midnight Indigo theme**: dark navy with indigo accents, including the code editor. All colours are CSS variables at the top of `src/index.css` (chart and editor colours are in `src/theme.js`), so a new theme means changing those two places
  - **Sidebar**: backend status (Online / Offline / Mock mode), checked every 15 seconds, and a **Shortcuts (?)** link
  - **Toast notifications** (bottom-right) for sandbox, script, migration, data source and metrics actions; errors stay longer (7 s)
  - **Error boundary**: if a page crashes, it shows the error with **Try again** and **Go to SQL Editor**, and the rest of the app keeps working
  - **404 page** for unknown addresses, with links to the main pages
  - **Keyboard shortcuts help**: press **?** (when not typing) to open it; **Esc** closes it first, the next Esc exits focus mode
  - Tab titles per page (e.g. "SQL Editor · ShadowBase") and a visible focus ring for keyboard users

## Tech stack

- [React 19](https://react.dev)
- [Vite 8](https://vite.dev)
- [React Router 7](https://reactrouter.com)
- [Monaco Editor](https://github.com/suren-atoyan/monaco-react) (`@monaco-editor/react`)
- [Axios](https://axios-http.com)
- [Recharts](https://recharts.org)
- [oxlint](https://oxc.rs) for linting
- Plain CSS (`src/index.css`), no UI library

## Prerequisites

- **Node.js 20.19+ or 22.12+** (needed by Vite). Check with `node -v`.

## Run it

```powershell
cd frontend
npm install      # install dependencies (first time, or after package.json changes)
npm run dev      # start the dev server at http://localhost:5173
```

| Command | What it does |
|---|---|
| `npm run dev` | Dev server with hot reload on http://localhost:5173 |
| `npm run build` | Production build into `dist/` |
| `npm run preview` | Serve the `dist/` build locally |
| `npm run lint` | Check the code with oxlint |
| `npm test` | Run the automated tests once (see [Testing](#testing)) |
| `npm run test:watch` | Re-run the tests while you edit |
| `npm run test:coverage` | Run the tests and show code coverage |

> After changing `vite.config.js` (for example the proxies), stop and restart `npm run dev`.

**In Docker:**
- The `Dockerfile` builds the app and serves it with **Nginx**. `nginx.conf` forwards `/api`, `/ws` (WebSocket) and `/connect` to the backend and Kafka Connect, just like the Vite dev server, and sends unknown paths to `index.html`, so `/editor` survives a refresh.
- It is part of the full stack (repository root: `docker compose up -d --build`), on **http://localhost:3000**.
- To build only this image: `docker build -t shadowbase-frontend ./frontend`.

## Mock mode vs real backend

**Mock mode is on by default.** Every page works with realistic fake data, so no backend is needed.

To use the real backend:

1. Start the Spring Boot backend on **http://localhost:8080** (see [backend/README.md](../backend/README.md)).
2. Run `npm run dev`. The Vite dev server forwards every request starting with `/api` to `http://localhost:8080` (see `vite.config.js`), so there are no CORS problems.
   Requests starting with `/connect` go to **Kafka Connect** on `http://localhost:8083`, with `/connect` removed (e.g. `/connect/connectors/shadowbase-mysql-connector/status` → `http://localhost:8083/connectors/shadowbase-mysql-connector/status`). This is used by the CDC pipeline panel on the Dashboard.
3. Open **Settings**, untick **Use mock data**, and choose or create a user.

### Dashboard: Mock vs Live

The dashboard has its own setting: **Settings → Dashboard data source**.

- **Mock** (default): numbers and errors are made up in the browser.
- **Live from backend**:
  - The dashboard opens a **WebSocket** (`/ws/metrics?token=…`), and the backend **pushes** every change about a second after it happens. The badge says **Live**.
  - If the socket can't open or drops, it falls back to **polling** (badge **Live (polling)**): `GET /api/metrics` every 2 seconds, and `GET /api/metrics/errors?limit=50` every 3 seconds for the error console. Only errors with new ids are added, oldest first.
  - The WebSocket needs a backend login (mock data off). A mock-mode login has no token, so it uses polling.
- If polling fails **3 times in a row**, the dashboard switches to mock data and shows an amber **"Live unavailable – showing mock data"** badge (hover it to see why). Press **Reset** (or leave and reopen the page) to try live again.
- "Use mock data" and "Dashboard data source" are separate settings: keep mock data **off** when testing live mode.

### Risk checker: server vs local

- **Real backend** (mock mode off): **Check Risk** and **Apply Migration** send the script to `POST /api/analysis/migration-risk` and show **"Checked by server"**.
- **Mock mode, or the server can't be reached**: a simpler regex check runs in the browser and the panel shows **"Checked locally"** (hover it to see why).
- **Heavily queried columns**: the threshold from Settings is sent to the server as `heavilyQueriedThreshold`. The local check also finds `ALTER TABLE t DROP COLUMN c` and looks up the usage with `GET /api/analysis/column-usage?table=t`; if that can't be loaded, the extra check is skipped.

### CDC pipeline: Mock vs real

- **Mock mode**: the Debezium connector is always shown as `RUNNING`.
- **Real**: the panel calls Kafka Connect through the `/connect` proxy. If Kafka Connect isn't running it shows *"Kafka Connect not reachable on :8083"*; if the connector isn't registered it shows how to register it (see [docker/README.md](../docker/README.md)).

### Backend endpoints the UI uses

| Area | Endpoints |
|---|---|
| Sandboxes | `POST /api/sandboxes`, `GET /api/sandboxes/{id}`, `GET /api/sandboxes/user/{userId}`, `POST /api/sandboxes/{id}/start`, `POST /api/sandboxes/{id}/stop`, `DELETE /api/sandboxes/{id}` |
| Containers | `POST /api/sandboxes/{id}/containers`, `GET /api/sandboxes/{id}/containers` |
| Queries | `POST /api/sandboxes/{id}/containers/{containerId}/query` (or `/api/sandboxes/{id}/query`) |
| Schema & seeding | `POST …/schema/import`, `GET …/schema/status`, `POST /api/sandboxes/{id}/data-seeds`, `GET /api/sandboxes/{id}/data-seeds/{jobId}` |
| Login | `POST /api/auth/login`, `GET /api/auth/ping` (the sidebar's health check, no login needed) |
| Users | `GET /api/users`, `POST /api/users` (with `role`), `DELETE /api/users/{id}`, `PUT /api/users/{id}/password`, `GET /api/users/demo` |
| My account | `POST /api/auth/password` |
| Column usage | `GET /api/analysis/column-usage?table=…`, `GET /api/analysis/column-usage/tables`, `POST /api/analysis/column-usage/reset` |
| Live metrics | WebSocket `/ws/metrics?token=…` (falls back to the metrics endpoints above) |
| Metrics | `GET /api/metrics`, `POST /api/metrics/reset`, `GET /api/metrics/errors?limit=50` |
| Risk check | `POST /api/analysis/migration-risk` (body `{ sql, heavilyQueriedThreshold? }`) |
| Column usage | `GET /api/analysis/column-usage?table=…`, `GET /api/analysis/column-usage` (all tables), `GET /api/analysis/column-usage/tables`, `POST /api/analysis/column-usage`, `POST /api/analysis/column-usage/reset` |
| Kafka Connect (port 8083, via `/connect`) | `GET /connectors/shadowbase-mysql-connector/status` |
| Data sources | `GET /api/datasources`, `POST /api/datasources`, `DELETE /api/datasources/{id}`, `POST /api/datasources/{id}/test`, `POST /api/datasources/test`, `POST /api/sandboxes/{sandboxId}/containers/{containerId}/datasource/{dataSourceId}` |

## Testing

Automated tests use **[Vitest](https://vitest.dev)** (the test runner) with **jsdom** (a fake browser inside Node) and **React Testing Library** (renders components and finds things on screen the way a user would: by role, label or text).

```powershell
npm test                # run every test once (this is what CI runs)
npm run test:watch      # keep running; re-runs the tests for files you change
npm run test:coverage   # run once and show how much code the tests cover
```

`test:coverage` prints a table in the terminal and writes a web page to `coverage/index.html` (the `coverage/` folder is not committed).

**Where the tests live**

| Folder | What is tested |
|---|---|
| `src/services/__tests__/` | `migrationRisk`, `scripts`, `demoScripts` (each demo gives the promised risk level), `metrics`, `metrics.websocket` (push + fallback to polling, with a fake WebSocket), `api` (mock mode), `auth` (local login, accounts, page access), `auth.backend` (backend login, token, expiry) |
| `src/components/__tests__/` | `ResultsTable`, `ErrorConsole`, `ErrorBoundary`, `ShortcutsHelp` |
| `src/pages/__tests__/` | `EditorPage` (run a query, Check Risk on a demo script), `SandboxesPage` (list, create), `DataSourcesPage` (list, Test all), `DashboardPage` (badge, metric cards), `AccountPage` (change password), `NotFoundPage`, `SettingsPage`, `LoginPage` (sign-in, role tabs, logout, admin-only pages, mock/backend switch), `UsersPage` (browser accounts), `UsersPage.backend` (backend accounts: add, delete, reset password) |
| `src/test/setup.js` | Runs before every test file (see below) |
| `src/test/utils.jsx` | `renderWithProviders(ui, { route, role })`: renders inside a `MemoryRouter`, the `ToastProvider` and the `AuthProvider`; `role: 'admin'` or `'client'` starts the test signed in |

A test file is any file named `*.test.js` or `*.test.jsx`.

**What `setup.js` does**

- Before each test: clears `localStorage` and turns mock mode on, so no test needs the backend and no test depends on another.
- After each test: removes what was rendered and switches back to real timers.
- Adds `window.matchMedia` and `navigator.clipboard.writeText`, which jsdom doesn't have.
- **Monaco** is replaced by a plain `<textarea data-testid="monaco">`. Typing in it calls `onChange`, and `onMount` gets a small fake editor whose `getValue()` / line functions read the textarea (decorations, cursor moves and scrolling do nothing). The real editor needs a real browser and downloads its code from a CDN.
- **Recharts** stays real, except `ResponsiveContainer`, which gives charts a fixed 800 × 400 size. jsdom has no layout, so it would otherwise measure 0 × 0 and draw nothing.

**Before opening a pull request**

```powershell
npm run lint     # should report no new warnings
npm test         # all tests must pass
npm run build    # must finish with "built in ..."
```

GitHub Actions runs the same three commands on every push (see `.github/workflows/ci.yml` and the CI badge in the root README).

Things the tests don't cover yet should still be checked by hand with `npm run dev`:

1. **Mock mode** (default): every page loads; Check Risk on `ALTER TABLE customers DROP COLUMN email;` shows a CRITICAL finding with a suggested fix; Data Sources → Test all shows "3 of 4 connected"; the Dashboard panels update.
2. **App-wide**: actions show toasts; tab titles change per page; at phone width (~375 px) nothing scrolls sideways.
3. **Real backend** (mock data off): the sidebar shows *Online*; queries, risk checks ("Checked by server") and the live dashboard work. With the backend stopped, the app falls back gracefully (Offline, "Checked locally", amber dashboard badge).

## Folder structure

```
frontend/
├── index.html
├── package.json
├── vite.config.js                # Dev server; proxies /api and /ws → :8080, /connect → :8083; test settings
├── Dockerfile                    # Build the app, serve it with Nginx (port 80 → 3000 in docker compose)
├── nginx.conf                    # Nginx: the app + forwarding of /api, /ws, /connect
└── src/
    ├── main.jsx                  # Entry point: BrowserRouter + ToastProvider + AuthProvider + App
    ├── App.jsx                   # Login gate, layout, routes, focus mode, "?" shortcut, error boundary
    ├── index.css                 # All styles; theme colours as CSS variables at the top
    ├── theme.js                  # Theme colours for charts and the code editor
    ├── components/
    │   ├── Sidebar.jsx           # Links for your role, backend status, signed-in user + Log out
    │   ├── AuthProvider.jsx      # Who is logged in + useAuth() hook
    │   ├── RequireRole.jsx       # Shows "Admins only" to clients on admin pages
    │   ├── SqlEditor.jsx         # Monaco SQL editor + Ctrl/Cmd+Enter shortcut
    │   ├── ResultsTable.jsx      # Query results, empty message or error
    │   ├── SandboxCard.jsx       # One sandbox: actions, containers, schema import, seeding
    │   ├── ErrorConsole.jsx      # Live SQL error console with filters
    │   ├── ColumnUsagePanel.jsx  # Column usage bar chart (Dashboard)
    │   ├── PipelineStatus.jsx    # CDC pipeline status (Dashboard)
    │   ├── ToastProvider.jsx     # Toast notifications + useToast() hook
    │   ├── ErrorBoundary.jsx     # Catches page crashes
    │   └── ShortcutsHelp.jsx     # Keyboard shortcuts dialog
    ├── hooks/
    │   └── useDocumentTitle.js   # Sets the browser tab title
    ├── pages/
    │   ├── LoginPage.jsx         # Sign in with Admin / Client tabs
    │   ├── UsersPage.jsx         # Admin: list, add, delete accounts, reset passwords
    │   ├── AccountPage.jsx       # My account: change your own password
    │   ├── EditorPage.jsx        # SQL editor, migrations, risk check, saved scripts, layouts
    │   ├── SandboxesPage.jsx     # List and create sandboxes
    │   ├── DataSourcesPage.jsx   # Data sources: test, link, delete, add
    │   ├── DashboardPage.jsx     # Pipeline, metrics, chart, column usage, error console
    │   ├── SettingsPage.jsx      # Mock mode, data source, threshold, whose sandboxes to view
    │   └── NotFoundPage.jsx      # 404 page
    ├── services/
    │   ├── api.js                # Backend REST calls, each with a mock branch
    │   ├── metrics.js            # Live metrics and error streams (mock or polling)
    │   ├── auth.js               # Login, accounts, sessions and which role may open which page
    │   ├── migrationRisk.js      # Migration risk check (server, with local fallback)
    │   ├── scripts.js            # Saved scripts in localStorage
    │   ├── demoScripts.js        # The "Demo scripts" list; the SQL files are in src/demos/
    │   └── __tests__/            # Service tests (components/ and pages/ have one too)
    └── test/
        ├── setup.js              # Runs before every test: storage reset, Monaco/Recharts mocks
        └── utils.jsx             # renderWithProviders (router + toasts + login)
```

## Browser storage (localStorage)

| Key | What it stores |
|---|---|
| `shadowbase.useMock` | Mock mode on / off (`"true"` / `"false"`, default on) |
| `shadowbase.userId` | The current user ID |
| `shadowbase.currentSandboxId` | The active sandbox for the editor and dashboard |
| `shadowbase.currentContainerId` | The container the SQL editor runs against |
| `shadowbase.queryHistory` | The last 20 scripts run in the editor (text, time, success) |
| `shadowbase.savedScripts` | Saved scripts: `{ name, sql, updatedAt }` |
| `shadowbase.editorLayout` | Editor layout: `split`, `side` or `editor` |
| `shadowbase.focusMode` | Focus mode on / off |
| `shadowbase.showConsole` | Dashboard error console shown / hidden |
| `shadowbase.metricsSource` | Dashboard data source: `mock` (default) or `polling` (live) |
| `shadowbase.heavyThreshold` | Heavily queried threshold in queries (default `50`) |
| `shadowbase.session` | The signed-in user: `{ email, role, loggedInAt, source }`, plus `token`, `expiresAt` and `userId` for a backend login (never the password) |
| `shadowbase.accounts` | Login accounts: `{ email, role, passwordHash, createdAt }` (only saved once an admin adds or deletes one; until then the two demo accounts are used) |

To reset everything, clear the site data in your browser (DevTools → Application → Local Storage).

## Known limitations

- **Mock-mode logins are not security.** With mock data on, accounts and sessions live in the browser's localStorage, so anyone can edit them in DevTools. That's fine for demos without a backend. With mock data off, the backend checks every request (see [backend/README.md → Security](../backend/README.md#security)).
- The login token is kept in localStorage, so a script injected into the page could read it. That's acceptable for this project; an httpOnly cookie would be safer.
- **Only admins can change the Dashboard data source** (it's on the Settings page), and the setting is per browser.
- Browser (mock-mode) accounts are per browser: an account added on one computer doesn't exist on another.
