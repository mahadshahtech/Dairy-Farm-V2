# Phase 11E — Daily Finance & Calendar Date Selection Report

**Status:** **PASS** (scope complete; stop — do not start 11F)  
**Date:** 2026-11-01  
**Reference:** `docs/PHASE_11A_CLIENT_CHANGE_AUDIT.md`, Phase 11B–11D reports

---

## 1. Objective delivered

Owners and finance-authorized members can select any farm-calendar date and review daily operations and financial performance using the **same** `computeRange` definitions as monthly P&L. Monthly reports and month-closing rules are unchanged. A reusable Material3 calendar picker defaults to **today in the farm timezone**.

---

## 2. Backend

| Endpoint | Change |
|----------|--------|
| `GET /v1/finance/daily?date=` | New — single-day metrics + accounting notes + feed/medication care summary + `periodClosed` |
| `GET /v1/finance/dashboard?date=` | Optional `date`; returns `selectedDate`, `day{…}`, month of selected date; keeps `todayBilledRevenue` / `todayLitresSold` aliases |

**Integrity**
- Reuses `FinanceService.computeRange` (no alternate formulas).
- Billed revenue ≠ payments collected (payments never counted as revenue).
- Outstanding on daily endpoint is **as-of** selected date; dashboard still exposes all-time outstanding for continuity.
- Inventory consumption does not create expenses (unchanged 11B/11C policy).
- Monthly `summary` / `pnl` paths untouched in formula; month slice for dashboard follows `yearMonthOfDate(selectedDate)`.

**Implementation:** `finance-service.ts`, `routes/finance.ts`.

---

## 3. Calendar & timestamps (Android)

| Piece | Detail |
|-------|--------|
| `FarmDatePickerField` | Material3 `DatePickerDialog` in `core/designsystem` |
| `FarmDates` | Farm-TZ “today”, YMD validation, zone helper |
| Defaults | Home, Finance daily/overview/period, Care stock activity → farm-local today + activity time |
| Audit | `createdAt` / `updatedAt` not editable; activity date/time separate (`businessDate` / `businessAt`) |

Wired into: Home dashboard, Finance Daily / Overview / Period, Care stock feed/medication form.

---

## 4. Android finance UX

- Finance hub → **Daily finance** (date picker, billed vs payments, expenses, profit, litres, feed/med summary, closed-month banner, notes).
- Overview day section uses selected date; period screen uses calendar for custom ranges.
- Home: date picker + billed sales / payments / expenses for selected day (finance roles).
- Offline: local `FinanceCalculator` day snapshot first; remote soft-refresh when online.

---

## 5. Tests & builds

| Check | Result |
|-------|--------|
| `tests/phase11e-daily-finance.test.ts` | **PASS** (6/6) |
| — daily matches `summary?from=&to=` | PASS |
| — payments ≠ revenue | PASS |
| — dashboard date + month intact | PASS |
| — farm-today default | PASS |
| — RBAC / isolation | PASS |
| — invalid date rejected | PASS |
| Android `FarmDatesTest` | **PASS** |
| `:app:assembleDebug` | **PASS** |
| Demo APK | `docs/demo/DairyFarm-V2-client-demo-debug.apk` |
| SHA-256 | `11DE0D17975DB02A292489B63E922F94A6A82E2399E3CC9587D55E4019655AF9` |

---

## 6. Limitations / device verification

- **On-device** calendar UX, offline day switch, and closed-month picker banner not smoked on hardware this session.
- Expense / milk sale forms still largely use text dates (Care + Finance + Home use the new picker); remaining modules can adopt `FarmDatePickerField` incrementally.
- Home date picker future-cap uses farm today; does not yet load closed-month set from month-closing API (daily finance shows `periodClosed` from server).
- No historical import, web/PWA, deploy, or keystore changes.

---

## 7. Demo / data safety

- No destructive migrations; additive API only.
- DEMO farm data preserved.
- Debug APK only.

---

## Verdict

**PASS** — Phase 11E daily finance + reusable farm-timezone calendar selection delivered without changing monthly P&L math or finance integrity rules.

**STOP.** Do not begin Phase 11F until approved.
