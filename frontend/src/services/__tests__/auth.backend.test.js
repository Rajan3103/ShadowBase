// auth.backend.test.js — signing in with the real backend (mock mode off).
// The backend call (loginRemote in api.js) is replaced by a fake, so no server is needed.
import { describe, it, expect, vi, beforeEach } from 'vitest'

// Keep everything in api.js real except loginRemote.
vi.mock('../api.js', async (importOriginal) => ({
  ...(await importOriginal()),
  loginRemote: vi.fn(),
}))

import { loginRemote, getAuthToken } from '../api.js'
import { login, getSession } from '../auth.js'

// What POST /api/auth/login answers for the demo admin.
function backendAnswer(role = 'ADMIN') {
  return {
    token: 'header.payload.signature',
    tokenType: 'Bearer',
    expiresAt: Date.now() + 8 * 60 * 60 * 1000,
    user: { id: 'user-123', emailId: 'admin@shadowbase.dev', role },
  }
}

beforeEach(() => {
  localStorage.setItem('shadowbase.useMock', 'false') // talk to the "backend"
  loginRemote.mockReset()
})

describe('login with the backend', () => {
  it('saves the token, the user ID and the role', async () => {
    loginRemote.mockResolvedValue(backendAnswer('ADMIN'))

    const session = await login('admin@shadowbase.dev', 'admin123', 'admin')

    expect(loginRemote).toHaveBeenCalledWith('admin@shadowbase.dev', 'admin123')
    expect(session).toMatchObject({ email: 'admin@shadowbase.dev', role: 'admin', source: 'server', userId: 'user-123' })
    expect(getAuthToken()).toBe('header.payload.signature') // api.js will send this
    expect(localStorage.getItem('shadowbase.userId')).toBe('user-123') // whose sandboxes to show
  })

  it('refuses an account used on the wrong tab', async () => {
    loginRemote.mockResolvedValue(backendAnswer('CLIENT'))
    await expect(login('client@shadowbase.dev', 'client123', 'admin')).rejects.toThrow(/client account/)
    expect(getSession()).toBeNull()
  })

  it('turns a 401 into "Wrong email or password."', async () => {
    loginRemote.mockRejectedValue({ response: { status: 401, data: {} } })
    await expect(login('admin@shadowbase.dev', 'nope', 'admin')).rejects.toThrow('Wrong email or password.')
  })

  it('explains when the backend cannot be reached', async () => {
    loginRemote.mockRejectedValue(new Error('Network Error')) // no "response" at all
    await expect(login('admin@shadowbase.dev', 'admin123', 'admin')).rejects.toThrow(/Cannot reach the backend/)
  })

  it('treats an expired token as logged out', () => {
    localStorage.setItem(
      'shadowbase.session',
      JSON.stringify({ email: 'a@b.dev', role: 'admin', source: 'server', token: 't', expiresAt: Date.now() - 1000 }),
    )
    expect(getSession()).toBeNull()
    expect(localStorage.getItem('shadowbase.session')).toBeNull()
  })

  it('does not call the backend in mock mode', async () => {
    localStorage.setItem('shadowbase.useMock', 'true')
    const session = await login('admin@shadowbase.dev', 'admin123', 'admin')
    expect(loginRemote).not.toHaveBeenCalled()
    expect(session.source).toBe('local')
  })
})
