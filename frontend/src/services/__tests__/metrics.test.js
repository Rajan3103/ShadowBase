// metrics.test.js — tests for the live metrics and errors (mock source).
// The mock source uses timers (setInterval / setTimeout). Fake timers let a test jump
// forward in time instantly with vi.advanceTimersByTime(ms) instead of really waiting.
// setup.js switches back to real timers after each test.
import { describe, it, expect, vi, beforeEach } from 'vitest'
import { subscribeToMetrics, subscribeToErrors } from '../metrics.js'

beforeEach(() => {
  vi.useFakeTimers()
  // No "shadowbase.metricsSource" is saved (setup.js clears storage), so the source is "mock".
})

describe('subscribeToMetrics (mock)', () => {
  it('sends an update with the expected fields every 2 seconds', () => {
    const onUpdate = vi.fn() // a fake function that remembers how it was called
    const unsubscribe = subscribeToMetrics(onUpdate)

    vi.advanceTimersByTime(2000)
    expect(onUpdate).toHaveBeenCalledTimes(1)

    const update = onUpdate.mock.calls[0][0] // the first argument of the first call
    expect(update).toMatchObject({ source: 'mock' })
    expect(typeof update.replayed).toBe('number')
    expect(typeof update.failed).toBe('number')
    expect(typeof update.errorRate).toBe('number')
    expect(typeof update.ts).toBe('number')

    unsubscribe()
  })

  it('keeps errorRate between 0 and 100', () => {
    const onUpdate = vi.fn()
    const unsubscribe = subscribeToMetrics(onUpdate)

    vi.advanceTimersByTime(2000 * 20) // 20 updates
    expect(onUpdate).toHaveBeenCalledTimes(20)
    for (const [update] of onUpdate.mock.calls) {
      expect(update.errorRate).toBeGreaterThanOrEqual(0)
      expect(update.errorRate).toBeLessThanOrEqual(100)
    }

    unsubscribe()
  })

  it('stops sending updates after unsubscribe', () => {
    const onUpdate = vi.fn()
    const unsubscribe = subscribeToMetrics(onUpdate)

    vi.advanceTimersByTime(2000)
    unsubscribe()
    vi.advanceTimersByTime(10000) // time passes, but nothing more should arrive

    expect(onUpdate).toHaveBeenCalledTimes(1)
  })
})

describe('subscribeToErrors (mock)', () => {
  it('sends errors with id, ts, operation and message', () => {
    const onError = vi.fn()
    const unsubscribe = subscribeToErrors(onError)

    // A mock error arrives every 3–6 seconds, so 6 seconds always gives at least one.
    vi.advanceTimersByTime(6000)
    expect(onError).toHaveBeenCalled()

    for (const [error] of onError.mock.calls) {
      expect(error.id).toBeDefined()
      expect(typeof error.ts).toBe('number')
      expect(['INSERT', 'UPDATE', 'DELETE']).toContain(error.operation)
      expect(typeof error.message).toBe('string')
    }

    unsubscribe()
  })

  it('stops sending errors after unsubscribe', () => {
    const onError = vi.fn()
    const unsubscribe = subscribeToErrors(onError)

    vi.advanceTimersByTime(6000)
    const countBefore = onError.mock.calls.length
    unsubscribe()
    vi.advanceTimersByTime(60000)

    expect(onError).toHaveBeenCalledTimes(countBefore)
  })
})
