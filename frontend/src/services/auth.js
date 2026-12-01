// auth.js — the login system (accounts, sessions and who may open which page).
//
// IMPORTANT: this login lives only in the browser. The backend has no login endpoint and
// no roles yet, so this keeps the two kinds of users apart in the UI, but it is NOT real
// security: anyone can edit localStorage. When the backend gets a login API
// (e.g. POST /api/auth/login returning a token), replace login() below with a call to it.
//
// Two roles:
//   "admin"  — every page, plus Data Sources, Settings and Users (manage login accounts)
//   "client" — the work pages: SQL Editor, Sandboxes, Dashboard
//
// Saved in localStorage (always inside try/catch, because storage can be blocked):
//   shadowbase.accounts — [{ email, role, passwordHash, createdAt }]
//   shadowbase.session  — { email, role, loggedInAt } of the logged-in user (no password)
// Passwords are never saved as plain text: we save their SHA-256 "hash" (a fingerprint).

export const ACCOUNTS_KEY = 'shadowbase.accounts'
export const SESSION_KEY = 'shadowbase.session'
export const ROLES = ['admin', 'client']

// The two accounts that exist before anyone adds more (shown on the login page).
//   admin@shadowbase.dev / admin123    client@shadowbase.dev / client123
export const DEMO_ACCOUNTS = [
  { email: 'admin@shadowbase.dev', password: 'admin123', role: 'admin' },
  { email: 'client@shadowbase.dev', password: 'client123', role: 'client' },
]
const DEFAULT_ACCOUNTS = [
  {
    email: 'admin@shadowbase.dev',
    role: 'admin',
    passwordHash: '240be518fabd2724ddb6f04eeb1da5967448d7e831c08c8fa822809f74c720a9', // admin123
    createdAt: '2026-01-01T00:00:00.000Z',
  },
  {
    email: 'client@shadowbase.dev',
    role: 'client',
    passwordHash: '186474c1f2c2f735a54c2cf82ee8e87f2a5cd30940e280029363fecedfc5328c', // client123
    createdAt: '2026-01-01T00:00:00.000Z',
  },
]

// ---------- Who may open which page ----------

// The pages and the roles allowed on each. The Sidebar and the route guard both use this.
export const PAGES = [
  { path: '/editor', label: 'SQL Editor', roles: ['admin', 'client'] },
  { path: '/sandboxes', label: 'Sandboxes', roles: ['admin', 'client'] },
  { path: '/dashboard', label: 'Dashboard', roles: ['admin', 'client'] },
  { path: '/datasources', label: 'Data Sources', roles: ['admin'] },
  { path: '/users', label: 'Users', roles: ['admin'] },
  { path: '/settings', label: 'Settings', roles: ['admin'] },
]

// true if a user with this role may open this path. Unknown paths are allowed (they show 404).
export function canAccess(role, path) {
  const page = PAGES.find((p) => path === p.path || path.startsWith(`${p.path}/`))
  return page ? page.roles.includes(role) : true
}

// The first page to show after login.
export const HOME_PATH = '/editor'

// ---------- Small helpers ----------

// Emails are compared without spaces and without caring about upper/lower case.
function normalizeEmail(email) {
  return String(email || '').trim().toLowerCase()
}

// Turns a password into its SHA-256 hash (64 hex characters). crypto.subtle is built into
// browsers (on http://localhost and https pages).
export async function hashPassword(password) {
  const bytes = new TextEncoder().encode(String(password))
  const digest = await crypto.subtle.digest('SHA-256', bytes)
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, '0')).join('')
}

// ---------- Accounts ----------

// All accounts. If none were saved yet (or the data is broken), the two demo accounts.
function readAccounts() {
  try {
    const parsed = JSON.parse(localStorage.getItem(ACCOUNTS_KEY) || 'null')
    if (Array.isArray(parsed) && parsed.length > 0) {
      return parsed.filter((a) => a && typeof a.email === 'string' && ROLES.includes(a.role))
    }
  } catch {
    // broken JSON or storage blocked — fall back to the demo accounts
  }
  return DEFAULT_ACCOUNTS.map((a) => ({ ...a }))
}

function writeAccounts(accounts) {
  try {
    localStorage.setItem(ACCOUNTS_KEY, JSON.stringify(accounts))
    return true
  } catch {
    return false
  }
}

// The accounts without their password hashes (safe to show on screen), oldest first.
export function listAccounts() {
  return readAccounts().map(({ email, role, createdAt }) => ({ email, role, createdAt }))
}

// Adds a new account. Throws an Error with a readable message if something is wrong.
export async function addAccount(email, password, role) {
  const cleanEmail = normalizeEmail(email)
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(cleanEmail)) throw new Error('Enter a valid email address.')
  if (String(password || '').length < 6) throw new Error('The password needs at least 6 characters.')
  if (!ROLES.includes(role)) throw new Error('Choose a role: admin or client.')

  const accounts = readAccounts()
  if (accounts.some((a) => a.email === cleanEmail)) {
    throw new Error(`An account for ${cleanEmail} already exists.`)
  }
  const account = {
    email: cleanEmail,
    role,
    passwordHash: await hashPassword(password),
    createdAt: new Date().toISOString(),
  }
  if (!writeAccounts([...accounts, account])) throw new Error('Could not save (browser storage is blocked).')
  return { email: account.email, role: account.role, createdAt: account.createdAt }
}

// Deletes an account. The last admin can't be deleted (nobody could manage accounts then).
export function deleteAccount(email) {
  const cleanEmail = normalizeEmail(email)
  const accounts = readAccounts()
  const target = accounts.find((a) => a.email === cleanEmail)
  if (!target) throw new Error(`No account for ${cleanEmail}.`)
  const admins = accounts.filter((a) => a.role === 'admin')
  if (target.role === 'admin' && admins.length === 1) {
    throw new Error('You cannot delete the last admin account.')
  }
  if (!writeAccounts(accounts.filter((a) => a.email !== cleanEmail))) {
    throw new Error('Could not save (browser storage is blocked).')
  }
}

// ---------- Session (who is logged in) ----------

// The logged-in user { email, role, loggedInAt }, or null.
export function getSession() {
  try {
    const session = JSON.parse(localStorage.getItem(SESSION_KEY) || 'null')
    if (session && typeof session.email === 'string' && ROLES.includes(session.role)) return session
  } catch {
    // broken data — treat as logged out
  }
  return null
}

// Checks the email, password and chosen role. On success saves and returns the session.
// "role" is the tab chosen on the login page: an admin must use "Admin", a client "Client".
export async function login(email, password, role) {
  const cleanEmail = normalizeEmail(email)
  const account = readAccounts().find((a) => a.email === cleanEmail)
  // Same message for "no such email" and "wrong password", so it doesn't reveal which emails exist.
  if (!account || account.passwordHash !== (await hashPassword(password))) {
    throw new Error('Wrong email or password.')
  }
  if (account.role !== role) {
    throw new Error(
      account.role === 'admin'
        ? 'This is an admin account. Use the Admin tab to sign in.'
        : 'This is a client account. Use the Client tab to sign in.',
    )
  }
  const session = { email: account.email, role: account.role, loggedInAt: new Date().toISOString() }
  try {
    localStorage.setItem(SESSION_KEY, JSON.stringify(session))
  } catch {
    // storage blocked — you stay logged in until the page is refreshed
  }
  return session
}

// Logs out: forgets the session.
export function logout() {
  try {
    localStorage.removeItem(SESSION_KEY)
  } catch {
    // storage blocked — nothing to remove
  }
}
