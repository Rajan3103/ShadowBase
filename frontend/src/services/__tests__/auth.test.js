// auth.test.js — tests for the login system (services/auth.js).
// setup.js empties localStorage before each test, so every test starts with only the two
// demo accounts and nobody logged in.
import { describe, it, expect } from 'vitest'
import {
  login,
  logout,
  getSession,
  listAccounts,
  addAccount,
  deleteAccount,
  canAccess,
  hashPassword,
} from '../auth.js'

describe('login', () => {
  it('signs in the demo admin on the Admin tab and saves the session', async () => {
    const session = await login('admin@shadowbase.dev', 'admin123', 'admin')
    expect(session).toMatchObject({ email: 'admin@shadowbase.dev', role: 'admin' })
    expect(getSession()).toMatchObject({ email: 'admin@shadowbase.dev', role: 'admin' })
  })

  it('ignores spaces and upper case in the email', async () => {
    const session = await login('  Client@ShadowBase.dev ', 'client123', 'client')
    expect(session.role).toBe('client')
  })

  it('rejects a wrong password with the same message as an unknown email', async () => {
    await expect(login('admin@shadowbase.dev', 'nope', 'admin')).rejects.toThrow('Wrong email or password.')
    await expect(login('nobody@x.dev', 'admin123', 'admin')).rejects.toThrow('Wrong email or password.')
    expect(getSession()).toBeNull()
  })

  it('rejects an account used on the wrong tab', async () => {
    await expect(login('client@shadowbase.dev', 'client123', 'admin')).rejects.toThrow(/client account/)
    await expect(login('admin@shadowbase.dev', 'admin123', 'client')).rejects.toThrow(/admin account/)
  })

  it('logout forgets the session', async () => {
    await login('admin@shadowbase.dev', 'admin123', 'admin')
    logout()
    expect(getSession()).toBeNull()
  })

  it('treats a broken saved session as logged out', () => {
    localStorage.setItem('shadowbase.session', '{broken')
    expect(getSession()).toBeNull()
  })
})

describe('accounts', () => {
  it('starts with the two demo accounts', () => {
    expect(listAccounts().map((a) => `${a.email}:${a.role}`)).toEqual([
      'admin@shadowbase.dev:admin',
      'client@shadowbase.dev:client',
    ])
  })

  it('adds an account that can then sign in, and never stores the plain password', async () => {
    await addAccount('new@company.com', 'secret99', 'client')
    expect(listAccounts().some((a) => a.email === 'new@company.com')).toBe(true)
    expect(localStorage.getItem('shadowbase.accounts')).not.toContain('secret99')
    await expect(login('new@company.com', 'secret99', 'client')).resolves.toMatchObject({ role: 'client' })
  })

  it('checks the new account details', async () => {
    await expect(addAccount('not-an-email', 'secret99', 'client')).rejects.toThrow(/valid email/)
    await expect(addAccount('a@b.com', '123', 'client')).rejects.toThrow(/6 characters/)
    await expect(addAccount('a@b.com', 'secret99', 'boss')).rejects.toThrow(/role/)
    await expect(addAccount('admin@shadowbase.dev', 'secret99', 'admin')).rejects.toThrow(/already exists/)
  })

  it('deletes an account, but never the last admin', async () => {
    deleteAccount('client@shadowbase.dev')
    expect(listAccounts().map((a) => a.email)).toEqual(['admin@shadowbase.dev'])
    expect(() => deleteAccount('admin@shadowbase.dev')).toThrow(/last admin/)
  })

  it('hashes passwords with SHA-256', async () => {
    expect(await hashPassword('admin123')).toBe(
      '240be518fabd2724ddb6f04eeb1da5967448d7e831c08c8fa822809f74c720a9',
    )
  })
})

describe('canAccess', () => {
  it('lets clients open only the work pages', () => {
    for (const path of ['/editor', '/sandboxes', '/dashboard']) expect(canAccess('client', path)).toBe(true)
    for (const path of ['/datasources', '/users', '/settings']) expect(canAccess('client', path)).toBe(false)
  })

  it('lets admins open every page', () => {
    for (const path of ['/editor', '/datasources', '/users', '/settings']) expect(canAccess('admin', path)).toBe(true)
  })
})
