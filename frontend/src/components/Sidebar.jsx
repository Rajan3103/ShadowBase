// Sidebar.jsx — the left navigation bar with the app title and page links.
// NavLink is like a normal link, but it knows when its page is open,
// so we can give the active link the "active" CSS class.
// Only the pages your role may open are listed (clients don't see the admin pages).
// At the bottom it shows whether the backend is reachable:
//   green "Online", red "Offline", or grey "Mock mode" (no backend needed),
// and who is signed in, with a "Log out" button.
import { useEffect, useState } from 'react'
import { NavLink, useLocation } from 'react-router-dom'
import { isMockMode, checkBackendHealth } from '../services/api.js'
import { PAGES } from '../services/auth.js'
import { useAuth } from './AuthProvider.jsx'
import { useToast } from './ToastProvider.jsx'

const HEALTH_CHECK_INTERVAL_MS = 15000 // check the backend every 15 seconds

// The sidebar links come from PAGES in services/auth.js (path, label and allowed roles).

// Text and dot colour for each status.
const STATUS_INFO = {
  mock: { label: 'Mock mode', dot: 'status-dot grey' },
  checking: { label: 'Checking...', dot: 'status-dot grey' },
  online: { label: 'Online', dot: 'status-dot green' },
  offline: { label: 'Offline', dot: 'status-dot red' },
}

// Props:
//   onOpenShortcuts — opens the keyboard shortcuts help (App.jsx)
function Sidebar({ onOpenShortcuts }) {
  // useLocation makes the Sidebar re-draw on every page change, so a mock-mode change
  // made on the Settings page is picked up as soon as you go to another page.
  useLocation()
  const mock = isMockMode()
  const { user, logout } = useAuth()
  const toast = useToast()

  // Only the pages this user's role may open.
  const links = PAGES.filter((page) => user && page.roles.includes(user.role))

  // Log out. App.jsx then sees nobody is logged in and shows the login page.
  function handleLogout() {
    logout()
    toast.info('Signed out')
  }

  // 'checking' | 'online' | 'offline' (only used when not in mock mode)
  const [health, setHealth] = useState('checking')

  // Outside mock mode: check now, then every 15 seconds. The cleanup stops the timer
  // (when mock mode is turned on, or the app closes).
  useEffect(() => {
    if (mock) return

    let stopped = false
    async function check() {
      const ok = await checkBackendHealth() // never throws
      if (!stopped) setHealth(ok ? 'online' : 'offline')
    }

    check()
    const timer = setInterval(check, HEALTH_CHECK_INTERVAL_MS)
    return () => {
      stopped = true
      clearInterval(timer)
    }
  }, [mock])

  const status = STATUS_INFO[mock ? 'mock' : health]

  return (
    <aside className="sidebar">
      <h1 className="sidebar-title">ShadowBase</h1>
      <p className="sidebar-subtitle">Schema Migration Sandbox</p>

      <nav className="sidebar-nav" aria-label="Sidebar">
        {links.map((link) => (
          <NavLink
            key={link.path}
            to={link.path}
            className={({ isActive }) => (isActive ? 'nav-link active' : 'nav-link')}
          >
            {link.label}
          </NavLink>
        ))}
      </nav>

      {/* Backend status (bottom of the sidebar). The title gives the full text on hover. */}
      <div className="backend-status" title={`Backend: ${status.label}`}>
        <span className={status.dot} />
        {/* The label is hidden in focus mode (see index.css). */}
        <span className="backend-status-label">Backend: {status.label}</span>
      </div>

      {/* Who is signed in, and Log out */}
      {user && (
        <div className="sidebar-user">
          <span className="sidebar-user-email" title={user.email}>
            {user.email}
          </span>
          <span className={`role-badge ${user.role}`}>{user.role}</span>
          <button className="small-button sidebar-logout" onClick={handleLogout}>
            Log out
          </button>
        </div>
      )}

      {/* Opens the keyboard shortcuts help (same as pressing "?") */}
      <button className="sidebar-shortcuts" onClick={onOpenShortcuts}>
        Shortcuts (?)
      </button>
    </aside>
  )
}

export default Sidebar
