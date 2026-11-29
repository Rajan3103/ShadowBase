// setup.js — runs before EVERY test file (see "setupFiles" in vite.config.js).
// It prepares the fake browser (jsdom) so our components behave the same in every test:
//   1. adds extra "expect" checks like toBeInTheDocument()
//   2. resets localStorage and turns mock mode on before each test
//   3. cleans up the rendered components and the fake timers after each test
//   4. fills in browser features jsdom doesn't have (matchMedia, clipboard)
//   5. replaces Monaco and Recharts' ResponsiveContainer with simple test versions
import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { createElement, cloneElement, isValidElement, useEffect } from 'react'
import { afterEach, beforeEach, vi } from 'vitest'

// ---------- 2 + 3: start every test from the same clean state ----------

beforeEach(() => {
  localStorage.clear() // forget anything a previous test saved
  localStorage.setItem('shadowbase.useMock', 'true') // use fake data, no backend needed
})

afterEach(() => {
  cleanup() // remove whatever the test rendered
  vi.useRealTimers() // if a test switched to fake timers, switch back
})

// ---------- 4: browser features jsdom is missing ----------

// window.matchMedia answers CSS media queries ("is the screen narrow?"). jsdom doesn't have
// it, so we add a version that always says "no match".
if (!window.matchMedia) {
  window.matchMedia = (query) => ({
    matches: false,
    media: query,
    onchange: null,
    addListener: () => {}, // old API
    removeListener: () => {}, // old API
    addEventListener: () => {},
    removeEventListener: () => {},
    dispatchEvent: () => false,
  })
}

// navigator.clipboard.writeText is used by the Copy buttons. Here it does nothing but
// succeed. (Note: userEvent.setup() puts in its own clipboard stub while a test runs.)
Object.defineProperty(navigator, 'clipboard', {
  value: { writeText: vi.fn(() => Promise.resolve()) },
  configurable: true,
})

// ---------- 5a: a fake Monaco editor ----------
// The real Monaco editor loads lots of code from the internet and needs a real browser.
// In tests it becomes a plain <textarea data-testid="monaco">:
//   - typing in it calls onChange(value), like Monaco does
//   - on mount it calls onMount(fakeEditor, fakeMonaco) once
vi.mock('@monaco-editor/react', () => {
  // The few editor functions our code may call. They don't do anything real.
  function makeFakeEditor() {
    let text = ''
    return {
      getValue: () => text,
      setValue: (value) => {
        text = value
      },
      revealLineInCenter: () => {},
      setPosition: () => {},
      focus: () => {},
      deltaDecorations: () => [],
      getModel: () => ({ getLineCount: () => 1 }),
      addCommand: () => {}, // SqlEditor registers Ctrl+Enter with this
    }
  }
  // SqlEditor reads monaco.KeyMod / monaco.KeyCode to build the Ctrl+Enter shortcut.
  const fakeMonaco = { KeyMod: { CtrlCmd: 2048 }, KeyCode: { Enter: 3 } }

  function FakeEditor({ value, onChange, onMount }) {
    // Call onMount once, after the first render (like Monaco does when it has loaded).
    useEffect(() => {
      onMount?.(makeFakeEditor(), fakeMonaco)
      // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [])
    return createElement('textarea', {
      'data-testid': 'monaco',
      value: value ?? '',
      onChange: (event) => onChange?.(event.target.value),
    })
  }

  return { default: FakeEditor, Editor: FakeEditor }
})

// ---------- 5b: Recharts' ResponsiveContainer ----------
// ResponsiveContainer measures its parent's size, but jsdom has no layout (every size is 0),
// so charts would draw nothing. Our version gives the chart a fixed 800 × 400 size instead.
// Everything else in Recharts stays real.
vi.mock('recharts', async (importOriginal) => {
  const actual = await importOriginal()
  function FixedSizeContainer({ children }) {
    const chart = isValidElement(children)
      ? cloneElement(children, { width: 800, height: 400 })
      : children
    return createElement('div', { style: { width: 800, height: 400 } }, chart)
  }
  return { ...actual, ResponsiveContainer: FixedSizeContainer }
})
