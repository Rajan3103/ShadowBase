// metrics.websocket.test.js — live dashboard data over the WebSocket, and the switch to
// polling when the socket is lost.
// jsdom has no real server, so we put a fake WebSocket class on window: the test decides what
// the "backend" sends and when the connection drops.
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'

// The polling fallback asks api.js for metrics; give it fixed answers.
vi.mock('../api.js', async (importOriginal) => ({
  ...(await importOriginal()),
  getMetrics: vi.fn(async () => ({ replayed: 7, failed: 0, errorRate: 0, lastUpdatedTs: 1000 })),
  getRecentErrors: vi.fn(async () => []),
}))

import { subscribeToMetrics, subscribeToErrors } from '../metrics.js'

// A pretend WebSocket that remembers every instance, so the test can talk through it.
class FakeWebSocket {
  static instances = []
  constructor(url) {
    this.url = url
    this.closed = false
    FakeWebSocket.instances.push(this)
  }
  close() {
    this.closed = true
  }
  // Helpers for the test: the "backend" sends a message / drops the connection.
  receive(type, data) {
    this.onmessage?.({ data: JSON.stringify({ type, data }) })
  }
  drop() {
    this.onclose?.()
  }
}

const originalWebSocket = globalThis.WebSocket

beforeEach(() => {
  FakeWebSocket.instances = []
  globalThis.WebSocket = FakeWebSocket
  localStorage.setItem('shadowbase.metricsSource', 'polling') // "Live from backend"
  localStorage.setItem('shadowbase.session', JSON.stringify({ email: 'a@b.dev', role: 'admin', source: 'server', token: 'tok 123' }))
})

afterEach(() => {
  globalThis.WebSocket = originalWebSocket
})

describe('live metrics over WebSocket', () => {
  it('connects to /ws/metrics with the login token and passes pushed metrics on', () => {
    const onUpdate = vi.fn()
    const unsubscribe = subscribeToMetrics(onUpdate)

    const socket = FakeWebSocket.instances[0]
    expect(socket.url).toMatch(/^ws:\/\/[^/]+\/ws\/metrics\?token=tok%20123$/)

    socket.receive('metrics', { replayed: 120, failed: 3, errorRate: 2.5, lastUpdatedTs: 5000 })
    expect(onUpdate).toHaveBeenCalledWith(
      expect.objectContaining({ replayed: 120, failed: 3, errorRate: 2.5, ts: 5000, source: 'websocket' }),
    )

    unsubscribe()
    expect(socket.closed).toBe(true)
  })

  it('switches to polling when the socket drops', async () => {
    const onUpdate = vi.fn()
    const unsubscribe = subscribeToMetrics(onUpdate)

    FakeWebSocket.instances[0].drop()
    // Polling asks straight away; wait for that answer.
    await vi.waitFor(() => expect(onUpdate).toHaveBeenCalledWith(expect.objectContaining({ replayed: 7, source: 'polling' })))

    unsubscribe()
  })

  it('uses polling straight away when there is no login token', async () => {
    localStorage.removeItem('shadowbase.session')
    const onUpdate = vi.fn()
    const unsubscribe = subscribeToMetrics(onUpdate)

    expect(FakeWebSocket.instances).toHaveLength(0)
    await vi.waitFor(() => expect(onUpdate).toHaveBeenCalledWith(expect.objectContaining({ source: 'polling' })))
    unsubscribe()
  })

  it('passes each pushed error on once', () => {
    const onError = vi.fn()
    const unsubscribe = subscribeToErrors(onError)
    const socket = FakeWebSocket.instances[0]

    const error = { id: 'e1', ts: 1000, table: 'customers', operation: 'INSERT', sqlState: '42703', message: 'boom' }
    socket.receive('error', error)
    socket.receive('error', error) // same id again: ignored
    socket.receive('metrics', { replayed: 1 }) // not an error: ignored here

    expect(onError).toHaveBeenCalledTimes(1)
    expect(onError).toHaveBeenCalledWith(expect.objectContaining({ id: 'e1', message: 'boom', source: 'websocket' }))
    unsubscribe()
  })
})
