# ShadowBase demo guide

What to click and what to say. There are two ways to give the demo:

| | Quick demo | Full demo |
|---|---|---|
| Start | `.\scripts\demo.ps1 mock` | `.\scripts\demo.ps1 start` |
| Needs | Node.js | Docker Desktop, running |
| Data | Sample data in the browser | Real MySQL → Debezium → Kafka → replayer → PostgreSQL |
| Shows | Every screen and the risk check | Also a migration really breaking live traffic |

Run the commands in PowerShell from the repository root.

## The demo scripts

In the **SQL Editor**, open the **Demo scripts** list. Each script starts with a comment saying what it shows.

| Script | Check Risk says | The point |
|---|---|---|
| 1. Create the sample shop | nothing | Creates `customers`, `customer_profiles` and `orders` |
| 2. Query: orders per customer | nothing | A typical application query that uses `customers.email` |
| 3. Add columns | LOW | A safe migration: old code keeps working |
| 4. Stricter column rules | MEDIUM | Works today, but may reject tomorrow's data |
| 5. Remove a busy column | **CRITICAL** | Live traffic still uses `email` |
| 6. Rename a column | HIGH | Looks harmless, breaks every query with the old name |
| 7. Rename a column safely | LOW | The same change with the Expand-Contract pattern |
| 8. Merge two tables | HIGH + LOW | A longer, realistic migration |
| 9. Forgotten WHERE | HIGH | Changes or deletes every row |
| Reset the sample shop | HIGH | Removes the tables, so you can start again with script 1 |

The files are in [frontend/src/demos/](../frontend/src/demos/). They are written for **PostgreSQL** and also run in `psql`.

## Quick demo (about 5 minutes, no Docker)

1. Run `.\scripts\demo.ps1 mock`. The browser opens. Choose **Admin → Fill in → Sign in**.
2. **SQL Editor:** load demo **3** and click **Check Risk**. Only LOW: this one is safe.
3. Load demo **5** and click **Check Risk**. The red CRITICAL warning shows how many recent queries use the column, and a suggested fix.
4. Load demo **6**, then demo **7**: the same rename, first the breaking way and then the safe way.
5. **Dashboard:** replayed queries, the error rate and the live SQL errors.

> With sample data nothing is really executed. **Run** always shows the same three customers, and the Dashboard numbers are made up. Say so if someone asks.

## Full demo (about 10 minutes, with Docker)

**Before the audience arrives**

1. `.\scripts\demo.ps1 start`, then `.\scripts\demo.ps1 status` until every line says `[ok]`.
2. Open http://localhost:3000. On the login page click **Use the real backend**, then sign in as **Admin**.
3. **Settings → Dashboard data source → Live from backend**.
4. **Sandboxes:** create a sandbox, add a **PostgreSQL** container, wait until it is RUNNING and click **Use in editor**.
5. **SQL Editor:** load demo **1** and click **Run**.

**The demo**

1. Run `.\scripts\demo.ps1 traffic`. Production MySQL now changes every 2 seconds, and each change is replayed onto the sandbox.
2. **Dashboard:** the numbers go up and the error rate stays at 0%.
3. **SQL Editor:** load demo **3**, **Check Risk** (LOW), **Apply Migration**. Back on the Dashboard nothing breaks.
4. Load demo **5** and click **Check Risk**: CRITICAL. *"The tool warns us before we apply it."*
5. Apply it anyway. On the Dashboard the error rate climbs to **Breaking**, and the console shows `column "email" of relation "customers" does not exist`. *"This would have been our production outage. It happened in a sandbox instead."*
6. Run **Reset**, then demo **1**, then demo **7**: the safe way to change the same column. New errors stop.

**Afterwards:** `.\scripts\demo.ps1 traffic-stop`, then `.\scripts\demo.ps1 stop`.

## If something goes wrong

| Problem | Fix |
|---|---|
| `column ... already exists` when applying a demo | That demo already ran. Run **Reset**, then demo **1** |
| `relation "customers" does not exist` | Run demo **1** first |
| Errors that a row with `id = ...` already exists, or updates that change nothing | The sandbox joined after production already had rows. Harmless: new inserts still work |
| The Dashboard says "Mock data" | Settings → Dashboard data source → Live from backend |
| Nothing is replayed | `.\scripts\demo.ps1 status`, then `docker logs shadowbase-replayer` |
| "running scripts is disabled on this system" | `powershell -ExecutionPolicy Bypass -File .\scripts\demo.ps1 mock` |

## Add your own demo script

1. Put a `.sql` file in `frontend/src/demos/`. Start it with a `-- Demo ...` and a `-- Show: ...` comment.
2. Import it and add one line to `DEMO_SCRIPTS` in `frontend/src/services/demoScripts.js`.
3. Add the risk level you expect to `frontend/src/services/__tests__/demoScripts.test.js` and run `npm test`.
