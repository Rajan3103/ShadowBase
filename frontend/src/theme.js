// theme.js — colours used inside JavaScript (charts and inline styles).
// The CSS colours live in :root at the top of index.css. Charts (Recharts) draw SVG and need
// real colour values, so the same theme colours are repeated here. If you change the theme,
// change both places.
// Theme: "Midnight Indigo".
export const THEME = {
  panel: '#131a2e', // tooltip background
  panel2: '#182039', // hover bar behind a chart column
  border: '#26304d', // grid lines
  borderStrong: '#323d61', // tooltip border, separators
  text: '#e6e9f5', // tooltip text
  muted: '#9aa3c0', // axis labels
  accent: '#6366f1', // main line / bars (indigo)
  danger: '#ef4444', // errors, critical bars (red)
  warning: '#f59e0b', // warnings (amber)
}
