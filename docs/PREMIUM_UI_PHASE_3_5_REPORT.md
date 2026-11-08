# DairyFarm V2 — Phase 3.5 Report

**Status:** Ready for visual review — **not self-approved**  
**Date:** 2026-10-25  
**Device:** Vivo V2109  

Phase 3.5 improves navigation, iconography, Cattle empty/directory polish, production session visuals, and Reports hierarchy. Business logic, Room, sync, auth, and exports are unchanged.

---

## What changed

### 1. Center Home bottom navigation
- Order is now **Milk | Expenses | HOME | Cattle | More**.
- Home is an elevated forest-green circular farmhouse control with soft shadow and selection lift/scale (respects reduced motion).
- Side tabs use mint selection discs and animated tint.
- Safe-area: `navigationBarsPadding` + reserved overhang height so the FAB home does not clip.
- Routes and back stack behavior unchanged; start destination remains `home`.

### 2. Iconography
- New Compose nav set: `DairyFarmNavIcons` (Milk, Expenses, Farmhouse, Cattle, More).
- Bundled vectors in the APK:
  - `android/app/src/main/res/drawable/ic_nav_farmhouse.xml`
  - `android/app/src/main/res/drawable/ic_illust_cattle_empty.xml`
- Expanded `DairyFarmIconKind`: Analytics, Finance, Vet, Feed, Breeding, Team, Settings, SessionMorning / Afternoon / Evening with distinct pastel tiles.
- No emoji substitutes.

### 3. Cattle directory empty state
- Illustrated empty state (vector pasture + cattle), heading, short copy, primary **Add cattle** CTA.
- Search / status chips / FAB preserved.
- No fake cattle rows.

### 4–5. Production analytics & daily production
- Hub deduped: single **Go to** shortcut row (removed duplicate Open list).
- Daily sessions use distinct Morning (sun) / Afternoon (milk) / Evening (moon) cards via `SessionMetricCard`.
- Analytics session block uses the same session cards + real charts when litres exist.
- Empty copy remains honest (no fabricated series).

### 6. Reports
- Tall `ReportExportCard` rows for Excel and PDF with clear subtitles.
- Statements / history retained; export generation and share Intent unchanged.

### 7–8. Redundancy & motion
- Cattle hub no longer double-lists the same destinations.
- Nav and export cards use restrained press/selection animation with `rememberReducedMotion()`.

---

## Key files

| Area | Path |
|------|------|
| Bottom nav | `core/designsystem/.../PremiumBottomNav.kt` |
| Nav icons | `core/designsystem/.../DairyFarmNavIcons.kt` |
| Destinations | `app/.../shell/AppDestination.kt` |
| Icon tiles | `core/designsystem/.../DairyFarmIcons.kt` |
| Report cards / sessions | `core/designsystem/.../PremiumComponents.kt` |
| Cattle UI | `app/.../cattle/CattleScreens.kt` |
| Reports hub | `app/.../reports/ReportsScreens.kt` |
| Assets | `app/src/main/res/drawable/ic_*.xml` |
| Smoke tests | `Phase0SmokeTest.kt`, `Phase1AuthSmokeTest.kt` |

---

## Verification

| Check | Result |
|-------|--------|
| `:app:assembleDebug` | PASS |
| `:app:testDebugUnitTest` | PASS (nav order expectations updated) |
| Backend `npm test` (63) | PASS (earlier in session) |
| Device install | PASS |
| Assets in APK (`aapt`) | `ic_illust_cattle_empty`, `ic_nav_farmhouse` present |

### Screenshots
- `docs/screenshots/phase35_home_nav.png` — elevated center Home on Dashboard  
- `docs/screenshots/phase35_cattle_hub.png` — Cattle hub + Go to shortcuts + center Home  
- `docs/screenshots/phase35_cattle_directory.png` — directory / empty illustration (re-check after latest empty-state layout fix)  
- `docs/screenshots/phase35_daily_production.png` — distinct session cards  
- `docs/screenshots/phase35_production_analytics.png`  
- `docs/screenshots/phase35_reports.png` — Excel/PDF export cards  

APK: `android/app/build/outputs/apk/debug/app-debug.apk`

---

## Not verified / limitations

1. Dark theme visual pass for the elevated Home bar (code supports theme colors; not screenshot-verified this session).  
2. Keyboard / IME on production forms this session.  
3. Live Excel/PDF download + share on device.  
4. OEM notification shade occasionally overlays captures.  
5. More-menu Care / Team / Settings still use Material outline icons (not every module icon swapped).  
6. Cattle directory empty illustration (`ic_illust_cattle_empty`) is packaged in the APK and wired in `CattleListScreen`; device navigation to that screen was flaky during capture — please open Cattle → Directory / Add cattle once to confirm the illustration + CTA render.

---

## Dashboard visual-polish backlog (unchanged ownership)

- Hero/status-bar interplay when notification shade is expanded.  
- Quick actions section still partially below fold on small heights.  
- Further photographic icon assets beyond Compose vectors.  
- Dark-theme audit of Dashboard metric cards.

---

## Stop

Phase 3.5 complete for **your visual review**. Do not treat the full app as finished. Await approval before remaining modules.
