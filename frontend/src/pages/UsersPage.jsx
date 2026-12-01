// UsersPage.jsx — admins manage who can sign in (admin and client accounts).
// Shows every account with its role, a form to add one, and a Delete button per account.
// You can't delete your own account or the last admin (services/auth.js checks that too).
// These are the frontend login accounts (see services/auth.js). The backend's user records
// (used to own sandboxes) are still managed on the Settings page.
import { useState } from 'react'
import { useAuth } from '../components/AuthProvider.jsx'
import { useToast } from '../components/ToastProvider.jsx'
import { listAccounts, addAccount, deleteAccount } from '../services/auth.js'
import { useDocumentTitle } from '../hooks/useDocumentTitle.js'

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

  const [accounts, setAccounts] = useState(listAccounts)
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [role, setRole] = useState('client')
  const [error, setError] = useState(null)
  const [isSaving, setIsSaving] = useState(false)

  // Add an account, then reload the list and clear the form.
  async function handleAdd(event) {
    event.preventDefault()
    setIsSaving(true)
    setError(null)
    try {
      const created = await addAccount(email, password, role)
      setAccounts(listAccounts())
      setEmail('')
      setPassword('')
      toast.success(`Added ${created.role} account ${created.email}`)
    } catch (err) {
      setError(err.message)
    } finally {
      setIsSaving(false)
    }
  }

  // Delete an account after the user confirms.
  function handleDelete(account) {
    if (!window.confirm(`Delete the account ${account.email}?`)) return
    try {
      deleteAccount(account.email)
      setAccounts(listAccounts())
      toast.success(`Deleted ${account.email}`)
    } catch (err) {
      toast.error(err.message)
    }
  }

  const adminCount = accounts.filter((a) => a.role === 'admin').length

  return (
    <div className="users-page">
      <h2>Users</h2>
      <p className="card-meta">
        Who can sign in to ShadowBase. <strong>Admins</strong> see every page;{' '}
        <strong>clients</strong> see the SQL Editor, Sandboxes and Dashboard.
      </p>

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
                <tr key={account.email}>
                  <td>
                    {account.email}
                    {isMe && <span className="users-you"> (you)</span>}
                  </td>
                  <td>
                    <span className={`role-badge ${account.role}`}>{account.role}</span>
                  </td>
                  <td>{formatDate(account.createdAt)}</td>
                  <td>
                    <button
                      className="small-button"
                      onClick={() => handleDelete(account)}
                      disabled={isMe || isLastAdmin}
                      title={isMe ? "You can't delete yourself" : isLastAdmin ? 'The last admin must stay' : ''}
                      aria-label={`Delete ${account.email}`}
                    >
                      Delete
                    </button>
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
