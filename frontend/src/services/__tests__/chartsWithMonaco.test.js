// chartsWithMonaco.test.js — guards the fix for "import_decimal.default is not a constructor".
//
// The Dashboard's charts (Recharts) use the library decimal.js-light. Monaco (the SQL editor)
// puts a global AMD loader on the page (window.define with define.amd). In the browser build,
// decimal.js-light's default file is an old UMD file: when it sees that loader it gives itself to
// the loader instead of exporting, so opening the Dashboard after the Editor crashed.
// vite.config.js therefore points "decimal.js-light" at the library's ES-module file
// (decimal.mjs), which never looks at window.define.
//
// (Vitest runs in Node, which already picks the ES-module file by itself, so simply importing
// "decimal.js-light" here would pass even without the fix. That's why the test checks the
// setting in vite.config.js and the two files directly.)
import { describe, it, expect, afterEach } from 'vitest'
import viteConfig from '../../../vite.config.js'

// What Monaco's loader adds to the page.
function pretendMonacoIsLoaded() {
  globalThis.define = Object.assign(() => {}, { amd: {} })
}

afterEach(() => {
  delete globalThis.define
})

describe('charts keep working after Monaco has loaded', () => {
  it('vite.config.js sends "decimal.js-light" to its ES-module file', () => {
    const aliases = viteConfig.resolve?.alias ?? []
    const rule = aliases.find((alias) => alias.find instanceof RegExp && alias.find.test('decimal.js-light'))

    expect(rule, 'the decimal.js-light alias is missing from vite.config.js').toBeDefined()
    expect(rule.replacement).toBe('decimal.js-light/decimal.mjs')
    // Only the bare name is redirected, not deeper paths.
    expect(rule.find.test('decimal.js-light/decimal.js')).toBe(false)
  })

  it('the ES-module file works even with a global AMD loader', async () => {
    pretendMonacoIsLoaded()
    const { default: Decimal } = await import('decimal.js-light/decimal.mjs')

    expect(typeof Decimal).toBe('function')
    expect(new Decimal(0.1).plus(0.2).toNumber()).toBe(0.3) // exact decimal maths, used for chart ticks
  })

  it('the old UMD file breaks with a global AMD loader (why the fix is needed)', async () => {
    pretendMonacoIsLoaded()
    const umd = await import('decimal.js-light/decimal.js?with-amd-loader')

    // It handed itself to define() instead of exporting: nothing usable comes back.
    expect(typeof umd.default).not.toBe('function')
  })
})
