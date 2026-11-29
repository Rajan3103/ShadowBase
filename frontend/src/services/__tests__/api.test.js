// api.test.js — tests for the API service in mock mode (no backend needed).
// setup.js turns mock mode on before each test. Mock functions wait about 400–500 ms
// to feel like a real network, so these tests take a few seconds in total.
import { describe, it, expect } from 'vitest'
import { createSandbox, listSandboxes, runQuery, getErrorMessage } from '../api.js'

describe('api (mock mode)', () => {
  it('lists a sandbox after it is created', async () => {
    const userId = 'test-user-1'
    const created = await createSandbox('my-test-sandbox', userId)

    const list = await listSandboxes(userId)
    expect(list.map((sandbox) => sandbox.id)).toContain(created.id)
    expect(list.find((sandbox) => sandbox.id === created.id).name).toBe('my-test-sandbox')
  })

  it('returns columns and rows for a SELECT', async () => {
    const result = await runQuery('SELECT * FROM customers;')
    expect(Array.isArray(result.columns)).toBe(true)
    expect(Array.isArray(result.rows)).toBe(true)
    expect(result.columns.length).toBeGreaterThan(0)
    expect(result.rows.length).toBeGreaterThan(0)
  })
})

describe('getErrorMessage', () => {
  it("prefers the backend's message from the response body", () => {
    const error = { message: 'Request failed with status code 400', response: { data: { message: 'Bad SQL' } } }
    expect(getErrorMessage(error)).toBe('Bad SQL')
  })

  it("falls back to the error's own message", () => {
    expect(getErrorMessage(new Error('Network Error'))).toBe('Network Error')
  })
})
