// demoScripts.test.js — the demo scripts must show what the demo guide promises.
// If the risk rules or a script change, these tests fail before a live demo does.
import { describe, it, expect } from 'vitest'
import { DEMO_SCRIPTS, getDemoScript } from '../demoScripts.js'
import { analyzeMigration, analyzeMigrationWithFallback, CRITICAL_RULE } from '../migrationRisk.js'

// The different risk levels found in a demo, e.g. ["high", "low"].
function levelsOf(name) {
  return [...new Set(analyzeMigration(getDemoScript(name).sql).map((f) => f.level))].sort()
}

describe('demo scripts', () => {
  it('lists every .sql file in src/demos, with unique names', () => {
    const files = Object.values(import.meta.glob('../../demos/*.sql', { query: '?raw', import: 'default', eager: true }))
    expect(DEMO_SCRIPTS.map((demo) => demo.sql).sort()).toEqual(files.sort())
    expect(new Set(DEMO_SCRIPTS.map((demo) => demo.name)).size).toBe(DEMO_SCRIPTS.length)
  })

  it.each([
    ['demo_1_setup_sample_shop', []],
    ['demo_2_query_customer_orders', []],
    ['demo_3_safe_add_columns', ['low']],
    ['demo_4_risky_stricter_rules', ['medium']],
    ['demo_5_breaking_remove_email', ['high']],
    ['demo_6_breaking_rename_email', ['high']],
    ['demo_7_fix_rename_safely', ['low']],
    ['demo_8_breaking_merge_profiles', ['high', 'low']],
    ['demo_9_breaking_missing_where', ['high']],
  ])('%s gives risk levels %j', (name, expected) => {
    expect(levelsOf(name)).toEqual(expected)
  })

  it('demo 5 is CRITICAL in mock mode, because the column is heavily queried', async () => {
    const result = await analyzeMigrationWithFallback(getDemoScript('demo_5_breaking_remove_email').sql)
    expect(result.findings.some((f) => f.rule === CRITICAL_RULE)).toBe(true)
  })
})
