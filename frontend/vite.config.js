// vite.config.js — settings for the Vite dev server and build.
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  resolve: {
    alias: [
      // Fix for "import_decimal.default is not a constructor" on the Dashboard.
      // Recharts (the charts) uses the small library decimal.js-light. Its default browser file
      // is an old "UMD" file: if the page already has a global AMD loader (window.define.amd),
      // it hands the library to that loader instead of exporting it. Monaco (the SQL editor)
      // installs exactly such a loader, so opening the Dashboard after the Editor broke the
      // charts. The library's modern ES-module file (decimal.mjs) has no such check, so we
      // always use that one. (Exact match only: deeper imports are left alone.)
      { find: /^decimal\.js-light$/, replacement: 'decimal.js-light/decimal.mjs' },
    ],
  },
  server: {
    // Any request starting with "/api" is forwarded to the Spring Boot backend.
    // The browser thinks it's talking to Vite (same address), so there are no CORS problems.
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
      // "/ws/..." is the live-metrics WebSocket on the backend. ws: true forwards WebSocket
      // connections too (not only normal requests).
      '/ws': {
        target: 'http://localhost:8080',
        changeOrigin: true,
        ws: true,
      },
      // "/connect/..." goes to Kafka Connect (Debezium) on port 8083, without "/connect":
      // /connect/connectors/x/status → http://localhost:8083/connectors/x/status
      '/connect': {
        target: 'http://localhost:8083',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/connect/, ''),
      },
    },
  },
  // Settings for the automated tests ("npm test" runs Vitest, which reads this section).
  test: {
    environment: 'jsdom', // a fake browser (document, window, localStorage) inside Node
    globals: true, // lets tests use describe / it / expect without importing them
    setupFiles: './src/test/setup.js', // runs before every test file
    css: false, // tests don't need the styles, so skip CSS (faster)
    coverage: {
      reporter: ['text', 'html'], // a table in the terminal + a web page in coverage/
      include: ['src/services/**', 'src/components/**'], // which files coverage looks at
    },
  },
})
