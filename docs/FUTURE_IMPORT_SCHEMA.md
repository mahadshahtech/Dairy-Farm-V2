# Future Historical Excel Import Schema (Deferred)

**Status:** Not implemented in V1. Documented now so export columns stay stable and a later import does not require expensive migrations.

## Principles

- Export and future import share the same canonical column names.
- All money and quantity fields are decimal strings (not floats), e.g. `170.00`, `7.50`.
- Dates use `YYYY-MM-DD` (farm timezone applied at import time).
- External rows map into existing tables via `farm_id` after Owner authentication.
- Import is Owner-only, idempotent on a client-provided `external_key` per row type.

## Planned sheets / CSV files

| File | Target table (future) | Key columns |
|------|------------------------|-------------|
| `customers.csv` | `customers` | `external_key`, `name`, `phone`, `default_rate`, `status` |
| `milk_sales.csv` | `milk_sales` | `external_key`, `customer_external_key`, `sale_date`, `litres`, `rate`, `amount`, `sale_type` (`CASH`\|`CREDIT`) |
| `customer_payments.csv` | `customer_payments` | `external_key`, `customer_external_key`, `paid_on`, `amount`, `method` |
| `expenses.csv` | `expenses` | `external_key`, `category`, `item`, `expense_date`, `quantity`, `unit`, `rate`, `amount` |
| `cattle.csv` | `cattle` | `external_key`, `tag`, `name`, `breed`, `dob`, `status` |
| `milk_productions.csv` | `milk_productions` | `external_key`, `cattle_external_key`, `production_date`, `morning_l`, `afternoon_l`, `evening_l` |

## Notes for Phase 8+ exports

When implementing Excel/CSV exports, prefer these column names so a future importer can round-trip client spreadsheet history with minimal mapping UI.
