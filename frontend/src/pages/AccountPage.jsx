// AccountPage.jsx — "My account": shows who you are and lets you change your own password.
// Open to every signed-in user (admin and client). The password is checked by the backend
// (backend login) or in the browser (mock-mode login); see changePassword in services/auth.js.
import { useState } from 'react'
import { useAuth } from '../components/AuthProvider.jsx'
import { useToast } from '../components/ToastProvider.jsx'
import { changePassword } from '../services/auth.js'
import { useDocumentTitle } from '../hooks/useDocumentTitle.js'

function AccountPage() {
  useDocumentTitle('My account')
  const { user } = useAuth()
  const toast = useToast()

  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [repeatPassword, setRepeatPassword] = useState('')
  const [error, setError] = useState(null)
  const [isSaving, setIsSaving] = useState(false)

  async function handleSubmit(event) {
    event.preventDefault()
    setError(null)
    if (newPassword !== repeatPassword) {
      setError('The two new passwords are not the same.')
      return
    }
    setIsSaving(true)
    try {
      await changePassword(currentPassword, newPassword)
      setCurrentPassword('')
      setNewPassword('')
      setRepeatPassword('')
      toast.success('Password changed')
    } catch (err) {
      setError(err.message)
    } finally {
      setIsSaving(false)
    }
  }

  return (
    <div className="account-page">
      <h2>My account</h2>
      <p className="card-meta">
        Signed in as <strong>{user?.email}</strong>{' '}
        <span className={`role-badge ${user?.role}`}>{user?.role}</span>{' '}
        {user?.source === 'server' ? '(checked by the backend)' : '(mock data: account in this browser)'}
      </p>

      <form className="users-form" onSubmit={handleSubmit} noValidate>
        <h3>Change password</h3>
        <div className="account-fields">
          <label className="settings-field">
            Current password
            <input
              type="password"
              className="text-input"
              autoComplete="current-password"
              value={currentPassword}
              onChange={(event) => setCurrentPassword(event.target.value)}
            />
          </label>
          <label className="settings-field">
            New password
            <input
              type="password"
              className="text-input"
              autoComplete="new-password"
              placeholder="at least 6 characters"
              value={newPassword}
              onChange={(event) => setNewPassword(event.target.value)}
            />
          </label>
          <label className="settings-field">
            Repeat new password
            <input
              type="password"
              className="text-input"
              autoComplete="new-password"
              value={repeatPassword}
              onChange={(event) => setRepeatPassword(event.target.value)}
            />
          </label>
        </div>
        {error && (
          <p className="login-error" role="alert">
            {error}
          </p>
        )}
        <button type="submit" className="run-button account-submit" disabled={isSaving}>
          {isSaving ? 'Saving...' : 'Change password'}
        </button>
      </form>
    </div>
  )
}

export default AccountPage
