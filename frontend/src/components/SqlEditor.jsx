// SqlEditor.jsx — a small wrapper around the Monaco code editor.
// It only displays the SQL and reports changes; the page that uses it owns the text.
// It also adds the Ctrl+Enter (Cmd+Enter on Mac) shortcut to run the query.
import { useEffect, useRef } from 'react'
import Editor from '@monaco-editor/react'
import { THEME } from '../theme.js'

// Our own Monaco colour theme, so the editor matches the app ("Midnight Indigo").
// It starts from Monaco's dark theme ("vs-dark") and only changes the main colours.
const EDITOR_THEME = 'shadowbase-indigo'
function defineEditorTheme(monaco) {
  monaco.editor.defineTheme(EDITOR_THEME, {
    base: 'vs-dark',
    inherit: true, // keep vs-dark's colours for keywords, strings, comments...
    rules: [{ token: 'keyword', foreground: 'a5b4fc' }], // SQL keywords in light indigo
    colors: {
      'editor.background': THEME.panel,
      'editor.foreground': THEME.text,
      'editorLineNumber.foreground': '#4b5578',
      'editorLineNumber.activeForeground': THEME.text,
      'editor.lineHighlightBackground': THEME.panel2,
      'editor.selectionBackground': '#3730a3',
      'editorCursor.foreground': THEME.accent,
    },
  })
}

// Props:
//   value    — the SQL text to show
//   onChange — called with the new text every time the user types
//   onRun    — (optional) called when the user presses Ctrl+Enter / Cmd+Enter
//   height   — (optional) editor height, e.g. "55vh" (the default) or "75vh"
//   onMount  — (optional) called once with (editor, monaco) when Monaco has loaded,
//              so the page can move the cursor or add decorations (coloured underlines)
function SqlEditor({ value, onChange, onRun, height = '55vh', onMount }) {
  // The shortcut is registered only once (when the editor loads), so we keep the
  // latest onRun in a ref. Otherwise the shortcut would call an old version of it.
  const onRunRef = useRef(onRun)
  // After every render, store the newest onRun in the ref.
  useEffect(() => {
    onRunRef.current = onRun
  })

  // Runs once when Monaco has loaded. "monaco" gives us key codes for the shortcut.
  function handleMount(editor, monaco) {
    // KeyMod.CtrlCmd means Ctrl on Windows/Linux and Cmd on Mac.
    editor.addCommand(monaco.KeyMod.CtrlCmd | monaco.KeyCode.Enter, () => {
      onRunRef.current?.()
    })
    // Hand the editor to the page that uses us (if it asked for it).
    onMount?.(editor, monaco)
  }

  return (
    <Editor
      height={height}
      language="sql"
      theme={EDITOR_THEME}
      // beforeMount runs before the editor is created, so the theme exists in time.
      beforeMount={defineEditorTheme}
      value={value}
      // Monaco can pass "undefined" when the editor is empty, so we send '' instead.
      onChange={(newValue) => onChange(newValue ?? '')}
      onMount={handleMount}
    />
  )
}

export default SqlEditor
