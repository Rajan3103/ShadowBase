// RequireRole.jsx — guards a page so only some roles can open it.
// Usage in App.jsx:  <RequireRole roles={['admin']}><SettingsPage /></RequireRole>
// - Allowed role: shows the page.
// - Other role (e.g. a client typing /settings): shows an "Admins only" message instead.
// (Logged-out users never get here: App.jsx sends them to the login page first.)
import { Link } from 'react-router-dom'
import { useAuth } from './AuthProvider.jsx'
import { HOME_PATH } from '../services/auth.js'
import { useDocumentTitle } from '../hooks/useDocumentTitle.js'

// The message shown instead of the page.
function NoAccess() {
  useDocumentTitle('No access')
  return (
    <div className="no-access" role="alert">
      <h2>Admins only</h2>
      <p>Your account (client) can't open this page. Ask an admin if you need access.</p>
      <Link to={HOME_PATH} className="small-button">
        Go to SQL Editor
      </Link>
    </div>
  )
}

function RequireRole({ roles, children }) {
  const { user } = useAuth()
  if (!user || !roles.includes(user.role)) return <NoAccess />
  return children
}

export default RequireRole
