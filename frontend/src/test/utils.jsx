// utils.jsx — helpers shared by the component and page tests.
//
// Most of our components need these around them to work:
//   - a router (they use <Link>, useLocation or useNavigate)
//   - the ToastProvider (they call useToast() to show pop-up messages)
//   - the AuthProvider (they call useAuth() to know who is logged in)
// main.jsx adds these for the real app. In tests we add them with renderWithProviders.
import { render } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import ToastProvider from '../components/ToastProvider.jsx'
import AuthProvider from '../components/AuthProvider.jsx'
import { SESSION_KEY } from '../services/auth.js'

// Pretends a user is already logged in, by saving a session like the login page does.
//   role — "admin" or "client"
export function signInAs(role) {
  const email = role === 'admin' ? 'admin@shadowbase.dev' : 'client@shadowbase.dev'
  localStorage.setItem(
    SESSION_KEY,
    JSON.stringify({ email, role, loggedInAt: new Date().toISOString() }),
  )
}

// Renders "ui" inside a router, the ToastProvider and the AuthProvider.
//   route — the address the test starts at, e.g. "/settings" (default "/").
//   role  — "admin" or "client" to start logged in; leave it out to start logged out.
// MemoryRouter keeps the address in memory instead of the browser's address bar.
// Returns the same things as Testing Library's render (screen queries, unmount, ...).
export function renderWithProviders(ui, { route = '/', role } = {}) {
  if (role) signInAs(role) // must happen before AuthProvider reads the session
  return render(
    <MemoryRouter initialEntries={[route]}>
      <ToastProvider>
        <AuthProvider>{ui}</AuthProvider>
      </ToastProvider>
    </MemoryRouter>,
  )
}
