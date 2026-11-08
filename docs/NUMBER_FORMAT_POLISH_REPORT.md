# Number Format Polish — Pre-Client Demo

**Status:** Complete — stop for approval.  
**Date:** 2026-10-30  
**Scope:** Display-only formatting. No farm data changes, no release signing changes, no hosting changes, no API contract / financial-logic changes.

---

## Summary

Centralized Android display formatting via `DisplayFormat`, migrated major UI screens to `Rs.` + grouped amounts + trimmed litre decimals, updated PDF/Excel export presentation, rebuilt and installed the demo APK. Home dashboard verified on device before USB disconnect.

---

## Formatting rules

| Kind | Rule | Examples |
|------|------|----------|
| Milk / volume | Up to 3 dp, strip trailing zeros, thousands separators | `123.000` → `123 L`; `8.250` → `8.25 L`; `12.500` → `12.5 L` |
| Currency | Whole amounts: no decimals; otherwise exactly 2 dp; always `Rs.` prefix; thousands separators | `2125.00` → `Rs. 2,125`; `500.50` → `Rs. 500.50` |
| Counts | Whole numbers with grouping | `1250` → `1,250` |

Storage / sync / calculations still use `Money.money2` / `Money.volume3` (and backend `money2` / `volume3`) with full scale.

---

## Android

| Item | Detail |
|------|--------|
| API | `android/app/src/main/java/com/dairyfarm/app/domain/DisplayFormat.kt` |
| Unit tests | `android/app/src/test/java/com/dairyfarm/app/domain/DisplayFormatTest.kt` |
| UI wired | Home, Milk, Expenses, Finance, Reports, Cattle, Care, Month closing, previews; alert production-drop copy |
| Form inputs | Left as raw typed values (rates, litres, amounts) so users enter numbers without commas |

**Tests:** `:app:testDebugUnitTest` for `DisplayFormatTest` + `MoneyTest` — **PASS**

---

## Exports (backend display only)

| Surface | Change |
|---------|--------|
| Excel | Numeric columns written as **numbers** (`excelMoneyNumber` / `excelVolumeNumber`), not pre-formatted text |
| PDF / invoices | Human-readable `displayMoney` / `displayVolume` with `Rs.` where amounts are labeled |
| API storage helpers | `money2` / `volume3` unchanged |

**Tests:** `tests/money.test.ts`, `tests/phase8-reports.test.ts` — **PASS**

---

## Demo APK

| Item | Value |
|------|--------|
| Build | `:app:assembleDebug` **SUCCESS** |
| Primary | `android/app/build/outputs/apk/debug/app-debug.apk` |
| Handoff copy | `docs/demo/DairyFarm-V2-client-demo-debug.apk` |
| SHA-256 | `CC00B86350E658270C3E0A8F2B56A1549D5F75A03696B9982C3690E76427AF27` |
| Install | `adb install -r` **Success** on Vivo V2109 (then USB dropped) |
| Signing | Debug only — production keystore **not** used |

---

## Device verification

| Screen | Result |
|--------|--------|
| Home (DEMO farm) | **PASS** — `0 L`, `Rs. 0`, `Rs. -1,250`, `Rs. 3,050` (no `PKR`, no `.000` / `.00` on whole amounts) |
| Milk / Cattle / Finance | Install + code path ready; **USB disconnect** interrupted further UI dumps after Home |

Evidence dump: `docs/demo/ui-format-home.xml`

---

## Not changed

- Existing farm / DEMO sample row values in Postgres  
- Production signing credentials / USB backup  
- Hosting / domain  
- Backend financial calculation APIs (response scales still `money2` / `volume3`)

---

## Stop

Ready for client presentation after your approval of this polish. No further work until you say so.
