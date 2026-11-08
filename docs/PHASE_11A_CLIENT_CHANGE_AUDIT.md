# Phase 11A — Client Feedback Implementation Audit

**Status:** Audit only — **no implementation**. Awaiting approval before schema, API, or UI work.  
**Date:** 2026-10-31  
**Product:** DairyFarm V2 (`0.13.0` / phase-12 backend surface)  
**Scope:** Inventory, care↔inventory, owner activity visibility, daily finance, historical entry, calendar date pickers  

**Constraints honored:** No code changes, no migrations, no deploy, no keystore touch, no PWA/web work, existing farm data and current financial formulas left unchanged.

---

## Executive summary

The client’s requests are **largely additive**. DairyFarm already has strong offline sync, farm-scoped RBAC, care modules (feed catalog + consumption, health, breeding), expense-based P&L, month closing for sales/payments/expenses, and a today+month finance dashboard.  

**There is no inventory/stock ledger today.** Feed “types” are a catalog only; consumption does not deduct stock and does not post to P&L. Care UI does not bind feed to cattle (schema allows `cattleId` but Android always sends `null`). Dates are typed as `YYYY-MM-DD` text—no Material date picker. Owner “who did this” is only partly available (`createdBy` on many server rows; care UI does not surface employees; feed/health Room rows lack rich attribution UX).

Recommended approach: introduce a **stock ledger** (append-only movements), link care activities to ledger draws, keep **purchases in expenses (or purchase documents that create expenses once)**, never double-count consumption into P&L, extend period lock carefully, and ship in phased increments with explicit acceptance tests.

---

## 1. Existing functionality we can reuse

### 1.1 Multi-tenant & security
- Farm isolation via JWT `farmId` + membership checks.
- Roles `OWNER` / `MANAGER` / `EMPLOYEE` with granular flags (`feedEdit`, `healthEdit`, `breedingEdit`, `expensesEdit`, `financeView`, `reportsExport`, `cattleView`, `teamManage`, …).
- `farm_audit_events` for team/settings/period admin actions.
- `sync_change_log` + `sync_operation_receipts` for idempotent sync (`operationId`).

### 1.2 Care / livestock (partial inventory adjacent)
| Asset | Reuse for Phase 11A |
|-------|---------------------|
| `feed_types` | Seed/migrate into inventory catalog categories (Vanda, silage, hay, …) or keep as thin view over inventory items |
| `feed_consumptions` | Evolve into (or wrap) inventory consumption activities; already has `quantity`, `consumedOn`, optional `cattleId`, `createdBy`/`updatedBy`, void/delete |
| `health_events` | Medication usage activities; optional `linkedExpenseId`; `treatmentCost` display-only today |
| `breeding_events` | Timeline building block for owner visibility |
| `AlertService` + prefs | Pattern for **low-stock alerts** (new keys alongside vaccination/calving) |
| Android `CareNav` / `CareScreens` | Hub to extend; Room v5 care tables + sync entity types already wired |

### 1.3 Purchases & money
- `expenses` + categories (includes **Feed & Fodder**, **Medication & Veterinary**) — natural home for **purchase cost** recognition.
- Sync expense ops with period lock on `expenseDate`.
- Receipt upload path for purchase proofs.

### 1.4 Finance & reporting
- `FinanceService.computeRange` — billed revenue, payments, expenses, litres sold/produced, CPL, outstanding.
- `GET /v1/finance/dashboard` — **today** (farm TZ) + current month.
- `GET /v1/finance/summary|pnl` — `fromDate`/`toDate`/`yearMonth`.
- Local `FinanceCalculator` + `FinanceRepository` (offline-first).
- Reports export (XLSX/PDF) including feed consumption & veterinary sheets.
- Month closing + snapshots + `period_closed` on sale/payment/expense sync.

### 1.5 Offline sync pattern
- Outbox PK = `operationId`; server `applied`/`duplicate` both ack.
- Pull cursor; versioned entities; void via `voidedAt`/`deletedAt`.
- Device heartbeats / month-close acks.

### 1.6 Time & farm config
- `farms.timezone` (default `Asia/Karachi`), `farmLocalDate`, `monthRange`, `yearMonthOfDate`.
- Business dates stored as `date` / `YYYY-MM-DD` strings separate from `createdAt`/`updatedAt`.

### 1.7 Demo farm
- Isolated **DEMO — Akora Sample Dairy** (`docs/demo/DEMO_LOGIN.md`) with DEMO-labeled cattle, customers, sales, expenses, care samples — safe for UX pilots without touching client production data (when client data exists).

---

## 2. Missing functionality and implementation gaps

| Requirement | Gap |
|-------------|-----|
| **1. Inventory** | No categories/items as stock, no purchase→stock, no on-hand balance, no stock history, no adjustments/waste ledger, no low-stock alerts |
| **2. Care ↔ inventory** | Feed UI never sets `cattleId`; no multi-cattle / multi-item activity; no stock deduction; no insufficient-stock policy; no reversal that restores stock with audit trail; medication not tied to inventory SKUs |
| **3. Owner visibility** | No unified cattle activity timeline API/UI; employee not shown on care screens; daily/historical activity summaries incomplete |
| **4. Daily financial reporting** | Dashboard is today-only (no date picker); accounting definitions for “daily P&L” not productized; risk of double-counting if consumption is later added to P&L |
| **5. Historical entry** | Backdating possible via typed dates, but: no calendar UX; care **not** period-locked; no formal migration/import workflow; no “business time vs recorded time” documentation in UI; bulk import tooling absent |
| **6. Calendar date selection** | No Material/`DatePicker` in app; defaults use device `LocalDate.now()`, not always farm timezone |

Additional gaps:
- Period lock does **not** cover milk production, feed, health, breeding, or (future) stock movements.
- Android Room has no inventory tables; outbox priority places care types in catch-all bucket.
- Customer rate / DisplayFormat polish is done; unrelated to inventory but date UX still weak.

---

## 3. Proposed inventory schema and stock ledger

### 3.1 Design principles
1. **Append-only stock movements** (ledger); balances = sum of movements (or cached balance table maintained transactionally).
2. **Purchases increase stock** and optionally create/link **one** expense (P&L cost recognition at purchase, not at consumption)—matches current expense-based P&L.
3. **Consumption decreases stock** and does **not** post a second expense.
4. Every movement: `operationId` (sync idempotency), `businessAt` (event), `recordedAt` (server), `actorUserId`, `reason`, optional `referenceType`/`referenceId`.
5. Farm-scoped; soft-delete/void movements with **counter-movements**, never silent rewrite of history.

### 3.2 Suggested tables (names illustrative)

| Table | Purpose |
|-------|---------|
| `inventory_categories` | Custom categories (Feed, Medication, Supplements, Supplies, …); system defaults + farm custom |
| `inventory_items` | SKU: name, categoryId, unit, reorderLevel, status, notes, version, created/updated by/at |
| `inventory_movements` | Ledger: `itemId`, `qtyDelta` (+purchase/−consume/−waste/+adjustment), `unit`, `unitCost` (optional snapshot), `supplier` (purchases), `notes`, `businessDate`/`businessAt`, `actorUserId`, `source` (`PURCHASE`, `CONSUMPTION`, `ADJUSTMENT`, `WASTE`, `CORRECTION`, `REVERSAL`), `activityId` (nullable FK), `expenseId` (nullable), `operationId` unique per farm |
| `inventory_balances` (optional cache) | `(farmId, itemId)` → `onHand`; updated in same TX as movements |
| `care_activities` (new or evolved) | Header: type (`FEED`/`MEDICATION`/`TREATMENT`/…), `businessAt`, `actorUserId`, notes, void metadata |
| `care_activity_cattle` | Many cattle per activity |
| `care_activity_lines` | Many inventory items + quantities per activity; each line generates movement(s) |

**Migration of existing `feed_types` / `feed_consumptions`:**  
Option A (preferred): map feed types → inventory items (category Feed); backfill consumptions as historical movements + activities.  
Option B: keep feed tables as compatibility views over inventory for one release.

### 3.3 Stock rules (proposed)
| Scenario | Behavior |
|----------|----------|
| Sufficient stock | Apply negative movement; activity saved |
| Insufficient stock (online) | Reject with `insufficient_stock` **or** allow with Owner override flag + audit (decide in Phase 11B) |
| Insufficient stock (offline) | Allow provisional negative balance **or** queue as `NEEDS_ATTENTION` until resolved—**recommend**: allow write locally, server rejects or Owner override on sync; surface in Sync status |
| Edit/void consumption | Insert **reversal** movement(s) + new movements if replaced; never delete ledger rows |
| Duplicate sync | Same `operationId` → `duplicate` ack; no second deduction |

### 3.4 Low-stock alerts
- Compute `onHand <= reorderLevel` into alert keys (reuse `farm_alert_states` pattern).
- Preference: enable/disable + threshold defaults on item.

---

## 4. Backend API changes (proposed)

### 4.1 New REST (read-heavy) + sync mutations
Follow existing pattern: **mutations via `POST /v1/sync/push`**; REST for lists/reports.

**New sync entity types (illustrative):**  
`inventory_category`, `inventory_item`, `inventory_movement`, `care_activity` (and/or evolve `feed_*` / `health_event`).

**New/extended routes:**
| Route | Role |
|-------|------|
| `GET /v1/inventory/categories` | List |
| `GET /v1/inventory/items` | List + on-hand + low-stock flag |
| `GET /v1/inventory/items/:id/movements` | History |
| `GET /v1/inventory/alerts` | Low stock |
| `GET /v1/cattle/:id/timeline` | Unified activity feed |
| `GET /v1/activities` | Farm-wide daily/historical filters |
| `GET /v1/finance/dashboard?date=` | Date-selectable daily slice |
| `GET /v1/finance/daily?date=` | Explicit daily P&L + definitions payload |
| `POST /v1/imports/historical` (Owner) | Bulk import job (async later) |

### 4.2 Permissions (extend `MembershipPermissions`)
- `inventoryView`, `inventoryEdit`, `inventoryAdjust` (waste/corrections), `inventoryPurchase`
- `activitiesView` (owner timeline; Employees may create, Owners/Managers view all)
- Keep existing care flags; map `feedEdit` → inventory consumption for feed category during transition

### 4.3 Period lock extension (decision required)
| Entity date | Today | Proposal |
|-------------|-------|----------|
| Sale / payment / expense | Locked | Unchanged |
| Inventory **purchase** (if posts expense) | N/A | Lock with expense month |
| Inventory **consumption** | N/A | **Recommend lock** when linked to closed month’s `businessDate` OR only lock if it affects closed expense—prefer lock consumptions in closed months for audit consistency |
| Care without stock | Unlocked | Align with consumption lock once activities replace feed UI |

### 4.4 Finance formula (preserve until approved)
**Do not change** current `computeRange` inputs until a signed accounting decision.  
Document intended daily P&L (see §8) as additive API that **reuses** the same inputs for a single day.

---

## 5. Android UI and navigation changes

### 5.1 Navigation
- **More → Operations:** new **Inventory** entry (categories, items, purchases, adjustments, history).
- **More → Livestock → Cattle care:** redesign feed/medication flows to create **activities** (multi-cattle, multi-item).
- Optional: Cattle detail → **Activity timeline** tab.
- Home / Finance: **date selector** for daily view (default farm-local today).

### 5.2 New screens (minimum)
1. Inventory hub (on-hand, low stock)
2. Item detail + movement history
3. Purchase form (qty, unit, cost, supplier, notes, date)
4. Adjustment/waste/correction form (reason required)
5. Care activity form (cattle multi-select, item lines, employee = current user or picker for Owner)
6. Cattle timeline
7. Daily finance / dashboard date mode
8. Shared **DateTimePicker** component (Material3)

### 5.3 Room
- New entities + DAOs; bump DB version (v5 → v6+).
- Outbox entity types + `SyncEngine` apply/push handlers.
- Consider raising outbox priority for inventory movements / activities.

### 5.4 Date picker
- Reusable composable: date (and time where needed), default farm TZ “now”, validate ISO, block closed months when policy says so (cache closed months from month-closing API).

---

## 6. Offline-first synchronization strategy

| Concern | Strategy |
|---------|----------|
| Idempotent stock deduct | Movement `operationId` unique; server receipt table; duplicate → no second qty change |
| Activity + N movements | Single sync op with nested lines **or** parent activity op + child movement ops with deterministic IDs derived from activityId+lineIndex; apply in one DB transaction server-side |
| Ordering | Push inventory items before movements; activities before/with movements; extend `dueOperations` ORDER BY |
| Conflicts | Version checks on items; `insufficient_stock` → `NEEDS_ATTENTION` with payload for Owner override |
| Pull | Include movements & activities in change log; Android applies in dependency order |
| Offline negative stock | Product decision: provisional allow vs block; Sync screen must explain |
| Reversal | Client queues `REVERSAL` movements referencing original movement IDs |

---

## 7. Historical import and timestamp strategy

### 7.1 Dual timestamps (all business entities)
| Field | Meaning |
|-------|---------|
| `businessDate` / `businessAt` | When the farm event happened (user-selected; farm TZ) |
| `createdAt` / `recordedAt` | When the system first stored the row |
| `updatedAt` | Last mutation |
| `createdBy` / `updatedBy` / `actorUserId` | Who entered/changed |

UI must show both for Owner audits (“Entered 31 Oct by Ali · Event 12 Aug”).

### 7.2 Backdating rules
- Authorized roles: Owner + Managers with `inventoryEdit` / care edit (configurable).
- Closed financial months: block or require **Owner reopen** / dedicated **migration mode** flag on farm settings (`allowHistoricalImportUntil`).
- Milk sales/payments/expenses already blocked when closed—extend messaging to inventory purchases.

### 7.3 Bulk import workflow (client-supplied history)
1. Owner enables import window (or uses demo/staging farm first).
2. Accept CSV/XLSX templates: cattle, customers, opening stock, purchases, consumptions, sales, expenses.
3. Server validates, dry-run report, then commit with `source=IMPORT`, shared `importBatchId`.
4. Opening stock = adjustment movements on `businessDate` = day before go-live.
5. Do **not** auto-close months during import; run month-close after Owner review.
6. Preserve DEMO farm; import into the **client farm** only after approval.

### 7.4 Timezone
- All “today” defaults and daily reports use `farms.timezone`.
- Android: resolve ZoneId from session farm timezone for picker defaults (not only device zone).

---

## 8. Daily financial accounting approach

### 8.1 Preserve current monthly engine
Keep `FinanceService.computeRange` definitions until an explicit change is approved:
- **Revenue (billed):** sum `milk_sales.amount` by `saleDate`
- **Cash in:** sum `customer_payments.amount` by `paidOn`
- **Operating expenses:** sum `expenses.amount` by `expenseDate`
- **Operating profit (current):** billed revenue − operating expenses *(payments are cash movement, not profit in current model)*
- **CPL:** expenses ÷ litres sold (or produced)

### 8.2 Proposed **daily** report (same definitions, one calendar day in farm TZ)
| Line | Definition |
|------|------------|
| Milk produced (L) | `milk_productions` where `productionDate = D` |
| Milk sold (L) / billed | `milk_sales` where `saleDate = D` |
| Payments collected | `customer_payments` where `paidOn = D` |
| Expenses | `expenses` where `expenseDate = D` |
| Daily operating profit | billed(D) − expenses(D) |
| Outstanding (as-of end of D) | optional as-of receivable |

### 8.3 Inventory and double-counting (critical)
| Event | Stock | P&L |
|-------|-------|-----|
| Buy 10 bags feed for Rs. 5,000 | +10 bags | Expense Rs. 5,000 on purchase date |
| Feed 2 bags to cows | −2 bags | **No** P&L line |
| Waste 1 bag | −1 bag | **No** automatic expense (optional adjust) |

**Never** add `feed_consumptions.estimatedCost` or movement COGS into operating expenses while purchase expenses already exist.

### 8.4 UI
- Home: optional date chip → reload local+remote daily metrics.
- Finance: “Daily” report using existing period screen pattern.
- Month closing unchanged; daily is a view, not a new close cycle.

---

## 9. Security and data integrity risks

| Risk | Mitigation |
|------|------------|
| Double stock deduction on flaky sync | Unique `operationId` + receipt; transactional apply |
| Negative stock / theft of inventory truth | Reorder alerts; Owner-only adjustments; optional hard block |
| Silent history edits | Append-only ledger; reversals only |
| Closed-month bypass via care/stock | Extend period lock; client cache closed months |
| Employee spoofing actor | Always set `actorUserId` from auth membership, not client body |
| Import destroying live data | Dry-run; staging farm; backups (`scripts/backup-postgres.ps1`) before import |
| Permission creep | New flags; default Employees: consume only, no adjust/purchase |
| P&L distortion | Explicit accounting doc; tests that consumption ≠ expense |
| Offline conflict orphaning cattle links | Validate cattleId farm scope; soft-fail lines |
| Large import DoS | Auth + rate limit + batch size caps |
| Multi-farm leakage | All queries `farmId`-scoped like existing sync |

---

## 10. Step-by-step implementation phases

Each phase: design review → migrate → API → Android → tests → demo APK → acceptance. **No phase starts until this audit is approved.**

### Phase 11B — Inventory foundation
**Deliver:** categories, items, purchases→movements(+expense link), balances, history, low-stock alerts, RBAC, Android Inventory hub, sync entities.  
**Tests:** unit ledger math; sync duplicate op; farm isolation; purchase creates +stock and one expense.  
**Accept:** Owner can purchase Vanda, see on-hand, see history; low-stock badge when below reorder.

### Phase 11C — Care activities ↔ stock
**Deliver:** multi-cattle/multi-item activities; deduct stock; employee = actor; reversals; insufficient-stock policy; migrate feed UI.  
**Tests:** offline consume → sync once; void restores stock; period_closed behavior as decided.  
**Accept:** Feed/medication activity reduces stock; cattle timeline shows feed qty + employee.

### Phase 11D — Owner visibility
**Deliver:** `GET` cattle timeline + daily activity summary screens; filters by date/employee/type.  
**Tests:** RBAC (Employee cannot see others if so configured—default: Managers/Owners see all).  
**Accept:** Owner reviews yesterday’s feed/treatment list with names and times.

### Phase 11E — Daily finance + date pickers
**Deliver:** reusable calendar picker; dashboard/finance `?date=`; daily P&L copy with definitions; farm TZ defaults.  
**Tests:** daily totals match `computeRange(D,D)`; picker validation; closed-month UX.  
**Accept:** Owner picks a past open day and sees milk/payments/expenses/profit consistently with month report.

### Phase 11F — Historical import & hardening
**Deliver:** import templates, dry-run, batch commit, opening stock, documentation; extend locks; backup runbook.  
**Tests:** import idempotency; closed month rejection; timezone edge cases.  
**Accept:** Client historical file loaded into **client farm** without touching DEMO or other tenants; Owner signs off.

### Explicit non-goals (until separately approved)
- Web/PWA
- Changing core monthly P&L formula (e.g. cash-profit vs billed-profit)
- Google Play / production hosting
- Regenerating release keystore

---

## Cross-cutting acceptance criteria (all phases)

1. Existing DEMO and any real farm rows remain readable after migrations (expand-only / backfill).  
2. Backend financial tests for current P&L still pass until 11E accounting change is explicitly approved.  
3. Sync: no duplicate stock movements for one `operationId`.  
4. Android: install `-r` preserves local DB; Room migration from v5 succeeds.  
5. No production deploy; debug APK only for demos.  
6. Docs updated per phase (`PHASE_11B_…` reports).

---

## Appendix A — Current tech touchpoints (quick index)

| Area | Paths |
|------|-------|
| Schema | `backend/src/db/schema/*`, drizzle `0000`–`0009` |
| Care | `care-service.ts`, `sync-care-ops.ts`, `routes/care.ts` |
| Finance | `finance-service.ts`, `routes/finance.ts` |
| Period lock | `period-lock-service.ts`, `month-closing-service.ts` |
| Sync types | `sync-types.ts` |
| Android Room | `DairyFarmDatabase.kt` v5, `RoomMigrations.kt`, `CareEntities.kt` |
| Android sync | `SyncEngine.kt`, `CareRepository.kt` |
| Android care UI | `CareScreens.kt`, `CareNav.kt` |
| Shell nav | `DairyFarmAppShell.kt` |
| Demo | `docs/demo/DEMO_LOGIN.md`, `backend/scripts/seed-client-demo-farm.mjs` |

---

## Appendix B — Open decisions for the client / product owner

1. **Insufficient stock:** hard block vs Owner override vs allow negative?  
2. **P&L recognition:** confirm **purchase-date expense** (recommended) vs consumption COGS.  
3. **Period lock on consumptions:** yes/no?  
4. **Employees:** may they backdate? see other staff’s activities?  
5. **Import:** which years of history and which modules (stock only vs full ledger)?  
6. **Feed types:** migrate in place vs parallel inventory catalog?

---

## Stop

This document is the Phase 11A deliverable. **No implementation has been started.**  

Await approval of scope, accounting decisions (Appendix B), and phase order (11B→11F) before any migrations or code.
