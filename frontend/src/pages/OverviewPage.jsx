// OverviewPage.jsx — the start page ("/overview", and "/" redirects here).
// Sections:
//   a) header        — what ShadowBase is, in one line
//   b) How it works  — the architecture diagram + the 6 steps in plain English
//   c) Live status   — Backend, Debezium connector, Active sandbox, Live traffic (every 15 s)
//   d) Quick start   — a 6-step checklist; ticks are saved in localStorage
//   e) Modules       — one card per part of the app, with an "Open" link
import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import ArchitectureDiagram from '../components/ArchitectureDiagram.jsx'
import { useToast } from '../components/ToastProvider.jsx'
import { useDocumentTitle } from '../hooks/useDocumentTitle.js'
import {
  isMockMode,
  checkBackendHealth,
  getConnectorStatus,
  getAllColumnUsage,
  getErrorMessage,
  CURRENT_SANDBOX_KEY,
} from '../services/api.js'
import { getHeavyThreshold } from '../services/migrationRisk.js'

const REFRESH_INTERVAL_MS = 15000 // refresh the status cards every 15 seconds
const QUICKSTART_KEY = 'shadowbase.quickstart'
const CURRENT_CONTAINER_KEY = 'shadowbase.currentContainerId'
const DOCKER_COMMAND = 'cd docker/debezium && docker compose up -d'

// "How it works" in plain English (matches the diagram).
const HOW_IT_WORKS = [
  'Your production MySQL database writes every change to its binlog.',
  'Debezium (running in Kafka Connect on port 8083) reads the binlog and turns each change into an event.',
  'The events are sent to a Kafka topic, in the same order they happened.',
  'The Replayer reads the topic and replays each change against the shadow database.',
  'The shadow database is a throw-away copy started with Testcontainers, where you apply your new schema.',
  'The Spring Boot API (port 8080) runs your scripts on the shadow DB and reports errors and metrics to this React UI.',
]

// The Quick start checklist: id (saved in localStorage), text, and the page to open.
const QUICKSTART_STEPS = [
  { id: 'docker', title: 'Start Docker services', to: null, command: DOCKER_COMMAND },
  { id: 'sandbox', title: 'Create a sandbox', to: '/sandboxes' },
  { id: 'container', title: 'Add a PostgreSQL container', to: '/sandboxes' },
  { id: 'query', title: 'Run a query', to: '/editor' },
  { id: 'risk', title: 'Load the demo script and click Check Risk', to: '/editor' },
  { id: 'dashboard', title: 'Watch the dashboard', to: '/dashboard' },
]

// The Modules cards.
const MODULES = [
  { title: 'SQL Editor', to: '/editor', text: 'Write and run SQL or migration scripts against a shadow database container.' },
  { title: 'Sandboxes', to: '/sandboxes', text: 'Create, start and stop disposable shadow databases and their containers.' },
  { title: 'Data Sources', to: '/datasources', text: 'Save database connections, test them and link them to a container.' },
  { title: 'Dashboard', to: '/dashboard', text: 'Watch replayed traffic, the error rate, column usage and live SQL errors.' },
  { title: 'Risk Checker', to: '/editor', text: 'Check a migration for breaking changes, like dropping a column live queries still use.' },
  { title: 'CDC Pipeline', to: '/dashboard', text: 'See whether MySQL, Debezium, Kafka, the Replayer and the shadow DB are healthy.' },
]

// ---------- localStorage helpers (storage can throw, so always try/catch) ----------

function readStorage(key) {
  try {
    return localStorage.getItem(key) || ''
  } catch {
    return ''
  }
}

// The ticked Quick start steps: a list of ids, e.g. ["docker", "sandbox"].
function readTicks() {
  try {
    const parsed = JSON.parse(localStorage.getItem(QUICKSTART_KEY) || '[]')
    return Array.isArray(parsed) ? parsed : []
  } catch {
    return []
  }
}

function saveTicks(ticks) {
  try {
    localStorage.setItem(QUICKSTART_KEY, JSON.stringify(ticks))
  } catch {
    // Storage blocked — the ticks just won't be remembered.
  }
}

// Formats a timestamp as hh:mm:ss (24-hour), e.g. "14:05:09".
function formatTime(ts) {
  return new Date(ts).toLocaleTimeString('en-GB')
}

// ---------- Working out each status card ----------
// Every card is { color: 'green' | 'amber' | 'red' | 'grey', detail: 'one line' }.

function backendCard(ok) {
  return ok ? { color: 'green', detail: 'Online (localhost:8080)' } : { color: 'red', detail: 'Offline – start the Spring Boot backend' }
}

function connectorCard(result) {
  if (result.status === 'rejected') return { color: 'grey', detail: 'Kafka Connect not reachable on :8083' }
  const status = result.value
  if (!status.registered) return { color: 'grey', detail: 'Connector not registered' }
  const taskFailed = status.tasks.some((task) => task.state === 'FAILED')
  if (status.connectorState === 'FAILED' || taskFailed) return { color: 'red', detail: 'FAILED – see the Dashboard for details' }
  if (status.connectorState === 'RUNNING') return { color: 'green', detail: 'RUNNING' }
  return { color: 'amber', detail: status.connectorState } // PAUSED or UNASSIGNED
}

function sandboxCard() {
  const sandboxId = readStorage(CURRENT_SANDBOX_KEY)
  if (!sandboxId) return { color: 'grey', detail: 'None selected – pick one on Sandboxes' }
  const containerId = readStorage(CURRENT_CONTAINER_KEY)
  const container = containerId ? ` · container ${containerId.slice(0, 8)}` : ''
  return { color: 'green', detail: `${sandboxId.slice(0, 8)}${container}` }
}

// "N tables · M columns tracked · K heavily queried" from { table: { column: count } }.
function trafficCard(result, mock) {
  if (result.status === 'rejected') {
    return { color: 'grey', detail: `Not available (${getErrorMessage(result.reason)})` }
  }
  const usage = result.value || {}
  const threshold = getHeavyThreshold()
  const tables = Object.keys(usage)
  let columns = 0
  let heavy = 0
  for (const table of tables) {
    for (const count of Object.values(usage[table] || {})) {
      columns += 1
      if (Number(count) >= threshold) heavy += 1
    }
  }
  if (columns === 0) return { color: 'grey', detail: 'No traffic tracked yet' }
  const detail = `${tables.length} tables · ${columns} columns tracked · ${heavy} heavily queried`
  // Mock data is shown, but with a grey dot (it isn't real traffic).
  return { color: mock ? 'grey' : 'green', detail: mock ? `${detail} (mock data)` : detail }
}

// One status card: coloured dot, name, one line of detail.
function StatusCard({ name, card }) {
  return (
    <div className="overview-card status-card">
      <div className="status-card-head">
        <span className={`status-dot ${card.color}`} aria-label={card.color} />
        <span className="status-card-name">{name}</span>
      </div>
      <p className="status-card-detail">{card.detail}</p>
    </div>
  )
}

const CHECKING = { color: 'grey', detail: 'Checking...' }

function OverviewPage() {
  useDocumentTitle('Overview') // browser tab: "Overview · ShadowBase"
  const toast = useToast()
  const navigate = useNavigate() // lets a button open another page

  // ---- Live status ----
  const [status, setStatus] = useState({
    backend: CHECKING,
    connector: CHECKING,
    sandbox: CHECKING,
    traffic: CHECKING,
  })
  const [lastChecked, setLastChecked] = useState(null)

  // ---- Quick start ----
  const [ticks, setTicks] = useState(readTicks)

  // Check everything now, then every 15 seconds. The cleanup stops the timer when you
  // leave the page.
  useEffect(() => {
    let cancelled = false // stops old answers from changing the page

    function refresh() {
      const mock = isMockMode()
      // Ask for everything at once; allSettled waits for all, even if some fail.
      Promise.allSettled([
        mock ? Promise.resolve(null) : checkBackendHealth(),
        mock ? Promise.resolve(null) : getConnectorStatus(),
        getAllColumnUsage(),
      ]).then(([backend, connector, traffic]) => {
        if (cancelled) return
        setStatus({
          backend: mock ? { color: 'grey', detail: 'Mock mode' } : backendCard(backend.value),
          connector: mock ? { color: 'grey', detail: 'Mock mode' } : connectorCard(connector),
          sandbox: sandboxCard(),
          traffic: trafficCard(traffic, mock),
        })
        setLastChecked(Date.now())
      })
    }

    refresh()
    const timer = setInterval(refresh, REFRESH_INTERVAL_MS)
    return () => {
      cancelled = true
      clearInterval(timer)
    }
  }, [])

  // Tick or untick one Quick start step, and save the ticks.
  function toggleTick(id) {
    setTicks((current) => {
      const updated = current.includes(id) ? current.filter((t) => t !== id) : [...current, id]
      saveTicks(updated)
      return updated
    })
  }

  // "Reset": untick every step.
  function resetTicks() {
    setTicks([])
    saveTicks([])
  }

  // Copy the Docker command. The clipboard can be blocked, so try/catch.
  async function copyCommand() {
    try {
      await navigator.clipboard.writeText(DOCKER_COMMAND)
      toast.success('Command copied')
    } catch {
      toast.error('Could not copy to the clipboard.')
    }
  }

  // Only count ticks that belong to a step (old or unknown ids are ignored).
  const doneCount = QUICKSTART_STEPS.filter((step) => ticks.includes(step.id)).length
  const percent = Math.round((doneCount / QUICKSTART_STEPS.length) * 100)

  return (
    <div className="overview">
      {/* ---- a) Header ---- */}
      <header className="overview-header">
        <h2>ShadowBase – Zero-Downtime Schema Migration Sandbox</h2>
        <p>
          Test risky schema changes against live production traffic in a disposable shadow
          database, before they reach production.
        </p>
      </header>

      {/* ---- b) How it works ---- */}
      <section className="overview-section" aria-labelledby="how-title">
        <h3 id="how-title">How it works</h3>
        <div className="arch-panel">
          <ArchitectureDiagram />
        </div>
        <ol className="how-steps">
          {HOW_IT_WORKS.map((step) => (
            <li key={step}>{step}</li>
          ))}
        </ol>
      </section>

      {/* ---- c) Live status ---- */}
      <section className="overview-section" aria-labelledby="status-title">
        <div className="overview-section-head">
          <h3 id="status-title">Live status</h3>
          <span className="card-meta">Last checked {lastChecked ? formatTime(lastChecked) : '—'}</span>
        </div>
        <div className="overview-grid status-grid">
          <StatusCard name="Backend" card={status.backend} />
          <StatusCard name="Debezium connector" card={status.connector} />
          <StatusCard name="Active sandbox" card={status.sandbox} />
          <StatusCard name="Live traffic" card={status.traffic} />
        </div>
      </section>

      {/* ---- d) Quick start ---- */}
      <section className="overview-section" aria-labelledby="quickstart-title">
        <div className="overview-section-head">
          <h3 id="quickstart-title">Quick start</h3>
          <span className="quickstart-count">
            {doneCount} of {QUICKSTART_STEPS.length} done
          </span>
          <button className="link-button" onClick={resetTicks}>
            Reset
          </button>
        </div>

        {/* Progress bar */}
        <div
          className="progress"
          role="progressbar"
          aria-label="Quick start progress"
          aria-valuemin={0}
          aria-valuemax={QUICKSTART_STEPS.length}
          aria-valuenow={doneCount}
        >
          <div className="progress-fill" style={{ width: `${percent}%` }} />
        </div>

        <ol className="quickstart-list">
          {QUICKSTART_STEPS.map((step) => {
            const done = ticks.includes(step.id)
            return (
              <li key={step.id} className={done ? 'quickstart-step done' : 'quickstart-step'}>
                <label className="quickstart-label">
                  <input type="checkbox" checked={done} onChange={() => toggleTick(step.id)} />
                  <span>{step.title}</span>
                </label>
                {step.command && (
                  // The Docker command, with a Copy button.
                  <div className="quickstart-command">
                    <code>{step.command}</code>
                    <button className="small-button" onClick={copyCommand}>
                      Copy
                    </button>
                  </div>
                )}
                {step.to && (
                  <button className="small-button" onClick={() => navigate(step.to)}>
                    Go
                  </button>
                )}
              </li>
            )
          })}
        </ol>
      </section>

      {/* ---- e) Modules ---- */}
      <section className="overview-section" aria-labelledby="modules-title">
        <h3 id="modules-title">Modules</h3>
        <div className="overview-grid module-grid">
          {MODULES.map((module) => (
            <div key={module.title} className="overview-card module-card">
              <h4>{module.title}</h4>
              <p>{module.text}</p>
              <Link to={module.to} className="small-button module-open">
                Open
              </Link>
            </div>
          ))}
        </div>
      </section>
    </div>
  )
}

export default OverviewPage
