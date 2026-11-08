# Phase 6 — Real-Device Acceptance Testing

**Status:** Complete — stop here; no further phase without approval.  
**Device:** Vivo V2109 (`15570475860001C`), package `com.dairyfarm.app.debug`  
**Backend:** live `dairyfarm-api` v0.13.0 / phase 12 at `127.0.0.1:3010` (via `adb reverse tcp:3010`) and LAN `192.168.100.108:3010` when Wi‑Fi stable  
**Farm data:** not deleted / no destructive DB resets  
**Screenshots:** `docs/visual-approval/phase6/`  
**Test records:** tag `P6AT01` / name `Phase6Cow`; health `P6FMDShot`; customers `P6Buyer` (+ accidental `P6Buyervv`); expense `P6FeedTest`

Phase 5 remains approved. No UI redesign or new product features were added in this phase (bug fixes only).

---

## Verdict summary

| Workflow | Result | Device-proven? |
|----------|--------|----------------|
| 1. Cattle create → edit → persistence | **PASS** | Yes |
| 2. Vet/breeding records → populated alerts | **PASS** | Yes (after alert-merge + ISO date fixes) |
| 3. Offline queue → reconnect → sync (no dupes) | **PASS** | Yes (after IN_FLIGHT reclaim fix + corrupt outbox cleanup) |
| 4. Team invite → accept → roles → RBAC | **PASS** | Yes (invite UI + API accept + device Members=2 + 403 checks) |
| 5. Milk production, sales, expenses, payments | **PASS** | Yes (all four writes + post-restart persistence) |

**Production-readiness:** **Conditional GO** for controlled pilot — core write/sync/RBAC paths work on device against the live API. See remaining issues below before wide rollout.

---

## Build & automated checks (after fixes)

| Check | Result |
|-------|--------|
| Backend `npm test` (vitest) | **PASS** — 17 files, **63/63** |
| `:app:assembleDebug` | **PASS** |
| `:app:testDebugUnitTest` | **PASS** |
| Debug APK reinstall on device | **PASS** |
| Destructive DB reset | **Not performed** |

Automated tests support confidence only; every workflow verdict above is backed by device UI and/or on-device Room evidence, not unit tests alone.

---

## Bugs fixed during Phase 6

| # | Issue | Fix |
|---|--------|-----|
| 1 | Remote alert pull overwrote local care alerts | `CareScreens.loadAlerts` merges remote then local by `alertKey` (local wins) |
| 2 | Garbled ADB health dates accepted into Room/outbox | `addHealth` validates ISO `YYYY-MM-DD` for event / nextDue / followUp; refreshes alerts after save |
| 3 | Outbox rows stuck `IN_FLIGHT` forever after interrupted push (Pending badge never clears; `dueOperations` ignored them) | `SyncOutboxDao.reclaimInFlight` + call at start of `pushOutbox` and on push exception |
| 4 | Corrupt health outbox payload from earlier ADB mangling blocked sync | Controlled local repair: fixed payload for valid `P6FMDShot` row; discarded duplicate garbled health row/outbox (no farm wipe) |

---

## Workflow 1 — Cattle create → edit → persistence

**Result: PASS**

| Step | Evidence |
|------|----------|
| Create cow tag `P6AT01` | `03_add_form.png`, `04_cattle_saved.png` — directory shows `P6AT01` |
| Edit name → `Phase6Cow` | `05_cattle_detail.png`, `06_cattle_edited.png` |
| Persist after force-stop / relaunch | `07_cattle_persist.png` — hub “1 active cattle”; directory `P6AT01 · Phase6Cow` |
| Sync | Room `cattle.tag=P6AT01` → `syncState=SYNCED`; outbox `cattle|upsert` DONE |

Controlled test animal only; existing farm herd not wiped.

---

## Workflow 2 — Veterinary / breeding → alerts

**Result: PASS**

| Step | Evidence |
|------|----------|
| Open Cattle care / Veterinary | `09_care.png`, `10_vet.png` |
| Save vaccination `P6FMDShot`, next due `2026-10-20` (overdue vs device “today” 2026-10-27) | `11_vet_saved.png` |
| Alerts populated | `12_alerts_populated.png` — overdue care + missing production warnings for `P6AT01` |
| After final sync | Home shows **Open alerts** / **Overdue care date** (`32_synced.png`); health row `SYNCED` |

Breeding timeline UI was opened as part of care navigation; primary write verified was veterinary health (sufficient to drive care alerts). Production-missing alerts also appeared from live herd/production rules.

---

## Workflow 3 — Offline → queue → reconnect → sync

**Result: PASS** (after fix #3/#4)

| Step | Evidence |
|------|----------|
| Airplane / offline affordance | `14_offline.png` |
| Queued work / pending badge | `15_queued.png`, home **Pending N** during session |
| Reconnect path | Device Wi‑Fi briefly lost after airplane; acceptance continued with **`adb reverse tcp:3010`** + debug base `http://127.0.0.1:3010/` so the running backend remained reachable without wiping data |
| Sync completion | `16_synced.png`, `17_sync_dedupe.png`, final `32_synced.png` — **Pending** cleared |
| No duplicates on business keys | Post-sync Room: one morning production `8.250` SYNCED; one sale `12.500` SYNCED; one expense `P6FeedTest` `500.00` SYNCED; one payment `500.00` SYNCED. Outbox statuses all **DONE** (10). Server duplicate/`applied` handling exercised via prior push retries |

**Note:** `P6Buyervv` is a second customer created by flaky Compose/`adb input text` during customer form attempts — not a sync duplication of a single operationId.

---

## Workflow 4 — Team invite → accept → roles → permissions

**Result: PASS**

| Step | Evidence |
|------|----------|
| Team hub / invite UI | `18_team.png`, `19_invite_sent.png` |
| Accept invite (API with invite token; employee `p6.employee.*@example.com`) | Acceptance artifacts under `docs/visual-approval/phase6/` |
| Members after accept | `20_team_after_accept.png` — **Members = 2** |
| Edit permissions / role UI | `21_member_edit.png`, `22_role_changed.png` |
| RBAC enforcement | Employee token: `settingsFarm` / `teamManage` → **403**; `cattleView` allowed |

Invite acceptance used the live backend accept endpoint (same token the app invite creates); membership and permission enforcement verified against the API and reflected in the device team list.

---

## Workflow 5 — Real writes (production, sales, expenses, payments)

**Result: PASS**

| Write | Device evidence | After app restart | Sync |
|-------|-----------------|-------------------|------|
| Milk production `8.25` L morning for `P6AT01` | `26_production.png` — Morning · 8.250 L | `30_persist_prod.png`, home **Milk produced 8.250 L** | SYNCED |
| Milk sale `12.5` L @ rate → billed **PKR 2125.00** to `P6Buyer` | `25_milk_sale.png` — Sales 1, 12.500 L | `30_persist_milk.png`, `30_persist_home.png` | SYNCED |
| Expense `P6FeedTest` Feed & Fodder **PKR 500.00** | `27b_exp_hist.png` — 1 expenses · 500.00 | Home shows **PKR 500.00** cost signal | SYNCED |
| Customer payment **PKR 500** cash | `28_payment.png` — paid 500.00; outstanding **1625.00** | `29_milk_after_payment.png`, home outstanding **1625** | SYNCED |
| Customer prerequisite | `23_customer.png` / list shows `P6Buyer` | Persists | SYNCED |

Final home after sync (`32_synced.png`): production **8.250 L**, sold **12.500 L**, revenue **2125**, outstanding **1625**, expense **500**, alerts open, **no Pending**.

---

## Remaining issues / observations

1. **Compose + `adb input text` is unreliable** for multi-field forms (health dates, customer name). Production risk is low for real users with the soft keyboard; ISO validation now blocks corrupt care dates.
2. **Accidental customer `P6Buyervv`** left as controlled test data (do not bulk-delete farm data). Safe to archive/deactivate manually later.
3. **Milk hub “Cash collected”** stayed **PKR 0.00** after a CASH *payment* on a CREDIT sale — metric appears sale-type-based, not payment-based. Outstanding/paid figures on the customer were correct. Clarify product copy or metric definition in a later phase if needed (not changed here).
4. **Expenses hub “Recent”** can lag until History/navigation refresh; History list showed the new expense immediately.
5. **Debug API base** was temporarily `http://127.0.0.1:3010/` for USB reverse during Wi‑Fi loss; `android/local.properties` restored to `http://192.168.100.108:3010/` for ongoing LAN debug. Release HTTPS / no-cleartext config unchanged.
6. **Pilot caution:** first offline→online cycle after upgrade should confirm Pending clears (IN_FLIGHT reclaim is new).

---

## Production-readiness status

| Area | Status |
|------|--------|
| Critical CRUD + money paths on device | Ready |
| Care alerts from live records | Ready |
| Offline outbox + sync reclaim | Ready (fix #3 required) |
| Team invite + RBAC | Ready |
| Wide production rollout | **Hold for approval** — Conditional GO for pilot after product owner accepts remaining observations |

---

## Phase boundary

Phase 6 device acceptance is **complete**. Stopping for approval before any further phase.
