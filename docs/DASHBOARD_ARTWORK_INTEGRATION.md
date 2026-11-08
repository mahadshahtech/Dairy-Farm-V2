# Dashboard Artwork Integration

**Date:** 2026-10-25  
**Scope:** Bundle original DairyFarm V2 hero illustration; replace Compose placeholder banner; refine Dashboard fidelity. Other screens unchanged.

---

## Illustration asset

| Field | Value |
|-------|--------|
| Source | User-provided original artwork (`Golden_Hour_Dairy_Farm_Panorama-….jpg`, 1024×512) |
| Bundled path | `android/app/src/main/res/drawable-nodpi/dairy_farm_hero.webp` |
| Format | WebP (quality ~82), ~101 KB |
| APK entry | `res/drawable-nodpi-v4/dairy_farm_hero.webp` (verified in debug APK) |
| Runtime ID | `R.drawable.dairy_farm_hero` |

Displayed via Compose `Image` + `painterResource`, 2:1 `aspectRatio`, `ContentScale.FillBounds`, `DairyFarmShapes.hero` rounded clip. **No abstract Canvas circles/rects.**

---

## Code changes

| File | Change |
|------|--------|
| `drawable-nodpi/dairy_farm_hero.webp` | **Added** optimized hero art |
| `FarmLandscape.kt` | `FarmLandscapeIllustration` / `PremiumHeroCard` take a `Painter`; load real image |
| `PremiumComponents.kt` | Profit card uses data-driven `ProfitTrendChart` or empty label; denser metric cards |
| `Spacing.kt` | Tighter `cardGap` / `cardPad` / `metricGap` |
| `HomeDashboard.kt` | Hero painter; 7-day operating-profit series from local finance; empty chart when all zeros |
| `strings.xml` | `home_hero_cd`, `home_profit_trend_empty` |
| `PremiumReferencePreviews.kt` | Preview loads bundled WebP |

Theme: `ThemePreferences` already defaults to **Light**; dark mode remains available in More → Appearance.

---

## Profit chart policy

- Loads **last 7 calendar days** of `operatingProfit` via `FinanceRepository.localSnapshot` (real local data).
- If fewer than 2 points with any non-zero absolute value → UI shows **"No 7-day trend yet"** (no fake bars/dots).
- When data exists → mini bar chart scaled to max abs value (supports negatives).

---

## Verification

| Check | Result |
|-------|--------|
| `:app:assembleDebug` | PASS |
| `:app:testDebugUnitTest` | PASS |
| WebP inside APK | PASS (`dairy_farm_hero.webp`) |
| Device screenshot (Light) | `docs/screenshots/premium_dashboard_artwork.png` |
| Scrolled shot | `docs/screenshots/premium_dashboard_artwork_scrolled.png` |

Device: Vivo V2109, package `com.dairyfarm.app.debug`.

### Visual acceptance notes

**Matches**

- Real golden-hour farm illustration (cow, barn, silos, pasture, mountains) on Dashboard
- Light cream scaffold, forest-green nav disc, profit card, metric / outstanding / cattle / alerts / quick actions
- Live data bindings; empty trend label when no 7-day activity

**Differs / remaining polish (non-blocking for artwork gate)**

- Metric icon tiles remain Compose-drawn colorful glyphs (not separate PNG icon pack)
- Exact reference spacing/type may still need pixel tweaks after visual review
- Dark mode still supported; capture used Light for approval comparison

**Assets missing:** none for the hero illustration requirement.

---

## APK

```
D:\Projects\DairyFarm V2\android\app\build\outputs\apk\debug\app-debug.apk
```

---

## Stop point

Dashboard artwork integration complete. Awaiting visual approval before Expenses / Milk / Cattle / Reports redesigns.
