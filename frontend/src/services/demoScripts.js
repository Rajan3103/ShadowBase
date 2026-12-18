// demoScripts.js — the example scripts in the SQL Editor's "Demo scripts" list.
//
// Each script is a normal .sql file in src/demos/, so it can also be opened in psql or any
// other SQL tool. "?raw" tells Vite to give us the file's text instead of running it.
// The order is the order of a demo (see docs/DEMO.md): setup → safe → risky → breaking → fix.
//
// To add a demo: 1) put the .sql file in src/demos/, 2) import it here, 3) add one line to
// DEMO_SCRIPTS. The tests check that every file is listed and what Check Risk says about it.
import setupShop from '../demos/01_setup_sample_shop.sql?raw'
import queryOrders from '../demos/02_query_customer_orders.sql?raw'
import safeColumns from '../demos/03_safe_add_columns.sql?raw'
import stricterRules from '../demos/04_risky_stricter_rules.sql?raw'
import removeEmail from '../demos/05_breaking_remove_email.sql?raw'
import renameEmail from '../demos/06_breaking_rename_email.sql?raw'
import fixRename from '../demos/07_fix_rename_safely.sql?raw'
import mergeProfiles from '../demos/08_breaking_merge_profiles.sql?raw'
import missingWhere from '../demos/09_breaking_missing_where.sql?raw'
import resetShop from '../demos/10_reset_sample_shop.sql?raw'

// name  = the script name put in the editor (also the file name for "Export .sql")
// label = the text in the list;  group = the heading it is listed under
export const DEMO_SCRIPTS = [
  { name: 'demo_1_setup_sample_shop', group: 'Start here', label: '1. Create the sample shop', sql: setupShop },
  { name: 'demo_2_query_customer_orders', group: 'Start here', label: '2. Query: orders per customer', sql: queryOrders },
  { name: 'demo_3_safe_add_columns', group: 'Safe', label: '3. Add columns', sql: safeColumns },
  { name: 'demo_4_risky_stricter_rules', group: 'Risky', label: '4. Stricter column rules', sql: stricterRules },
  { name: 'demo_5_breaking_remove_email', group: 'Breaking', label: '5. Remove a busy column (CRITICAL)', sql: removeEmail },
  { name: 'demo_6_breaking_rename_email', group: 'Breaking', label: '6. Rename a column', sql: renameEmail },
  { name: 'demo_7_fix_rename_safely', group: 'The fix', label: '7. Rename a column safely', sql: fixRename },
  { name: 'demo_8_breaking_merge_profiles', group: 'More examples', label: '8. Merge two tables', sql: mergeProfiles },
  { name: 'demo_9_breaking_missing_where', group: 'More examples', label: '9. Forgotten WHERE', sql: missingWhere },
  { name: 'demo_reset_sample_shop', group: 'Clean up', label: 'Reset the sample shop', sql: resetShop },
]

// The headings, in order, without repeats.
export const DEMO_GROUPS = [...new Set(DEMO_SCRIPTS.map((demo) => demo.group))]

// Finds one demo by name (undefined if there is none).
export function getDemoScript(name) {
  return DEMO_SCRIPTS.find((demo) => demo.name === name)
}
