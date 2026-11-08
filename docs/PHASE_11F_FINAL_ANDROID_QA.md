# Phase 11F — Final Android QA & Client-Demo Readiness

**Status:** **PASS** (closed by Phase 11F.1 repair)  
**Date:** 2026-11-01  
**Owner-testing recommendation:** **READY**  
**Follow-up:** `docs/PHASE_11F_1_OFFLINE_SYNC_REPAIR.md`

---

## Executive summary

Automated backend Phase 11B–11E + finance regression and Android unit/debug build **passed**. Hardware QA on Vivo V2109 verified inventory, care deductions (incl. insufficient stock + void), Farm Activity / cattle timelines, daily finance, month-closing gates, and calendar pickers.

Phase 11F initially closed **NOT READY** due to: sticky `inventory_item` `version_conflict` Attention, incomplete offline mutation proof, and missing milk-sale / payment picker screenshots. **Phase 11F.1** fixed optimistic-concurrency + conflict retry, proved offline outbox→server idempotency on device (USB + airplane), and completed the blocked picker checks. Demo install/data preserved (`adb install -r`).

---

## 1. Calendar UX polish (this phase)

| Screen | Change | Device |
|--------|--------|--------|
| Milk sale form | `FarmDatePickerField` + farm-TZ today | **PASS** (11F.1) |
| Daily milk sales filter | Calendar picker | Code in APK |
| Payment form | Calendar picker | **PASS** (11F.1) |
| Expense form | Calendar picker | **PASS** |
| Inventory receive / adjust | Calendar picker | **PASS** |

Farm timezone shown on dashboard: **Asia/Karachi**.

---

## 2. Automated regression

| Suite | Result |
|-------|--------|
| Phase 11B–11E + phase5 finance + sync (Vitest) | **PASS** (re-run in 11F.1) |
| `:app:testDebugUnitTest` | **PASS** |
| `:app:assembleDebug` | **PASS** |

---

## 3. Device session facts

| Field | Value |
|-------|--------|
| Device | Vivo V2109, Android 13 |
| Preferred link for offline QA | USB `15570475860001C` |
| Wireless | May change after airplane/DHCP; do not hard-code |
| API | `http://192.168.100.108:3010/` |
| Package | `com.dairyfarm.app.debug` |

---

## 4. Device verification matrix

| Area | Scenario | Result | Evidence |
|------|----------|--------|----------|
| **Setup** | Authorized device + preserved install | **PASS** | |
| **Setup** | Backend reachable | **PASS** | |
| **1. Inventory** | Categories / create / receipt / waste / low-stock | **PASS** | Phase 11F screenshots + server balances |
| **2. Care** | Feed/med/multi / insufficient / void restore | **PASS** | `74_insufficient_done.png`; voided movements |
| **3. Owner visibility** | Farm Activity / timelines / employee + dual time | **PASS** | `87`/`89`/`104` |
| **4. Daily finance** | P&L / revenue vs payments / feed-med summary | **PASS** | `95`/`96`/`97` |
| **5. Calendar** | Expense / finance / inventory / dashboard | **PASS** | |
| **5. Calendar** | Milk sale picker | **PASS** | `phase11f1/21–22` |
| **5. Calendar** | Payment picker + retained date | **PASS** | `phase11f1/23–25` |
| **6. Offline** | Offline→Online connectivity | **PASS** | |
| **6. Offline** | Mutation → Pending → reconnect → exactly-once server | **PASS** | `phase11f1/11`→`13`; `sync_probes` 0→1 |
| **7. Month closing** | Restriction / ack / pending-ops gate UX | **PASS** | `125`–`134` |
| **8. Server** | Stock balances | **PASS** | Cottonseed **85** / Oxytet **35** |
| **Defect** | Sync Attention `version_conflict` | **PASS** (fixed 11F.1) | `phase11f1/01`→`02` Queue clear |

---

## 5. Screenshots

- Phase 11F: `docs/demo/screenshots/phase11f/`
- Phase 11F.1: `docs/demo/screenshots/phase11f1/`

---

## 6. Demo APK

| Field | Value |
|-------|--------|
| Path | `docs/demo/DairyFarm-V2-client-demo-debug.apk` |
| SHA-256 | `42040A5779C61F3045A63769FD22F61EF7F42C1768A3F71FA5130E51FEC0A1FC` |
| Rebuild | **Yes** in Phase 11F.1 (version conflict + retry rebase) |
| Install | `adb install -r` (data preserved) |

Demo login: `docs/demo/DEMO_LOGIN.md`.

---

## 7. Remaining limitations

1. Prefer USB ADB when testing airplane-mode offline (wireless drops with airplane).
2. Some Compose fields are hard to drive via `adb input text`; Sync probe remains the reliable offline outbox smoke path.
3. No web/PWA, deploy, historical import, or signing-key work in this phase.

---

## Verdict

**PASS** for Phase 11F acceptance (via 11F.1).  
**APK: READY** for farm-owner personal testing.

**STOP.** Do not start another development phase from this QA gate.
