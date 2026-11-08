# Phase 10 Completion Report — Month Closing & Period Locking

**Project:** DairyFarm V2  
**Phase:** 10 (month closing, immutable snapshots, reopen, closed-period enforcement)  
**Report date:** 2026-10-23  
**Versions:** backend `0.11.0`, Android `0.11.0-phase10`

---

## 1. Files created/modified

### Backend

| Path | Role |
|------|------|
| `backend/drizzle/0009_month_closing.sql` | Migration: periods, snapshots, events, device heartbeats/acks, settings |
| `backend/drizzle/meta/_journal.json` | Journal entry for `0009_month_closing` |
| `backend/src/db/schema/periods.ts` | Drizzle schema for month-closing tables |
| `backend/src/db/schema/index.ts` | Re-exports periods |
| `backend/src/services/month-closing-service.ts` | Close/reopen, snapshots, acks, settings, auto-close process |
| `backend/src/services/period-lock-service.ts` | Closed-period checks + row locking |
| `backend/src/routes/month-closing.ts` | REST APIs |
| `backend/src/routes/sync.ts` | Device heartbeat via `X-Device-Id` / `X-Device-Label` |
| `backend/src/services/sync-service.ts` | Period lock on milk sale / payment mutations |
| `backend/src/services/sync-expense-ops.ts` | Period lock on expense mutations |
| `backend/src/services/expense-service.ts` | Period lock on receipt upload |
| `backend/src/services/finance-service.ts` | Snapshot totals + receivables-as-of + record counts |
| `backend/src/lib/farm-dates.ts` | `yearMonthOfDate` / `assertYearMonth` |
| `backend/src/lib/http-error.ts` | Optional structured `details` |
| `backend/src/plugins/error-handler.ts` | Emits `details` on HttpError |
| `backend/src/app.ts` | Registers month-closing routes; phase 10 |
| `backend/tests/phase10-month-closing.test.ts` | Closing, RBAC, acks, isolation, suspend regression |
| `backend/tests/health.test.ts` | Expects phase 10 |
| `backend/package.json` | Version `0.11.0` |

### Android

| Path | Role |
|------|------|
| `android/.../data/sync/MonthClosingApi.kt` | Retrofit bindings |
| `android/.../data/sync/MonthClosingRepository.kt` | API + local pending-ops ack |
| `android/.../data/sync/DeviceIdentity.kt` | Persistent device UUID + label |
| `android/.../ui/monthclosing/MonthClosingNav.kt` | Navigation graph |
| `android/.../ui/monthclosing/MonthClosingScreens.kt` | Overview, detail, preview, snapshots, prefs, reopen |
| `android/.../ui/shell/DairyFarmAppShell.kt` | More → Month Closing |
| `android/.../di/AppModule.kt` | `MonthClosingApi` + device headers on HTTP |
| `android/app/build.gradle.kts` | `versionName = "0.11.0-phase10"` |

---

## 2. Database migrations

- **`0009_month_closing`** applied via `npm run db:migrate`.
- Tables: `farm_financial_periods`, `farm_month_snapshots`, `farm_period_events`, `farm_device_heartbeats`, `farm_device_sync_acks`, `farm_month_close_settings`.
- Enums: `financial_period_status`, `month_closure_mode`, `period_event_action`.
- Snapshots are versioned uniquely per `(farm_id, year_month, snapshot_version)` — never overwritten on reclose.

---

## 3. Closing and reopening APIs

| Method | Path | Notes |
|--------|------|-------|
| GET | `/v1/month-closing/months` | Open/closed list |
| GET | `/v1/month-closing/months/:yearMonth` | Detail, live totals, snapshots, events |
| GET | `/v1/month-closing/months/:yearMonth/preview` | **Owner** close preview + sync warnings |
| POST | `/v1/month-closing/months/:yearMonth/close` | **Owner**; optional audited ack override |
| POST | `/v1/month-closing/months/:yearMonth/reopen` | **Owner**; reason required |
| GET | `/v1/month-closing/months/:yearMonth/snapshots` | Immutable history |
| GET | `/v1/month-closing/months/:yearMonth/snapshots/:version` | Single snapshot |
| GET | `/v1/month-closing/events` | Close/reopen audit (**Owner**) |
| GET/PATCH | `/v1/month-closing/settings` | Auto-close prefs (**Owner**) |
| POST | `/v1/month-closing/process-auto-close` | Idempotent Owner-triggered auto-close pass |
| POST | `/v1/month-closing/device-ack` | Device sync acknowledgment for a month |

Close/reopen use transactions with `SELECT … FOR UPDATE` on the period row.

---

## 4. Financial snapshot schema

Each snapshot stores farm, year-month, version, closing timestamp/owner, billed revenue, payments, expenses, operating profit, litres sold/produced, cost per litre sold/produced, outstanding receivables **as of period end**, assumptions, record counts, and reconciliation deltas vs prior version. Arithmetic uses `decimal.js` / numeric columns (exact scale).

---

## 5. Synchronization acknowledgment policy

1. Devices send `X-Device-Id` / `X-Device-Label` on API calls; sync push/pull upsert **heartbeats**.
2. Devices (or Owner) POST `/v1/month-closing/device-ack` with pending ops / conflict counts for a `yearMonth`.
3. Devices with heartbeats within `deviceStalenessHours` (default 14 days) that lack a clean ack **block** close when `requireDeviceAcks` is true.
4. Owner may override with `overrideMissingAcks` + reason (≥8 chars); override is audited on the CLOSE event.
5. UI and API disclose: **server cannot see offline queues on devices that never contacted the server**.

---

## 6. Closed-period enforcement coverage

| Path | Coverage |
|------|----------|
| Sync `milk_sale` upsert/void | Original + proposed `saleDate` |
| Sync `customer_payment` upsert/void | Original + proposed `paidOn` |
| Sync `expense` upsert/void | Original + proposed `expenseDate` |
| REST expense receipt upload | Expense’s `expenseDate` |

Rejected sync ops return `status: "rejected"`, `code: "period_closed"`. Android SyncEngine already maps rejected → `NEEDS_ATTENTION` (preserved locally). REST returns HTTP **409** with `error: "period_closed"` and structured `details`.

---

## 7. Android screens

Entry: **More → Month Closing** (visible to Owner or finance viewers; close/reopen Owner-only on server).

1. Month Closing Overview  
2. Close Preview (totals, sync warnings, device ack, override)  
3. Pending Sync & Conflict Warnings (within preview)  
4. Closed Month Details  
5. Snapshot History  
6. Reopen Month Dialog  
7. Closing Preferences  

Success after close is shown only after the server returns a snapshot (no offline “closed” claim).

---

## 8. Automatic closing behavior

- Settings default **`autoCloseEnabled = false`**.
- Configurable grace days + ack requirements.
- `POST /v1/month-closing/process-auto-close` is idempotent, skips unresolved acks (records `AUTO_CLOSE_SKIPPED`), never auto-reopens.
- **No in-process scheduler** is started by the API — external cron may call the endpoint. Documented in settings notes and Android preferences.

---

## 9. Security regression results

Covered in Phase 10 + Phase 9 suites:

- Manager cannot close (**403**).
- Suspended member with still-valid access JWT: `/v1/me` and `/v1/sync/push` → **401** (live membership).
- Cross-farm: farm B does not see farm A’s closed status.

---

## 10. Tests and APK build status

| Check | Result |
|-------|--------|
| Backend Vitest | **53/53 passed** (includes 3 Phase 10 cases) |
| Backend `tsc` | **Passed** |
| Database migrate | **Applied** (`0009_month_closing`) |
| `:app:testDebugUnitTest` | **BUILD SUCCESSFUL** |
| `:app:assembleDebug` | **BUILD SUCCESSFUL** (`versionName` `0.11.0-phase10`) |

- Artifact: `android/app/build/outputs/apk/debug/app-debug.apk`

---

## 11. Known limitations

- Auto-close requires an external cron hitting `process-auto-close`; not a built-in daemon.
- Device registry is heartbeat-based; never-seen offline devices remain invisible by design.
- Access JWT may remain valid until expiry after suspend (mitigated by live membership on protected routes).
- Room schema unchanged in Phase 10 (server-authoritative closing); existing Room migration tests still apply.
- No production email/SMS (unchanged from Phase 9).

---

## 12. Readiness for Phase 11

**Phase 10 is complete** for Owner month closing, immutable snapshots, reopen/reclose, sync acknowledgments, closed-period write rejection, Android Month Closing UI, and automated backend verification above.

**Do not start Phase 11** without explicit approval.

---

*End of Phase 10 completion report.*
