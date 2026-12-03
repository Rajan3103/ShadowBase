// LoginPage.jsx — the sign-in screen, shown when nobody is logged in.
// Two tabs at the top choose the kind of account: Admin or Client. The account's role must
// match the tab (an admin can't sign in on the Client tab, and the other way round).
// After signing in you go back to the page you tried to open, or to the SQL Editor.
// With mock data off, the backend checks the password (POST /api/auth/login); with mock data
// on, it is checked in the browser. The switch at the bottom changes between the two, so you
// are never locked out when the backend is down.
import { useState } from 'react'
import { Navigate, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../components/AuthProvider.jsx'
import { useToast } from '../components/ToastProvider.jsx'
import { DEMO_ACCOUNTS, HOME_PATH, canAccess } from '../services/auth.js'
import { isMockMode, USE_MOCK_KEY } from '../services/api.js'
import { useDocumentTitle } from '../hooks/useDocumentTitle.js'

// Text for each tab.
const TABS = [
  { role: 'admin', label: 'Admin', hint: 'Full access: data sources, settings and user accounts.' },
  { role: 'client', label: 'Client', hint: 'Work pages: SQL Editor, Sandboxes and Dashboard.' },
]

function LoginPage() {
  useDocumentTitle('Sign in')
  const { user, login } = useAuth()
  const toast = useToast()
  const navigate = useNavigate()
  const location = useLocation()

  const [role, setRole] = useState('client') // the chosen tab
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState(null)
  const [isSubmitting, setIsSubmitting] = useState(false)
  const [useMock, setUseMock] = useState(isMockMode) // where the password is checked

  // Where to go after login: the page the user tried to open (App.jsx passes it in
  // "state.from"), if their role may open it; otherwise the SQL Editor.
  function targetFor(signedInRole) {
    const from = location.state?.from
    return from && from !== '/login' && canAccess(signedInRole, from) ? from : HOME_PATH
  }

  // Already logged in (e.g. pressed Back after login): skip this page.
  if (user) return <Navigate to={targetFor(user.role)} replace />

  // Switching tabs clears the old error message.
  function chooseTab(newRole) {
    setRole(newRole)
    setError(null)
  }

  // Switches between the real backend and mock data (the same setting as on Settings).
  function toggleMock() {
    const next = !useMock
    try {
      localStorage.setItem(USE_MOCK_KEY, String(next))
    } catch {
      // storage blocked — the switch only lasts until a refresh
    }
    setUseMock(next)
    setError(null)
  }

  // Fills the form with the demo account for the current tab.
  function fillDemo() {
    const demo = DEMO_ACCOUNTS.find((account) => account.role === role)
    setEmail(demo.email)
    setPassword(demo.password)
    setError(null)
  }

  async function handleSubmit(event) {
    event.preventDefault() // stop the browser from reloading the page
    if (!email.trim() || !password) {
      setError('Enter your email and password.')
      return
    }
    setIsSubmitting(true)
    setError(null)
    try {
      const session = await login(email, password, role)
      toast.success(`Signed in as ${session.email}`)
      navigate(targetFor(session.role), { replace: true })
    } catch (err) {
      setError(err.message)
      setIsSubmitting(false)
    }
  }

  const tab = TABS.find((t) => t.role === role)
  const demo = DEMO_ACCOUNTS.find((account) => account.role === role)

  return (
    <div className="login-screen">
      <div className="login-card">
        <h1 className="login-title">ShadowBase</h1>
        <p className="login-subtitle">Zero-Downtime Schema Migration Sandbox</p>

        {/* ---- Admin / Client tabs ---- */}
        <div className="login-tabs" role="tablist" aria-label="Account type">
          {TABS.map((t) => (
            <button
              key={t.role}
              type="button"
              role="tab"
              aria-selected={role === t.role}
              className={role === t.role ? 'login-tab active' : 'login-tab'}
              onClick={() => chooseTab(t.role)}
            >
              {t.label}
            </button>
          ))}
        </div>
        <p className="login-hint">{tab.hint}</p>

        {/* ---- The form ---- */}
        <form className="login-form" onSubmit={handleSubmit} noValidate>
          <label className="login-field">
            Email
            <input
              type="email"
              className="text-input"
              autoComplete="username"
              value={email}
              onChange={(event) => setEmail(event.target.value)}
            />
          </label>
          <label className="login-field">
            Password
            <input
              type="password"
              className="text-input"
              autoComplete="current-password"
              value={password}
              onChange={(event) => setPassword(event.target.value)}
            />
          </label>

          {error && (
            <p className="login-error" role="alert">
              {error}
            </p>
          )}

          <button type="submit" className="run-button login-submit" disabled={isSubmitting}>
            {isSubmitting ? 'Signing in...' : `Sign in as ${tab.label}`}
          </button>
        </form>

        {/* ---- Demo account help ---- */}
        <div className="login-demo">
          <span>
            Demo {tab.label.toLowerCase()}: <code>{demo.email}</code> / <code>{demo.password}</code>
          </span>
          <button type="button" className="small-button" onClick={fillDemo}>
            Fill in
          </button>
        </div>
        <p className="login-note">
          {useMock
            ? 'Mock data is on: sign-in is checked in this browser (no backend needed).'
            : 'Signing in with the backend (mock data is off).'}{' '}
          <button type="button" className="login-mode-switch" onClick={toggleMock}>
            {useMock ? 'Use the real backend' : 'Switch to mock data'}
          </button>
        </p>
      </div>
    </div>
  )
}

export default LoginPage
