# Phase 8 Completion Report — Reports, Statements & Invoices

**Project:** DairyFarm V2  
**Phase:** 8 (customer statements, milk-sale invoices, Excel/PDF exports, Android Reports hub)  
**Report date:** 2026-10-23  
**Versions:** backend `0.9.0`, Android `0.9.0-phase8`

---

## 1. Files created/modified

### Backend

| Path | Role |
|------|------|
| `backend/drizzle/0007_reports_invoices.sql` | Migration: `sales_invoices`, `farm_invoice_sequences` |
| `backend/drizzle/meta/_journal.json` | Journal entry for `0007_reports_invoices` |
| `backend/src/db/schema/reports.ts` | Drizzle schema for invoices and per-farm monthly sequences |
| `backend/src/db/schema/index.ts` | Re-exports `reports` schema |
| `backend/src/routes/reports.ts` | REST: report types, statement, invoices, XLSX/PDF export |
| `backend/src/app.ts` | Registers `registerReportsRoutes` |
| `backend/src/services/statement-service.ts` | Server-side customer statement builder |
| `backend/src/services/invoice-service.ts` | Idempotent invoice create/get per milk sale |
| `backend/src/services/report-export-service.ts` | Excel/PDF generators; report-type permission gates |
| `backend/src/lib/spreadsheet-safe.ts` | `sanitizeSpreadsheetCell` (formula injection guard) |
| `backend/src/services/permissions.ts` | `assertCanExportReports` |
| `backend/tests/phase8-reports.test.ts` | Vitest: statements, invoices, exports, permissions |
| `backend/package.json` | Version `0.9.0` |

### Android

| Path | Role |
|------|------|
| `android/app/src/main/java/com/dairyfarm/app/ui/reports/ReportsNav.kt` | Reports navigation graph |
| `android/app/src/main/java/com/dairyfarm/app/ui/reports/ReportsScreens.kt` | Hub, Excel/PDF export, statements, history, invoice-from-sale; `ReportsViewModel` |
| `android/app/src/main/java/com/dairyfarm/app/data/sync/ReportsApi.kt` | Retrofit bindings for `/v1/reports/*` |
| `android/app/src/main/java/com/dairyfarm/app/data/sync/ReportsRepository.kt` | Downloads, farm-scoped `exports/{farmId}`, FileProvider share, local statement |
| `android/app/src/main/java/com/dairyfarm/app/domain/LocalStatementBuilder.kt` | Offline statement totals (mirrors server balance rules) |
| `android/app/src/main/java/com/dairyfarm/app/ui/shell/DairyFarmAppShell.kt` | More → **Reports** entry (`reports_hub`) |
| `android/app/src/main/java/com/dairyfarm/app/di/AppModule.kt` | `provideReportsApi` |
| `android/app/src/main/java/com/dairyfarm/app/data/sync/CattleApi.kt` | `downloadPhoto` (`GET v1/cattle/{id}/photo`) |
| `android/app/src/main/java/com/dairyfarm/app/data/sync/CattleRepository.kt` | `downloadAndCachePhoto`, `downloadMissingPhotos`; `filesDir/cattle_photos/{farmId}` |
| `android/app/src/main/java/com/dairyfarm/app/data/sync/SyncEngine.kt` | Post-sync `downloadMissingPhotos` |
| `android/app/src/main/java/com/dairyfarm/app/ui/cattle/CattleScreens.kt` | Profile triggers photo download/cache |
| `android/app/src/main/AndroidManifest.xml` | `FileProvider` for shared export files |
| `android/app/src/main/res/xml/file_paths.xml` | `exports/` and `cattle_photos/` under app `filesDir` |
| `android/app/build.gradle.kts` | `versionName = "0.9.0-phase8"` |
| `android/app/src/test/java/com/dairyfarm/app/domain/LocalStatementBuilderTest.kt` | Local statement + provisional flag |
| `android/app/src/test/java/com/dairyfarm/app/domain/FinanceCalculatorTest.kt` | Includes `provisionalWhenOfflinePending` |

---

## 2. Database migrations

- **`backend/drizzle/0007_reports_invoices.sql`** applied via project migrate workflow.
- **`sales_invoices`:** farm-scoped milk-sale invoice rows (amounts, payment status, optional `voided_at`).
- **`farm_invoice_sequences`:** per-farm, per-`year_month` counter for invoice numbering.
- **Uniqueness:** `(farm_id, invoice_number)`, `(farm_id, milk_sale_id)` — enforces one invoice per sale and unique numbers per farm.

---

## 3. Reporting endpoints

All routes in `backend/src/routes/reports.ts`; require JWT (`app.authenticate`) and active farm membership.

| Method | Path | Purpose |
|--------|------|---------|
| GET | `/v1/reports/types` | Lists allowed `xlsx` and `pdf` report type keys |
| GET | `/v1/reports/statement` | JSON customer statement (`customerId` + `yearMonth` or `fromDate`/`toDate`) |
| POST | `/v1/reports/invoices` | Body `{ milkSaleId }` — create or return existing invoice |
| GET | `/v1/reports/invoices/:id` | Invoice detail |
| GET | `/v1/reports/invoices/:id/pdf` | Invoice PDF attachment |
| GET | `/v1/reports/export.xlsx` | Query `reportType` + date/customer filters |
| GET | `/v1/reports/export.pdf` | Query `reportType` + optional `invoiceId` |

Binary responses use `Content-Disposition: attachment` and `Cache-Control: private, no-store`.

---

## 4. Customer statement calculations

Implemented in `backend/src/services/statement-service.ts` (server) and `LocalStatementBuilder.kt` (Android preview).

- **Opening balance:** sum of non-void, non-deleted **billed** milk sales before `fromDate` minus sum of **payments** before `fromDate`.
- **Period totals:** non-void sales/payments within `[fromDate, toDate]`; voided rows appear on server statement **lines** with zero billed/collected but are **excluded** from period and opening aggregates.
- **Closing balance:** `opening + period billed − period collected` (with `reconciliationCheck` on server).
- **Payments ≠ revenue:** statement `note` and UI copy treat collections as cash inflow, distinct from sales revenue.

---

## 5. Invoice numbering strategy

- Format **`INV-YYYYMM-####`** (four-digit sequence), allocated from `farm_invoice_sequences` per farm and calendar month (farm timezone for issue date).
- **Unique per farm** via index `sales_invoices_farm_number_uidx`.
- **One invoice per milk sale:** `POST /v1/reports/invoices` is **idempotent** — repeat calls return the same `invoiceNumber` (`sales_invoices_farm_sale_uidx`).
- Voided sales cannot be invoiced; voided invoices are not returned as active records.

---

## 6. Excel/PDF report types

From `report-export-service.ts` (`GET /v1/reports/types`):

**XLSX (`reportType`):** `milk_sales`, `customer_balances`, `expenses`, `expense_categories`, `pnl`, `cattle`, `milk_production`, `feed_consumption`, `veterinary`, `breeding`, `customer_statement`.

**PDF (`reportType`):** `financial_summary`, `pnl`, `milk_sales`, `expenses`, `milk_production`, `cattle_performance`, `customer_statement`, `invoice` (also dedicated `GET .../invoices/:id/pdf`).

User-controlled text in spreadsheets passes through **`sanitizeSpreadsheetCell`** (`backend/src/lib/spreadsheet-safe.ts`).

---

## 7. Android screens and sharing

- **Entry:** More tab → **Reports** (visible when role is `OWNER` or `reportsExport` permission is true).
- **Screens** (`ReportsNav.kt`): hub, Excel export, PDF export, customer statements, export history, invoice-from-sale (`invoice/{saleId}`).
- **Downloads:** saved under private `filesDir/exports/{farmId}/`.
- **Share:** `ReportsRepository.shareFile` → `FileProvider` (`${applicationId}.fileprovider`) + `ACTION_SEND`.
- **Local statements:** “Preview local (provisional if pending sync)” with **PROVISIONAL** banner when outbox has pending/attention items; authoritative PDF/XLSX buttons require online server.

**Cattle photos (Phase 7 gap closed):** `CattleApi.downloadPhoto`, `CattleRepository.downloadAndCachePhoto`, `SyncEngine` → `downloadMissingPhotos`; cache path `filesDir/cattle_photos/{farmId}/`.

---

## 8. Offline reporting behavior

- **Offline / local-only:** customer statement **preview** from Room (`LocalStatementBuilder`); marked provisional when sync outbox is non-empty.
- **Online required:** all **XLSX** and **PDF** exports (including customer statement downloads and invoice PDF generation) call the backend; failures surface “retry when online” messaging.
- Export files already on disk remain in **Export history** and can be re-shared without a new network call.

---

## 9. Security controls

- **Authentication:** all `/v1/reports/*` routes require bearer JWT and farm membership resolution.
- **`reportsExport`:** enforced server-side via `assertCanExportReports` on statement, invoice, and export paths; mirrored on Android before export actions.
- **Report-type scoping:** exports additionally require the relevant view permissions (e.g. `milkSalesView`, `expensesView`, `cattleView`) per report type.
- **Farm isolation:** queries keyed by authenticated `farmId`; tests cover cross-farm denial patterns.
- **Spreadsheet safety:** formula-prefix sanitization on exported cells.
- **Attachments:** no public URLs; private cache headers on generated files.
- **Android storage:** exports and cattle photos stay under app-private `filesDir`, farm-scoped subfolders.

---

## 10. Automated tests

| Suite | Result |
|-------|--------|
| Backend Vitest (all suites) | **46/46 passed**, including `backend/tests/phase8-reports.test.ts` |
| Backend `tsc` | **Passed** |
| Database migrate | **Applied** (includes `0007_reports_invoices`) |
| Android `testDebugUnitTest` | **BUILD SUCCESSFUL** (e.g. `LocalStatementBuilderTest`, `FinanceCalculatorTest.provisionalWhenOfflinePending`) |

---

## 11. APK build status

**`:app:assembleDebug` — BUILD SUCCESSFUL** (`versionName` `0.9.0-phase8`).

- Android unit tests completed successfully.
- **`assembleDebug` executed separately** from unit tests (not chained in the same Gradle invocation).
- Debug artifact present: `android/app/build/outputs/apk/debug/app-debug.apk` (built 2026-10-23).

---

## 12. Device E2E results or limitations

- **`adb` not available / no devices attached** — device or emulator E2E for Reports export, share intent, and invoice PDF flow was **not verified**.
- **Device-level E2E success is not claimed.**

---

## 13. Known issues

- Customer statement screen uses **manual customer ID entry** (no customer picker yet).
- **Local statement preview** shows summary totals only (not full line-by-line void detail like the server JSON).
- Provisional local balances can **diverge from server** until outbox sync completes.
- Phase 7 carryover: runtime **POST_NOTIFICATIONS** (API 33+) not validated on hardware.
- **`backend/drizzle/meta/0007_snapshot.json`** not present (journal + SQL migration only).

---

## 14. Readiness for Phase 9

**Phase 8 is complete** for server statements/invoices/exports, permission enforcement, Android Reports hub, offline statement preview, cattle photo download/cache, and automated verification above.

**Do not start Phase 9** without explicit approval.

---

*End of Phase 8 completion report.*
