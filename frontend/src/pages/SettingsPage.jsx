// SettingsPage.jsx — lets an admin switch mock mode on/off and choose whose sandboxes to view.
// It also picks where the Dashboard gets its numbers (mock or live from the backend), and the
// "heavily queried" threshold used by the migration risk check and the column usage chart.
// All settings are saved in the browser (localStorage), so they survive a page refresh.
// (New accounts are added on the Users page; signing in selects your own user automatically.)
import { useEffect, useRef, useState } from 'react'
import {
  isMockMode,
  USE_MOCK_KEY,
  USER_ID_KEY,
  listUsers,
  getDemoUser,
  DEMO_USER_ID,
  getErrorMessage,
} from '../services/api.js'
import { METRICS_SOURCE_KEY, getMetricsSource } from '../services/metrics.js'
import { useDocumentTitle } from '../hooks/useDocumentTitle.js'
import { HEAVY_THRESHOLD_KEY, getHeavyThreshold } from '../services/migrationRisk.js'

// Reads the saved user ID ('' if none). localStorage can throw, so we use try/catch.
function loadUserId() {
  try {
    return localStorage.getItem(USER_ID_KEY) ?? ''
  } catch {
    return ''
  }
}

// Saves a value to localStorage, ignoring errors if storage is blocked.
function save(key, value) {
  try {
    localStorage.setItem(key, value)
  } catch {
    // Storage not available — the setting just won't be remembered.
  }
}

function SettingsPage() {
  useDocumentTitle('Settings') // browser tab: "Settings · ShadowBase"
  // Start with the values that were saved before.
  const [useMock, setUseMock] = useState(isMockMode)
  const [userId, setUserId] = useState(loadUserId)
  const [metricsSource, setMetricsSource] = useState(getMetricsSource) // "mock" | "polling"
  // Kept as text while typing; only saved when it is a whole number of 1 or more.
  const [heavyThreshold, setHeavyThreshold] = useState(() => String(getHeavyThreshold()))
  const [thresholdError, setThresholdError] = useState(null)
  const [users, setUsers] = useState([])
  const [userError, setUserError] = useState(null)
  // The "Saved" message: shown for 1.5 seconds after each save.
  const [showSaved, setShowSaved] = useState(false)
  const savedTimerRef = useRef(null)

  // Load available users from backend / mock
  useEffect(() => {
    async function fetchUsers() {
      try {
        const list = await listUsers()
        setUsers(list)
        if (!userId && list.length > 0) {
          const firstId = list[0].id
          setUserId(firstId)
          save(USER_ID_KEY, firstId)
        }
      } catch (err) {
        setUserError(getErrorMessage(err))
      }
    }
    fetchUsers()
  }, [useMock, userId])

  // Show "Saved" for 1.5 seconds. Called from the change handlers (not from an effect), so
  // it doesn't cause an extra render. A new save restarts the 1.5 seconds.
  function markSaved() {
    setShowSaved(true)
    clearTimeout(savedTimerRef.current)
    savedTimerRef.current = setTimeout(() => setShowSaved(false), 1500)
  }

  // Stop the timer if the page closes while "Saved" is showing.
  useEffect(() => () => clearTimeout(savedTimerRef.current), [])

  function handleMockChange(event) {
    const checked = event.target.checked
    setUseMock(checked)
    save(USE_MOCK_KEY, String(checked)) // stored as the text "true" or "false"
    markSaved()
  }

  // The Dashboard reads this setting each time it starts listening for data.
  function handleMetricsSourceChange(event) {
    const value = event.target.value
    setMetricsSource(value)
    save(METRICS_SOURCE_KEY, value)
    markSaved()
  }

  // "Heavily queried threshold": save it only if it is a whole number ≥ 1.
  function handleThresholdChange(event) {
    const text = event.target.value
    setHeavyThreshold(text)
    const number = Number(text)
    if (text.trim() === '' || !Number.isInteger(number) || number < 1) {
      setThresholdError('Enter a whole number of 1 or more.')
      return
    }
    setThresholdError(null)
    save(HEAVY_THRESHOLD_KEY, String(number))
    markSaved()
  }

  function handleUserIdChange(event) {
    const value = event.target.value.trim()
    setUserId(value)
    save(USER_ID_KEY, value)
    markSaved()
  }

  function handleSelectUser(event) {
    const selected = event.target.value
    setUserId(selected)
    save(USER_ID_KEY, selected)
    markSaved()
  }

  async function handleUseDemo() {
    try {
      const demo = await getDemoUser()
      setUserId(demo.id || DEMO_USER_ID)
      save(USER_ID_KEY, demo.id || DEMO_USER_ID)
      markSaved()
    } catch {
      setUserId(DEMO_USER_ID)
      save(USER_ID_KEY, DEMO_USER_ID)
      markSaved()
    }
  }

  return (
    <div className="settings">
      <h2>Settings</h2>

      <label className="settings-checkbox">
        <input type="checkbox" checked={useMock} onChange={handleMockChange} />
        Use mock data (no backend needed)
      </label>

      {/* Where the Dashboard numbers and errors come from */}
      <div className="settings-block">
        <label className="settings-field">
          Dashboard data source
          <select className="text-input" value={metricsSource} onChange={handleMetricsSourceChange}>
            <option value="mock">Mock</option>
            <option value="polling">Live from backend</option>
          </select>
        </label>
        <p className="settings-note">Live mode needs GET /api/metrics on the backend.</p>
      </div>

      {/* When does a column count as "heavily queried"? */}
      <div className="settings-block">
        <label className="settings-field">
          Heavily queried threshold (queries)
          <input
            type="number"
            min="1"
            step="1"
            className="text-input"
            value={heavyThreshold}
            onChange={handleThresholdChange}
          />
        </label>
        {thresholdError ? (
          <p className="field-error">{thresholdError}</p>
        ) : (
          <p className="settings-note">
            Dropping a column used by at least this many recent queries is marked CRITICAL.
          </p>
        )}
      </div>

      {/* Available users dropdown */}
      {users.length > 0 && (
        <label className="settings-field">
          Select Existing User
          <select className="text-input" value={userId} onChange={handleSelectUser}>
            <option value="">-- Choose a user account --</option>
            {users.map((u) => (
              <option key={u.id} value={u.id}>
                {u.emailId} ({u.id.slice(0, 8)}...)
              </option>
            ))}
          </select>
        </label>
      )}

      <label className="settings-field">
        User ID (UUID)
        <input
          type="text"
          className="text-input"
          value={userId}
          onChange={handleUserIdChange}
          placeholder="e.g. 3f2b8c1e-0000-0000-0000-000000000000"
        />
      </label>

      <div style={{ marginTop: '8px', marginBottom: '16px' }}>
        <button type="button" className="small-button" onClick={handleUseDemo}>
          Use Default Demo User
        </button>
      </div>

      <p className="settings-note">To add, delete or reset accounts, use the Users page.</p>

      {userError && <p className="card-error" style={{ marginTop: '12px' }}>{userError}</p>}
      {showSaved && <p className="saved-message">Saved</p>}
    </div>
  )
}

export default SettingsPage
