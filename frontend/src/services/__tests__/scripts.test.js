// scripts.test.js — tests for saving migration scripts in localStorage.
// setup.js empties localStorage before each test, so every test starts with no scripts.
import { describe, it, expect, vi } from 'vitest'
import { listScripts, saveScript, getScript, deleteScript } from '../scripts.js'

describe('scripts', () => {
  it('saves a script and reads it back by name', () => {
    saveScript('add-phone', 'ALTER TABLE customers ADD COLUMN phone TEXT;')
    expect(getScript('add-phone')).toMatchObject({
      name: 'add-phone',
      sql: 'ALTER TABLE customers ADD COLUMN phone TEXT;',
    })
  })

  it('overwrites a script saved again with the same name', () => {
    saveScript('demo', 'SELECT 1;')
    saveScript('demo', 'SELECT 2;')
    const all = listScripts()
    expect(all).toHaveLength(1) // still one entry
    expect(all[0].sql).toBe('SELECT 2;')
  })

  it('lists the newest script first', () => {
    // Fake timers let us choose the clock, so the two saves get different times.
    vi.useFakeTimers()
    vi.setSystemTime(new Date('2026-01-01T10:00:00Z'))
    saveScript('older', 'SELECT 1;')
    vi.setSystemTime(new Date('2026-01-01T11:00:00Z'))
    saveScript('newer', 'SELECT 2;')

    expect(listScripts().map((script) => script.name)).toEqual(['newer', 'older'])
  })

  it('deletes a script', () => {
    saveScript('temp', 'SELECT 1;')
    deleteScript('temp')
    expect(getScript('temp')).toBeNull()
    expect(listScripts()).toEqual([])
  })

  it('returns [] instead of crashing when the saved data is not valid JSON', () => {
    localStorage.setItem('shadowbase.savedScripts', '{this is not json')
    expect(() => listScripts()).not.toThrow()
    expect(listScripts()).toEqual([])
  })
})
