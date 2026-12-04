// App.jsx — the main layout: Sidebar on the left, the current page on the right.
// <Routes> decides which page to show based on the URL.
// It also owns:
// - the login gate: nobody logged in → the Login page (and back to the page you wanted after
//   signing in). Admin-only pages are wrapped in <RequireRole roles={['admin']}>.
// - "focus mode": when on, the .app element gets the "focus-mode" class and CSS hides
//   the Sidebar. Esc turns it off.
// - the keyboard shortcuts help: "?" opens it (not while typing). Esc closes the help
//   first; only the next Esc exits focus mode.
// - an ErrorBoundary around the pages, so one crashing page doesn't blank the whole app.
// - "lazy loading": each big page (Editor, Dashboard, ...) is a separate file the browser only
//   downloads when that page is first opened, so the app starts faster.
import { lazy, Suspense, useEffect, useState } from 'react'
import { Routes, Route, Navigate, useLocation } from 'react-router-dom'
import Sidebar from './components/Sidebar.jsx'
import ErrorBoundary from './components/ErrorBoundary.jsx'
import ShortcutsHelp from './components/ShortcutsHelp.jsx'
import RequireRole from './components/RequireRole.jsx'
import { useAuth } from './components/AuthProvider.jsx'
import { HOME_PATH } from './services/auth.js'
// Small pages needed straight away: loaded with the app.
import LoginPage from './pages/LoginPage.jsx'
import NotFoundPage from './pages/NotFoundPage.jsx'
// Big pages: loaded the first time they are opened (see <Suspense> below).
const EditorPage = lazy(() => import('./pages/EditorPage.jsx'))
const SandboxesPage = lazy(() => import('./pages/SandboxesPage.jsx'))
const DataSourcesPage = lazy(() => import('./pages/DataSourcesPage.jsx'))
const DashboardPage = lazy(() => import('./pages/DashboardPage.jsx'))
const SettingsPage = lazy(() => import('./pages/SettingsPage.jsx'))
const UsersPage = lazy(() => import('./pages/UsersPage.jsx'))
const AccountPage = lazy(() => import('./pages/AccountPage.jsx'))

const FOCUS_KEY = 'shadowbase.focusMode'
const ADMIN_ONLY = ['admin']

// Reads the saved focus mode (off if missing or storage is blocked).
function readFocusMode() {
  try {
    return localStorage.getItem(FOCUS_KEY) === 'true'
  } catch {
    return false
  }
}

// true if the user is typing somewhere (a text box, a list, or the Monaco editor),
// so "?" should type a "?" there instead of opening the help.
function isTypingTarget(element) {
  if (!element || typeof element.closest !== 'function') return false
  return Boolean(element.closest('input, textarea, select, [contenteditable="true"], .monaco-editor'))
}

// The app for a logged-in user: Sidebar + pages, focus mode and the shortcuts help.
function MainLayout() {
  const [focusMode, setFocusMode] = useState(readFocusMode)
  const [showHelp, setShowHelp] = useState(false) // keyboard shortcuts dialog open?
  const location = useLocation() // the current address, e.g. { pathname: '/editor' }

  // Remember focus mode whenever it changes.
  useEffect(() => {
    try {
      localStorage.setItem(FOCUS_KEY, String(focusMode))
    } catch {
      // Storage blocked — it just won't be remembered.
    }
  }, [focusMode])

  // Global keys:
  //   "?" (Shift + /) opens the help, unless you are typing.
  //   Esc exits focus mode — but NOT while the help is open (the help closes itself first).
  useEffect(() => {
    function handleKeyDown(event) {
      if (event.key === '?' && !event.ctrlKey && !event.metaKey && !event.altKey) {
        if (!showHelp && !isTypingTarget(event.target)) {
          event.preventDefault()
          setShowHelp(true)
        }
        return
      }
      if (event.key === 'Escape' && focusMode && !showHelp) {
        setFocusMode(false)
      }
    }
    window.addEventListener('keydown', handleKeyDown)
    return () => window.removeEventListener('keydown', handleKeyDown) // clean up
  }, [focusMode, showHelp])

  function toggleFocusMode() {
    setFocusMode((on) => !on)
  }

  return (
    <div className={focusMode ? 'app focus-mode' : 'app'}>
      <Sidebar onOpenShortcuts={() => setShowHelp(true)} />
      <main className="content">
        {/* key = the address: a new page gets a fresh boundary (an old error disappears). */}
        <ErrorBoundary key={location.pathname}>
          {/* While a page's file is downloading, show a short "Loading..." line. */}
          <Suspense fallback={<p className="card-meta page-loading">Loading...</p>}>
          <Routes>
            {/* Visiting "/" (or the old /overview address) opens the SQL Editor */}
            <Route path="/" element={<Navigate to={HOME_PATH} replace />} />
            <Route path="/overview" element={<Navigate to={HOME_PATH} replace />} />

            {/* Pages for every signed-in user (admin and client) */}
            <Route
              path="/editor"
              element={<EditorPage focusMode={focusMode} onToggleFocusMode={toggleFocusMode} />}
            />
            <Route path="/sandboxes" element={<SandboxesPage />} />
            <Route path="/dashboard" element={<DashboardPage />} />

            {/* Admin-only pages: a client sees an "Admins only" message instead */}
            <Route
              path="/datasources"
              element={
                <RequireRole roles={ADMIN_ONLY}>
                  <DataSourcesPage />
                </RequireRole>
              }
            />
            <Route
              path="/users"
              element={
                <RequireRole roles={ADMIN_ONLY}>
                  <UsersPage />
                </RequireRole>
              }
            />
            <Route
              path="/settings"
              element={
                <RequireRole roles={ADMIN_ONLY}>
                  <SettingsPage />
                </RequireRole>
              }
            />

            {/* Every signed-in user: change your own password */}
            <Route path="/account" element={<AccountPage />} />

            {/* Any other address: the 404 page */}
            <Route path="*" element={<NotFoundPage />} />
          </Routes>
          </Suspense>
        </ErrorBoundary>
      </main>

      {showHelp && <ShortcutsHelp onClose={() => setShowHelp(false)} />}
    </div>
  )
}

function App() {
  const { user, signedOut } = useAuth()
  const location = useLocation()

  return (
    <Routes>
      {/* The sign-in page (it sends logged-in users on to the app by itself) */}
      <Route path="/login" element={<LoginPage />} />

      {/* Everything else needs a login. "state.from" remembers where the user wanted to go,
          so they return there after signing in — but not after "Log out" (the next person
          to sign in starts on the home page). */}
      <Route
        path="*"
        element={
          user ? (
            <MainLayout />
          ) : (
            <Navigate to="/login" replace state={signedOut ? null : { from: location.pathname }} />
          )
        }
      />
    </Routes>
  )
}

export default App
