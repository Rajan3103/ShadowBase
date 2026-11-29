// migrationRisk.test.js — tests for the local migration risk check.
// analyzeMigration(sql) returns a list of findings: { level, rule, message, line, ... }.
// We give it small SQL scripts and check which findings come back.
import { describe, it, expect } from 'vitest'
import { analyzeMigration, analyzeMigrationWithFallback, countByLevel } from '../migrationRisk.js'

// Small helper: the list of levels, e.g. ["high", "low"].
const levels = (findings) => findings.map((finding) => finding.level)

describe('analyzeMigration', () => {
  it('flags DROP TABLE as high risk', () => {
    const findings = analyzeMigration('DROP TABLE customers;')
    expect(levels(findings)).toContain('high')
    expect(findings[0].rule).toBe('DROP_TABLE')
  })

  it('flags ALTER TABLE ... DROP COLUMN as high risk', () => {
    const findings = analyzeMigration('ALTER TABLE customers DROP COLUMN email;')
    expect(levels(findings)).toContain('high')
    expect(findings[0]).toMatchObject({ rule: 'DROP_COLUMN', table: 'customers', column: 'email' })
  })

  it('treats ADD COLUMN (nullable) as low risk only', () => {
    const findings = analyzeMigration('ALTER TABLE customers ADD COLUMN nickname VARCHAR(50);')
    expect(levels(findings)).not.toContain('high')
    // Every finding that is there must be "low".
    for (const finding of findings) expect(finding.level).toBe('low')
  })

  it('flags UPDATE without WHERE as high, but not with a WHERE', () => {
    expect(levels(analyzeMigration("UPDATE customers SET city = 'X';"))).toContain('high')
    expect(levels(analyzeMigration("UPDATE customers SET city = 'X' WHERE id = 1;"))).not.toContain(
      'high',
    )
  })

  it('ignores SQL comments', () => {
    expect(analyzeMigration('-- DROP TABLE x')).toEqual([])
    expect(analyzeMigration('/* DROP TABLE x; */')).toEqual([])
    // A comment that spans several lines.
    expect(analyzeMigration('/*\n DROP TABLE x;\n*/')).toEqual([])
  })

  it('reports the line where the statement starts', () => {
    const sql = [
      'ALTER TABLE customers ADD COLUMN nickname VARCHAR(50);', // line 1
      "UPDATE customers SET city = 'X' WHERE id = 1;", // line 2
      'DROP TABLE orders;', // line 3
    ].join('\n')

    const drop = analyzeMigration(sql).find((finding) => finding.rule === 'DROP_TABLE')
    expect(drop).toBeDefined()
    expect(drop.line).toBe(3)
  })

  it('returns an empty list for empty or whitespace-only input', () => {
    expect(analyzeMigration('')).toEqual([])
    expect(analyzeMigration('   \n\t  ')).toEqual([])
  })
})

describe('analyzeMigrationWithFallback (mock mode)', () => {
  // setup.js turns mock mode on before each test, so no server is asked.
  it('uses the local check and its summary matches the findings', async () => {
    const sql = 'DROP TABLE customers;\nALTER TABLE orders ADD COLUMN note TEXT;'
    const result = await analyzeMigrationWithFallback(sql)

    expect(result.source).toBe('local')

    // The summary counts must be the same as counting the findings ourselves.
    const counts = countByLevel(result.findings)
    expect(result.summary).toMatchObject({
      high: counts.high,
      medium: counts.medium,
      low: counts.low,
      total: result.findings.length,
      hasBreakingRisks: counts.high > 0,
    })
    expect(result.summary.high).toBeGreaterThan(0)
  })
})
