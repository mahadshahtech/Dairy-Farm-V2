# Phase 7 Completion Report — Livestock Care, Smart Alerts & Cattle Photos

**Project:** DairyFarm V2  
**Phase:** 7 (Feed, Veterinary, Breeding, Smart Alerts, cattle photo pipeline)  
**Report date:** 2026-10-23  

---

## 1. Files created/modified

### Backend

| Path | Role |
|------|------|
| `backend/drizzle/0006_care_alerts.sql` | PostgreSQL migration: feed, health, breeding, alert prefs/states |
| `backend/drizzle/meta/0006_snapshot.json` | Drizzle snapshot for migration 0006 |
| `backend/drizzle/meta/_journal.json` | Journal entry for `0006_care_alerts` |
| `backend/src/db/schema/care.ts` | Drizzle schema: `feed_types`, `feed_consumptions`, `health_events`, `breeding_events`, `farm_alert_preferences`, `farm_alert_states` |
| `backend/src/db/schema/index.ts` | Re-exports `care` schema |
| `backend/src/lib/breeding-dates.ts` | Shared gestation / pregnancy-check date helpers |
| `backend/src/services/care-service.ts` | Read APIs for feed types, consumptions (incl. monthly summary), health, breeding |
| `backend/src/services/alert-service.ts` | Computed alerts, read/dismiss state, farm alert preferences |
| `backend/src/services/sync-care-ops.ts` | Sync push handlers for care entity types |
| `backend/src/services/sync-service.ts` | Routes care ops through sync push |
| `backend/src/services/sync-types.ts` | Entity types: `feed_type`, `feed_consumption`, `health_event`, `breeding_event` |
| `backend/src/services/sync-serializers.ts` | Serialization for care entities (and cattle photo fields) |
| `backend/src/services/permissions.ts` | `feedEdit` / `healthEdit` / `breedingEdit` view and edit guards |
| `backend/src/routes/care.ts` | REST: feed, health, breeding lists; alerts list/status/preferences |
| `backend/src/app.ts` | Registers `registerCareRoutes` |
| `backend/src/routes/cattle.ts` | `POST` / `GET` `/v1/cattle/:id/photo` (auth + farm scope) |
| `backend/src/services/cattle-service.ts` | Photo store/serve under private upload root |
| `backend/tests/phase7-care.test.ts` | Vitest: care sync, alerts, permissions, photo upload/GET |

### Android

| Path | Role |
|------|------|
| `android/app/src/main/java/com/dairyfarm/app/data/local/DairyFarmDatabase.kt` | Room **v5**; care entities + DAOs |
| `android/app/src/main/java/com/dairyfarm/app/data/local/RoomMigrations.kt` | `MIGRATION_4_5` (care tables + `local_alert_states`) |
| `android/app/src/main/java/com/dairyfarm/app/data/local/entity/CareEntities.kt` | Room entities for feed, health, breeding, alert state |
| `android/app/src/main/java/com/dairyfarm/app/data/local/dao/BusinessDao.kt` | DAOs incl. care tables and `pendingPhotoUploads` |
| `android/app/src/main/java/com/dairyfarm/app/data/sync/CareRepository.kt` | Local CRUD, outbox enqueue, alerts API, `AlertCalculator` integration |
| `android/app/src/main/java/com/dairyfarm/app/data/sync/SyncEngine.kt` | Pull/apply care records; post-sync `uploadPendingPhotos` |
| `android/app/src/main/java/com/dairyfarm/app/data/sync/SyncApiModels.kt` | `SyncEntities` constants for care types |
| `android/app/src/main/java/com/dairyfarm/app/data/sync/CattleRepository.kt` | Private `filesDir/cattle_photos/` copy; gated photo upload |
| `android/app/src/main/java/com/dairyfarm/app/data/sync/CattleApi.kt` | Cattle REST incl. `POST v1/cattle/{id}/photo` |
| `android/app/src/main/java/com/dairyfarm/app/domain/BreedingDates.kt` | Defaults: 280 / 30 / 21 days |
| `android/app/src/main/java/com/dairyfarm/app/domain/AlertCalculator.kt` | On-device alert computation (mirrors server rules) |
| `android/app/src/main/java/com/dairyfarm/app/notifications/AlertNotifier.kt` | Notification channel; URGENT + UNREAD dedupe |
| `android/app/src/main/java/com/dairyfarm/app/ui/care/CareNav.kt` | Care navigation graph |
| `android/app/src/main/java/com/dairyfarm/app/ui/care/CareScreens.kt` | Hub, feed, health, breeding, alerts, preferences UI + `CareViewModel` |
| `android/app/src/main/java/com/dairyfarm/app/ui/shell/DairyFarmAppShell.kt` | More → Livestock care / Smart alerts entry routes |
| `android/app/src/main/java/com/dairyfarm/app/ui/cattle/CattleNav.kt` | Profile → per-cattle health/breeding screens |
| `android/app/src/main/java/com/dairyfarm/app/ui/cattle/CattleScreens.kt` | Cattle form photo attach; profile health/breeding actions |
| `android/app/src/main/java/com/dairyfarm/app/di/AppModule.kt` | `CareApi` Retrofit binding |
| `android/app/src/test/java/com/dairyfarm/app/domain/AlertCalculatorTest.kt` | Unit tests for alert rules |
| `android/app/src/test/java/com/dairyfarm/app/domain/BreedingDatesTest.kt` | Unit tests for breeding date defaults |
| `android/app/src/test/java/com/dairyfarm/app/data/local/RoomMigrationTest.kt` | Migration 4→5 preserves cattle/sync state |

---

## 2. Database and Room migrations (0006_care_alerts.sql, MIGRATION_4_5 / Room v5)

**PostgreSQL (`0006_care_alerts.sql`):**

- New tables: `feed_types`, `feed_consumptions`, `health_events`, `breeding_events`, `farm_alert_preferences`, `farm_alert_states`.
- Indexes on farm/date/cattle fields; unique `(farm_id, alert_key)` on `farm_alert_states`.
- Defaults on `farm_alert_preferences`: gestation **280**, pregnancy check **+30**, heat cycle **21**, plus lead days and production thresholds.
- `health_events.linked_expense_id` optional FK to `expenses` (no automatic expense creation from feed).

**Android Room:**

- Database version bumped to **5** in `DairyFarmDatabase.kt`.
- `MIGRATION_4_5` creates local mirrors: `feed_types`, `feed_consumptions`, `health_events`, `breeding_events`, `local_alert_states` (with unique `farmId` + `alertKey`).
- `RoomMigrationTest` verifies 4→5 migration preserves existing cattle and sync cursor.

---

## 3. Feed workflows

- **Catalog:** Feed types (name, category, unit, optional unit cost, status) via sync `feed_type` upsert/void; REST list at `GET /v1/feed-types`.
- **Consumption:** Daily/group or per-cattle consumption via sync `feed_consumption`; optional `estimatedCost` derived from catalog pricing on read APIs—not from expense ledger.
- **Reporting:** `GET /v1/feed-consumptions` with filters; monthly rollup at `GET /v1/feed-consumptions/monthly/:yearMonth`.
- **Android:** `FeedManagementScreen` in care hub; edits require `feedEdit` (Owner bypasses permission flags).
- **Expenses:** Recording feed consumption **does not** auto-create expense rows. Purchased feed remains a separate expense workflow (Phase 4/5).

---

## 4. Health and veterinary workflows

- **Records:** Sync entity `health_event` — types such as vaccination/treatment; fields include title, diagnosis, medication, dosage, veterinarian, notes, `treatmentCost`, optional `linkedExpenseId`, `followUpDate`, `nextDueDate`.
- **Costs:** `treatmentCost` is stored on the health event; `linkedExpenseId` may reference an existing expense when the user links one—sync does **not** post a duplicate expense automatically.
- **REST:** `GET /v1/health-events?cattleId=` for farm-scoped history.
- **Android:** `HealthHistoryScreen` (care hub or cattle profile filter); mutations gated by `healthEdit`.

---

## 5. Breeding workflows (gestation 280, pregnancy check +30, heat 21)

- **Events:** Sync `breeding_event` — heat, insemination, pregnancy check, calving, etc.
- **Derived dates (server + Android):** On breeding/insemination-style events, `expectedCalvingDate` = event date **+ gestation days** (default **280**); `pregnancyCheckDueDate` = event date **+ 30** days. Configurable per farm via alert preferences.
- **Heat reminders:** Last `HEAT` event + **21**-day cycle (default) drives `BREEDING_REMINDER` alerts.
- **Shared logic:** `backend/src/lib/breeding-dates.ts`, `android/.../BreedingDates.kt`.
- **Android:** `BreedingTimelineScreen`; auto-filled dates on save in `CareRepository.saveBreedingEvent`.

---

## 6. Smart alert rules

**Rule types (computed, not diagnoses):**

| Type | Source |
|------|--------|
| `UPCOMING_VACCINATION` / `OVERDUE_VACCINATION` | Health `nextDueDate` |
| `VET_FOLLOW_UP` / `OVERDUE_FOLLOW_UP` | Health `followUpDate` |
| `PREGNANCY_CHECK` / `OVERDUE_PREGNANCY_CHECK` | Breeding `pregnancyCheckDueDate` |
| `EXPECTED_CALVING` | Breeding `expectedCalvingDate` |
| `BREEDING_REMINDER` | Heat cycle from last `HEAT` event |
| `MISSING_PRODUCTION` | Active cattle without production in lookback window |
| `PRODUCTION_DROP` | Yesterday vs trailing average vs threshold |

- **Disclaimer:** All alerts include operational reminder text—**not veterinary diagnoses** (`AlertService.DISCLAIMER` / `AlertCalculator.DISCLAIMER`).
- **Dedupe:** Stable `alertKey` per condition; server `farm_alert_states` and Android `local_alert_states` persist status.
- **Read / dismiss:** `POST /v1/alerts/status` with `UNREAD` | `READ` | `DISMISSED`; dismissed keys excluded from default list.
- **Local notifications:** `AlertNotifier` posts Android notifications for **URGENT** + **UNREAD** alerts once per key (SharedPreferences dedupe).

---

## 7. Android screens (More → Livestock care / Smart alerts; Cattle profile health/breeding; CareNav routes)

- **More hub** (`DairyFarmAppShell.kt`): **Livestock care** → `care_hub`; **Smart alerts** → `care_alerts` entry.
- **CareNav routes:** `care_hub`, `care_feed`, `care_health`, `care_health/{cattleId}`, `care_breeding`, `care_breeding/{cattleId}`, `care_alerts`, `care_prefs`.
- **Cattle profile:** Buttons **Health & veterinary** → `cattle_health/{id}`; **Breeding timeline** → `cattle_breeding/{id}` (`CattleNav.kt`).
- **Screens:** Feed management, health history, breeding timeline, alerts center (mark read / dismiss), alert preferences (Owner/Manager only).

---

## 8. Offline sync behavior

- Care mutations write to Room first, then enqueue `SyncOutboxEntity` with expected version; `SyncScheduler` triggers push.
- Entity types participate in standard pull cursor sync (`SyncEngine` apply handlers for all four care types).
- Conflicts mark local rows `NEEDS_ATTENTION` consistent with other domains.
- Alerts: primary list from **local** `AlertCalculator` over cached Room data; when online, `CareRepository.fetchRemoteAlerts()` may replace list with server-computed alerts; alert status changes sync via `POST /v1/alerts/status` when reachable.
- Alert preferences cached locally after `GET`/`PATCH`; breeding date overrides flow from prefs into local saves and calculator.

---

## 9. Photo reliability improvements

- **Private store:** Camera/gallery picks copied to app-private `context.filesDir/cattle_photos/{farmId}/{cattleId}.jpg` (`CattleRepository.copyPhoto`).
- **Upload gate:** `uploadPendingPhotos` runs after sync; skips until **`serverVersion > 0`** (cattle row exists on server).
- **Protected GET:** Backend `GET /v1/cattle/:id/photo` requires auth + cattle view permission; bytes served from farm-scoped storage (`cattle-service.ts`).
- **Upload confirm:** State transitions `PENDING` → `UPLOADING` → `UPLOADED` only after successful `POST` response with `photoObjectKey`; HTTP/errors → `FAILED`. Missing local file → `FAILED` without marking uploaded.
- **Android client gap:** `CattleApi` implements upload only; profile UI shows placeholder when remote key exists but no local cache—**GET photo download not yet wired on Android**.

---

## 10. Permissions and security

- **Care edits:** Sync and REST enforce `feedEdit`, `healthEdit`, `breedingEdit` via `permissions.ts`; view allowed with `cattleView` where applicable.
- **Employees:** Default permission JSON includes care flags (see membership schema); Phase 7 test verifies restricted employee cannot push care mutations when flags are false.
- **Alert preferences:** `PATCH /v1/alerts/preferences` restricted to **Owner** or **Manager**; Android `CareViewModel.canEditAlertPrefs()` matches.
- **Photos:** Upload requires cattle edit path + version match; cross-farm GET denied (covered in `phase7-care.test.ts`).

---

## 11. Tests and build results

| Check | Result |
|-------|--------|
| Backend `npm test` (incl. `phase7-care.test.ts`) | **42/42 passed** (10 files) |
| Backend `npx tsc --noEmit` | **Passed** |
| Backend `npm run db:migrate` | **Applied** (`0006_care_alerts`) |
| Android `:app:testDebugUnitTest` | **Passed** (incl. AlertCalculator, BreedingDates, Room 4→5) |
| Android `:app:assembleDebug` | **BUILD SUCCESSFUL** (`0.8.0-phase7`) |

**Device E2E:** Documented separately in §12—not claimed here.

---

## 12. Device E2E results or limitations

- `adb devices` listed **no emulator or physical device**.
- Full device workflow (register farm → cattle → offline milk → restart → sync → second session → conflict recovery) was **not executed**.
- **Device-level E2E success is not claimed.**

---

## 13. Known issues

- Android does not yet download remote cattle photos via `GET /v1/cattle/:id/photo` into local cache; profile shows a clear “on server / not cached” message when only `photoRemoteKey` is set.
- Offline vs online alert lists can diverge briefly until preference fetch and sync complete (both use the same documented rules).
- Local notifications require runtime `POST_NOTIFICATIONS` (API 33+); not validated on a real device.
- Feed consumption `estimatedCost` is catalog-derived and informational—never posted as an Expense.

---

## 14. Readiness for Phase 8

**Phase 7 is complete** for feed, veterinary, breeding, smart alerts, cattle photo upload/serve, offline sync, and automated verification above.

**Waiting for explicit approval before Phase 8.** Do not start Phase 8 without that approval.

---

*End of Phase 7 completion report.*
