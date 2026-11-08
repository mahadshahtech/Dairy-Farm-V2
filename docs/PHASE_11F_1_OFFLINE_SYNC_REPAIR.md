# Phase 11F.1 — Offline Sync Repair and Final QA

**Status:** **PASS**  
**Date:** 2026-11-01  
**Owner-testing recommendation:** **READY**  
**Device:** Vivo V2109 USB `15570475860001C` (wireless not assumed)  
**API:** `http://192.168.100.108:3010/` / local `127.0.0.1:3010`

---

## 1. Root cause

### 1A. Sticky Sync Attention (`inventory_item · upsert` / `version_conflict`)

**Product bug (confirmed).**

1. `InventoryItemFormViewModel.save()` called `InventoryRepository.saveItem()` **without** `expectedVersion`.
2. `saveItem` / `upsertCategory` treated the default `expectedVersion = 0` as the optimistic version on **updates**, so every edit of an already-synced item pushed `expectedVersion: 0`.
3. Server `assertVersion` correctly returned `conflict` / `version_conflict` with the live server version.
4. Conflict receipts are sticky keyed by `operationId`. Android “Retry needs attention” only flipped outbox status to `PENDING` **with the same `operationId`**, so the server replayed the cached conflict forever.
5. `dueOperations` also selected `NEEDS_ATTENTION` rows, so every Sync now re-pushed the broken ops.

This matches Phase 11F hardware evidence (Attention 2) and is **not** legitimate concurrent multi-device editing.

### 1B. Phase 11F “offline mutation failed” (Pending stayed 0)

**Primarily QA automation**, not a broken outbox path.

- Expense / inventory Compose fields often did not retain `adb shell input text` values; `KEYCODE_BACK` after fills dismissed the form.
- Connectivity Offline → Online **did** work on the Sync screen.
- The Room outbox + `saveExpenseOffline` / `createOfflineProbe` / inventory movement enqueue paths were already correct; Sync probe is the intentional offline proof module.

Phase 11F.1 re-verified offline with USB ADB + airplane: **Pending 1** while offline, then reconnect sync → **exactly one** server `sync_probes` row.

---

## 2. Code changes

| File | Change |
|------|--------|
| `android/.../InventoryRepository.kt` | `resolveExpectedVersion()` — updates use local `serverVersion` when caller passes default `0` |
| `android/.../InventoryViewModels.kt` | Item form passes `existing?.serverVersion` into `saveItem` |
| `android/.../SyncDao.kt` | `dueOperations` = **PENDING only** (no auto-push of `NEEDS_ATTENTION`); add `listNeedsAttention()` |
| `android/.../SyncProbeRepository.kt` | `retryNeedsAttention` **rebases** `version_conflict`: mark old op `DONE` (`superseded_rebased`), insert **new** `operationId` with `expectedVersion = serverVersion`, bump local entity version baseline |
| `android/.../OutboxRoomTest.kt` | Assert conflicts are not auto-due; listNeedsAttention coverage |
| `android/.../VersionConflictRebaseTest.kt` | **New** — documents rebase → new PENDING op with server expectedVersion |

No DB wipe, no uninstall, no silent discard of payloads, no stock ledger changes. Idempotency preserved (new `operationId` for rebased retries; receipts for old IDs remain inert).

Demo APK refreshed: `docs/demo/DairyFarm-V2-client-demo-debug.apk` (install `-r` preserves data).

---

## 3. Automated tests

| Suite | Result |
|-------|--------|
| `sync.test.ts` | **5/5 PASS** |
| `phase11b-inventory.test.ts` | **4/4 PASS** |
| `phase11c-care-inventory.test.ts` | **9/9 PASS** |
| `phase11d-owner-visibility.test.ts` | **8/8 PASS** |
| `phase11e-daily-finance.test.ts` | **6/6 PASS** |
| `phase5-finance.test.ts` | **3/3 PASS** |
| `:app:testDebugUnitTest` (incl. Outbox + rebase) | **PASS** |
| `:app:assembleDebug` | **PASS** |

---

## 4. Device verification

Screenshots: `docs/demo/screenshots/phase11f1/`

| Check | Result | Evidence |
|-------|--------|----------|
| Install `-r` preserves session/data | **PASS** | Demo Owner still logged in |
| Attention before repair build | version_conflict × inventory_item | `01_sync_before_retry.png` |
| Retry needs attention after fix | **PASS** — Queue clear, Attention Synced | `02_sync_after_retry.png` |
| Airplane Offline connectivity | **PASS** | `06` / probe flow |
| Offline mutation → Pending ≥ 1 | **PASS** | `11_probe_saved_pending.png` — Pending **1**, `SAVED_OFFLINE` |
| Reconnect + Sync now | **PASS** | `13_after_resync.png` — Pending **0**, Queue clear |
| Server exactly one op | **PASS** | `sync_probes` count 0→**1** (`8503595e-…`, version 1) |
| Stock unchanged | **PASS** | Cottonseed **85**, Oxytet **35** |
| No leftover Attention from test | **PASS** | Final clear / probe `SYNCED · v1` |
| Milk sale date picker | **PASS** | `21_sale_form.png`, `22_sale_datepicker.png` |
| Payment date picker | **PASS** | `23_payment_form.png`, `24_payment_datepicker.png` |
| Date retained after Select | **PASS** | `25_payment_date_applied.png` — `01-Nov-2026` / `2026-11-01` |
| Farm timezone display | **PASS** | Home — `Farm timezone · Asia/Karachi` (`18` / `28`) |

---

## 5. Remaining limitations

1. Compose `adb input text` remains unreliable for some expense fields; prefer Sync probe or Espresso for automated offline expense entry.
2. Airplane mode still kills **wireless** ADB; use **USB** for offline hardware runs.
3. Superseded conflict receipts remain on the server (harmless); they are not deleted (safe, no wipe).
4. No web/PWA, deploy, historical import, or signing-key changes.

---

## 6. Verdict

**PASS** for Phase 11F.1.  
**READY** for farm-owner personal testing with the repaired debug APK.

**STOP.** Do not begin web development, deployment, or historical imports.
