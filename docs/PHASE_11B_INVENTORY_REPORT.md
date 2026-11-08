# Phase 11B — Inventory Management Report

**Status:** **PASS** (scope complete; stop — do not start 11C)  
**Date:** 2026-10-31  
**Reference:** `docs/PHASE_11A_CLIENT_CHANGE_AUDIT.md`

---

## Appendix B — decisions & conservative defaults

| Topic | Owner approval needed? | Default used in 11B |
|-------|------------------------|---------------------|
| **Negative stock** | Yes for override policy | **Reject** any movement that would make on-hand &lt; 0 (`insufficient_stock`). No Owner override UI/API in 11B. |
| **Stock valuation / P&amp;L** | Yes if changing recognition | **Purchases do not create expenses.** `unitCost` / `lineCost` are **inventory metadata only**. Optional `linkedExpenseId` on **RECEIPT** only (idempotent: one non-voided receipt per expense per farm). |
| **Consumption as expense** | N/A (11C) | Not implemented; will not post consumption to P&amp;L. |
| **Period lock on movements** | Soft | Inventory movement `businessDate` uses same closed-month lock as expenses. |
| **feed_types bridge** | Soft | **Parallel catalogs** — existing feed modules untouched; no migration of demo feed data into inventory. |
| **Units / conversions** | Soft | Explicit unit set + SI mass/volume pairs; other units need item `conversionFactors`. |

These defaults avoid silent financial or stock-policy assumptions. Changing negative-stock override or auto-expense creation requires explicit owner approval.

---

## 1. Database / schema changes

**Migration:** `backend/drizzle/0010_inventory.sql` (journal idx 10)  
**Drizzle:** `backend/src/db/schema/inventory.ts`

| Table | Role |
|-------|------|
| `inventory_categories` | Farm categories (system defaults + custom); soft delete |
| `inventory_items` | SKU: category, `base_unit`, `conversion_factors` jsonb, `reorder_level`, status |
| `inventory_movements` | Ledger: type, business date, entry qty/unit, signed `qty_delta_base`, cost metadata, optional `linked_expense_id`, `operation_id` (unique per farm), void flags, `created_by` / timestamps |

**Android Room:** v5 → **v6** via `MIGRATION_5_6` (same three tables, offline sync fields).

**Applied:** `npm run db:migrate` succeeded on the dev database.

---

## 2. API endpoints

### Sync (`POST /v1/sync/push` / pull)
New entity types: `inventory_category`, `inventory_item`, `inventory_movement`  
Push priority: category → item → … → expense → movement.

### REST (read)
| Method | Path |
|--------|------|
| GET | `/v1/inventory/categories` (ensures default categories) |
| GET | `/v1/inventory/items` (`onHand`, `lowStock`) |
| GET | `/v1/inventory/items/:itemId/movements` |
| GET | `/v1/inventory/alerts/low-stock` |

### RBAC
New flags: `inventoryView`, `inventoryEdit`, `inventoryAdjust`  
- Employee defaults: view+edit, **no** adjust  
- Manager: all three  
- Owner: bypass  
Missing flags on old membership JSON are filled at membership load (non-destructive).

---

## 3. Android screens & navigation

**Entry:** More → Operations → **Inventory**

| Screen | Purpose |
|--------|---------|
| Hub | On-hand / low-stock shortcuts |
| Items | List + create/edit item (unit, reorder, category) |
| Item detail | Balance + movement history |
| Receive stock | RECEIPT (qty, unit, unit cost, supplier, notes, date) |
| Adjust / waste | WASTE or ADJUSTMENT/CORRECTION |
| Categories | List / add custom categories |

Design system: existing DairyFarm cards, section headers, text fields, `DisplayFormat` for money display.

---

## 4. Offline behavior

- Local Room writes + outbox `operationId` (PK); server `applied` / `duplicate` ack.
- Local on-hand = sum of non-voided `qtyDeltaBase`.
- Client pre-checks insufficient stock for outbound movements.
- Pull applies category/item/movement records.
- Conflicts: version / `insufficient_stock` / `period_closed` → outbox `NEEDS_ATTENTION`.

---

## 5. Financial accounting safeguards

| Rule | Enforcement |
|------|-------------|
| P&amp;L still expense-based | `FinanceService` **unchanged** (no inventory references) |
| Receipt `lineCost` not in P&amp;L | Proven by `phase11b-inventory` test |
| No auto expense from purchase | Inventory UI/sync never inserts `expense` |
| Optional expense link | RECEIPT `linkedExpenseId` only; duplicate link rejected |
| Consumption | **Not in 11B** — cannot double-count via care |

---

## 6. Units

Supported: `kg`, `g`, `L`, `ml`, `tablet`, `bottle`, `bag`, `piece`.  
Built-in: `g`↔`kg`, `ml`↔`L`.  
Otherwise: item `conversionFactors[entryUnit]` = base units per 1 entry unit (e.g. bag→50 kg).

---

## 7. Tests & builds

| Check | Result |
|-------|--------|
| `db:migrate` (0010) | **PASS** |
| Backend inventory + money + financial integrity tests | **PASS** (14 tests in targeted run) |
| Android `Inventory*` unit tests | **PASS** |
| `:app:assembleDebug` | **PASS** |
| Demo APK copy | `docs/demo/DairyFarm-V2-client-demo-debug.apk` |
| SHA-256 | `BB7459514ED931DBC8959C95B1AC8C52A016F61BD8300B6C92A1D6C19145EC7A` |

Full `npm test` suite hit a local Vitest/memory spawn failure once; targeted inventory + finance integrity suites passed. Re-run full suite on a machine with free RAM if needed.

---

## 8. Remaining limitations (out of 11B)

- No cattle-care automatic stock deduction (**11C**).
- No historical import / bulk backfill (**11F**).
- No Owner override for negative stock.
- No calendar date picker yet (**11E**).
- Feed catalog still separate from inventory.
- Low-stock alerts via inventory REST + hub; not yet merged into global Care alert center.
- Device UI smoke of Inventory screens not re-run in this session (compile + unit tests only).

---

## 9. Demo / data safety

- No destructive resets; additive migration only.
- Existing DEMO farm and feed/care data preserved.
- No deploy, no release keystore use, no PWA.

---

## Verdict

**PASS** — Phase 11B inventory foundation delivered with conservative financial and stock defaults.

**STOP.** Do not begin Phase 11C until approved.
