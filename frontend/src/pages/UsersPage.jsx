// UsersPage.jsx — admins manage who can sign in (admin and client accounts).
// Shows every account with its role and a form to add one. Two modes, like the login:
//   - Mock data off: the real backend accounts (GET / POST / DELETE /api/users), plus
//     "Reset password" (PUT /api/users/{id}/password).
//   - Mock data on: the browser's own accounts (services/auth.js).
// In both modes you can't delete your own account or the last admin. The backend also
// refuses to delete a user who still owns sandboxes (its message is shown).
import { useEffect, useState } from 'react'
import { useAuth } from '../components/AuthProvider.jsx'
import { useToast } from '../components/ToastProvider.jsx'
import { listAccounts, addAccount, deleteAccount } from '../services/auth.js'
import { isMockMode, listUsers, createUser, deleteUser, resetUserPassword, getErrorMessage } from '../services/api.js'
import { useDocumentTitle } from '../hooks/useDocumentTitle.js'

// Backend user { emailId, role: "ADMIN", createdAt } → the shape this page shows.
function fromBackend(backendUser) {
  return {
    id: backendUser.id,
    email: backendUser.emailId,
    role: String(backendUser.role || 'CLIENT').toLowerCase(),
    createdAt: backendUser.createdAt,
  }
}

// The same checks as services/auth.js addAccount, used before calling the backend.
function checkNewAccount(email, password) {
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) return 'Enter a valid email address.'
  if (String(password || '').length < 6) return 'The password needs at least 6 characters.'
  return null
}

// "2026-12-01T10:30:00.000Z" → a short local date, e.g. "1 Dec 2026".
function formatDate(iso) {
  const date = new Date(iso)
  return Number.isNaN(date.getTime())
    ? '—'
    : date.toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' })
}

function UsersPage() {
  useDocumentTitle('Users')
  const { user } = useAuth()
  const toast = useToast()

  // Read once when the page opens: which list we manage.
  const [useBackend] = useState(() => !isMockMode())
  const [accounts, setAccounts] = useState(() => (useBackend ? [] : listAccounts()))
  const [isLoading, setIsLoading] = useState(useBackend)
  const [reloadCount, setReloadCount] = useState(0) // +1 → load the backend list again
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [role, setRole] = useState('client')
  const [error, setError] = useState(null)
  const [isSaving, setIsSaving] = useState(false)

  // Backend mode: load the accounts (again after each add). "cancelled" stops an old answer
  // from changing the page after it closed.
  useEffect(() => {
    if (!useBackend) return
    let cancelled = false
    listUsers()
      .then((users) => {
        if (!cancelled) setAccounts(users.map(fromBackend))
      })
      .catch((err) => {
        if (!cancelled) setError(`Could not load the accounts: ${getErrorMessage(err)}`)
      })
      .finally(() => {
        if (!cancelled) setIsLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [useBackend, reloadCount])

  // Add an account, then reload the list and clear the form.
  async function handleAdd(event) {
    event.preventDefault()
    setIsSaving(true)
    setError(null)
    try {
      let created
      if (useBackend) {
        const cleanEmail = email.trim().toLowerCase()
        const problem = checkNewAccount(cleanEmail, password)
        if (problem) throw new Error(problem)
        // The backend returns the existing user for a known email, so check first.
        if (accounts.some((a) => a.email === cleanEmail)) {
          throw new Error(`An account for ${cleanEmail} already exists.`)
        }
        created = fromBackend(await createUser(cleanEmail, password, role.toUpperCase()))
        setReloadCount((count) => count + 1)
      } else {
        created = await addAccount(email, password, role)
        setAccounts(listAccounts())
      }
      setEmail('')
      setPassword('')
      toast.success(`Added ${created.role} account ${created.email}`)
    } catch (err) {
      setError(err.response ? getErrorMessage(err) : err.message)
    } finally {
      setIsSaving(false)
    }
  }

  // Delete an account after the user confirms.
  async function handleDelete(account) {
    if (!window.confirm(`Delete the account ${account.email}?`)) return
    try {
      if (useBackend) {
        await deleteUser(account.id)
        setReloadCount((count) => count + 1)
      } else {
        deleteAccount(account.email)
        setAccounts(listAccounts())
      }
      toast.success(`Deleted ${account.email}`)
    } catch (err) {
      toast.error(err.response ? getErrorMessage(err) : err.message)
    }
  }

  // Backend accounts: set a new password for someone (e.g. they forgot theirs).
  async function handleResetPassword(account) {
    const newPassword = window.prompt(`New password for ${account.email} (at least 6 characters):`)
    if (newPassword === null) return // Cancel
    if (newPassword.length < 6) {
      toast.error('The password needs at least 6 characters.')
      return
    }
    try {
      await resetUserPassword(account.id, newPassword)
      toast.success(`Password of ${account.email} changed`)
    } catch (err) {
      toast.error(getErrorMessage(err))
    }
  }

  const adminCount = accounts.filter((a) => a.role === 'admin').length

  return (
    <div className="users-page">
      <h2>Users</h2>
      <p className="card-meta">
        Who can sign in to ShadowBase. <strong>Admins</strong> see every page;{' '}
        <strong>clients</strong> see the SQL Editor, Sandboxes and Dashboard.{' '}
        {useBackend
          ? 'These are the backend accounts.'
          : 'Mock data is on: these accounts live in this browser.'}
      </p>
      {isLoading && <p className="card-meta">Loading accounts...</p>}

      {/* ---- The account list ---- */}
      <div className="users-table-wrap">
        <table className="results-table users-table">
          <thead>
            <tr>
              <th>Email</th>
              <th>Role</th>
              <th>Created</th>
              <th>
                <span className="visually-hidden">Actions</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {accounts.map((account) => {
              const isMe = account.email === user?.email
              const isLastAdmin = account.role === 'admin' && adminCount === 1
              return (
                <tr key={account.id || account.email}>
                  <td>
                    {account.email}
                    {isMe && <span className="users-you"> (you)</span>}
                  </td>
                  <td>
                    <span className={`role-badge ${account.role}`}>{account.role}</span>
                  </td>
                  <td>{formatDate(account.createdAt)}</td>
                  <td>
                    <div className="users-actions">
                      {useBackend && (
                        <button
                          className="small-button"
                          onClick={() => handleResetPassword(account)}
                          aria-label={`Reset password of ${account.email}`}
                        >
                          Reset password
                        </button>
                      )}
                      <button
                        className="small-button"
                        onClick={() => handleDelete(account)}
                        disabled={isMe || isLastAdmin}
                        title={isMe ? "You can't delete yourself" : isLastAdmin ? 'The last admin must stay' : ''}
                        aria-label={`Delete ${account.email}`}
                      >
                        Delete
                      </button>
                    </div>
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>

      {/* ---- Add an account ---- */}
      <form className="users-form" onSubmit={handleAdd} noValidate>
        <h3>Add an account</h3>
        <div className="users-form-row">
          <label className="settings-field">
            Email
            <input
              type="email"
              className="text-input"
              value={email}
              onChange={(event) => setEmail(event.target.value)}
              placeholder="name@company.com"
            />
          </label>
          <label className="settings-field">
            Password
            <input
              type="password"
              className="text-input"
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              placeholder="at least 6 characters"
              autoComplete="new-password"
            />
          </label>
          <label className="settings-field">
            Role
            <select className="text-input" value={role} onChange={(event) => setRole(event.target.value)}>
              <option value="client">Client</option>
              <option value="admin">Admin</option>
            </select>
          </label>
          <button type="submit" className="run-button" disabled={isSaving}>
            {isSaving ? 'Adding...' : 'Add account'}
          </button>
        </div>
        {error && (
          <p className="login-error" role="alert">
            {error}
          </p>
        )}
      </form>
    </div>
  )
}

export default UsersPage
