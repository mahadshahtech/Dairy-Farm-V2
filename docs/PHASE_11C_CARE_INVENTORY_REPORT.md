# Phase 11C — Care ↔ Inventory Integration Report

**Status:** **PASS** (scope complete; stop — do not start 11D)  
**Date:** 2026-10-31  
**Reference:** `docs/PHASE_11A_CLIENT_CHANGE_AUDIT.md`, `docs/PHASE_11B_INVENTORY_REPORT.md`

---

## Appendix B — decisions carried forward

| Topic | 11C enforcement |
|-------|-----------------|
| **Negative stock** | Reject (`insufficient_stock`); no Owner override |
| **Consumption as expense** | **Never** — CONSUMPTION does not post to P&amp;L |
| **Period lock** | Care activity `businessDate` uses same closed-month rules as inventory movements |
| **feed_types bridge** | Parallel — legacy feed/health screens unchanged; stock path is new **Stock feed / medication** |
| **Units** | Explicit entry qty/unit → base via SI pairs + item `conversionFactors` |

---

## 1. Database / schema changes

**Migration:** `backend/drizzle/0011_care_inventory.sql` (journal idx 11)

| Change | Role |
|--------|------|
| `care_activities` | Header: type (`FEED` / `MEDICATION`), `business_date`, optional `business_at`, notes, version, created/updated by, void/delete |
| `care_activity_lines` | Per animal × item: `entry_qty` / `entry_unit`, computed `qty_base`, optional `dosage_note`, sort order |
| `inventory_movements.activity_id` / `activity_line_id` | Links CONSUMPTION ledger rows to care lines |

**Android Room:** v6 → **v7** via `MIGRATION_6_7` (same tables + sync fields).

**Applied:** migration present; tests exercise schema via `createTestApp`.

---

## 2. Sync & API

### Sync (`POST /v1/sync/push` / pull)
- New entity: `care_activity` (upsert create; delete = void)
- Server creates **only** CONSUMPTION movements for activity lines (deterministic IDs via `stableCareConsumptionMovementId`)
- Standalone `inventory_movement` with `movementType: CONSUMPTION` → rejected (`consumption_via_care_only`)
- Idempotent: duplicate `operationId` → `duplicate` (no double deduct)
- Insufficient stock → reject whole activity (no partial lines / no activity row)

### REST
| Method | Path |
|--------|------|
| GET | `/v1/care/activities` (filters: type, cattle, date range) |
| GET | `/v1/care/activities/:id` |

### RBAC
Uses existing cattle-care edit permissions for `care_activity` push; farm-scoped reads return 404 cross-farm.

---

## 3. Behavior by requirement

### Feed
- Activity type `FEED`; items from inventory categories with slug `feed` (Vanda/silage/hay/custom as inventory SKUs).
- Lines: cattle, item, qty, unit; header: activity date/time, employee (`created_by`).
- Auto CONSUMPTION deduct; one movement per line.

### Medication
- Activity type `MEDICATION`; items from `medication` / `supplements`.
- Dosage captured as entry qty + unit + optional `dosageNote`; base qty via unit conversion (e.g. 500 ml → 0.5 L). Does **not** assume 1 dose = 1 bottle/tablet.

### Multi cattle / multi items
- One activity, many lines; each line is one cattle × one item × quantity.
- On-hand aggregates by item; per-animal amounts remain on lines (`entry_qty` vs summed stock delta).

### Offline-first
- Room write: activity + lines + provisional local CONSUMPTION + single outbox `care_activity` upsert.
- Sync ack: applied → synced; `insufficient_stock` → activity `NEEDS_ATTENTION` and **void provisional** local consumptions (care entry preserved, stock not silently left deducted).
- Status surface: pending / needs attention / synced on activity list.

### Audit / corrections
- `business_date` / `business_at` ≠ system `created_at`.
- `created_by` / `updated_by` preserved.
- Void (`delete` sync): voids activity, lines, and linked CONSUMPTION movements (history kept; not rewritten).

### Finance safety
- `FinanceService` unchanged; consumption creates no expense.
- Proven: P&amp;L `expenseTotal` unchanged after feed consumption test.
- Month-closing still blocks via inventory/care business date rules.

---

## 4. Android UI

**Entry:** Care → **Stock feed / medication** (`CareActivityFormScreen`)

- Choose FEED or MEDICATION
- Add one or more lines (cattle + inventory item + qty/unit; dosage note for medication)
- Recent activities with sync status tone
- Local insufficient-stock check before save

Legacy feed consumption / health event flows remain available and unmodified.

---

## 5. Tests & builds

| Check | Result |
|-------|--------|
| Backend `tests/phase11c-care-inventory.test.ts` | **PASS** (9/9) |
| — feed deduct | PASS |
| — multi-cattle / multi-item | PASS |
| — insufficient stock (no partial) | PASS |
| — duplicate operationId | PASS |
| — void restores stock | PASS |
| — medication ml→L | PASS |
| — P&amp;L unchanged | PASS |
| — CONSUMPTION via care only | PASS |
| — farm isolation | PASS |
| Android domain unit tests (`CareActivityStock` / `InventoryUnits`) | **PASS** |
| `:app:assembleDebug` | **PASS** |
| Demo APK | `docs/demo/DairyFarm-V2-client-demo-debug.apk` |
| SHA-256 | `EAB7AC20A232D429B525674B0B4DBE7523AAA74CEF377FF05AAAB9AACF3AEF02` |

---

## 6. Limitations / blocked tests

- **Device UI smoke** of Stock feed/medication not re-run on hardware in this session (compile + unit + backend API tests only).
- **Offline conflict end-to-end on device** (airplane mode → sync → insufficient_stock UI) not instrumented; covered by SyncEngine `NEEDS_ATTENTION` + `voidProvisionalConsumption` path and server reject tests.
- Legacy `feed_types` / `feed_consumption` **not** auto-migrated into inventory (parallel catalogs per 11B).
- No historical import / bulk backfill (**11F**).
- No edit-in-place of applied activities (void + re-create); corrections are void-based.
- Phase **11D**, web/PWA, and deployment **not** started.

---

## 7. Demo / data safety

- Additive migration only; no destructive resets.
- Existing DEMO farm and legacy care/feed data preserved.
- No deploy, no release keystore, no PWA.

---

## Verdict

**PASS** — Phase 11C inventory-linked care activities deliver automatic, idempotent stock deductions with offline outbox sync, void-based reversals, and no duplicate P&amp;L expenses.

**STOP.** Do not begin Phase 11D until approved.
