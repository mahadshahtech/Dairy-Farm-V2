# Premium Design Rebuild — Reference Screens (Approval Gate)

**Date:** 2026-10-25  
**Scope:** Design system density fix + **three reference screens only**  
**Status:** Stopped for visual approval — **not** a full-app UI completion claim  

Previous Phase UI overhaul failed device acceptance (oversized type/cards, vertical chip text, weak density). This rebuild addresses root causes with a compact commercial system and three screens.

---

## Why the previous overhaul failed

| Cause | Effect on device |
|-------|------------------|
| Headline ~22–28sp + large section titles everywhere | Felt oversized / “kid app” |
| `DairyFarmSpacing.lg` (24dp) + huge ActionCards | Sparse scrolling, empty regions |
| Category chips in a vertical `Column` / constrained `Row` | **“Insemination” wrapped letter-by-letter** |
| Shell TopAppBar duplicating farm/role on Home | Redundant hierarchy |
| Giant nav hub cards | Half-screen empty below four tiles |

---

## Design decisions

- **Light-first** warm ivory background, white surfaces, forest green primary, muted sage secondary.
- **Compact type scale** — screen titles ~22sp, section/card titles 13–16sp, body 13–14sp, money 22–26sp (`Type.kt`).
- **4dp grid** — screen pad 16dp, card pad 12dp, card gap 8dp (`Spacing.kt`).
- **Corners 6–12dp** — refined, not bubble-round (`Shape.kt`).
- **Chips:** `DairyFarmChipRow` / `SafeFilterChip` — `LazyRow` + `maxLines=1` + `softWrap=false` (fixes vertical text).
- **Bottom nav:** 22dp icons, `labelSmall`, tonalElevation 0, always show labels.
- **Home:** owns compact greeting + farm name; shell TopAppBar removed on Home (only on More).
- Backend / sync / accounting **unchanged**.

---

## Updated components (`:core:designsystem`)

- Compact `DairyFarmTypography`, `DairyFarmMoneyStyle`, `DairyFarmMoneyStyleLarge`
- `DairyFarmSpacing` denser tokens (`screen`, `cardPad`, `cardGap`)
- `DairyFarmShapes` / radius reduced
- `DairyFarmChipRow`, `SafeFilterChip`
- Compact `ActionCard`, new `CompactNavRow`
- Existing `MetricCard`, `DairyFarmSurfaceCard` (12dp padding)

---

## Screens completed (reference set)

| Screen | Changes |
|--------|---------|
| **Home dashboard** | Compact header, denser metrics, profit/outstanding prominence, compact quick chips; real ViewModel data |
| **Expenses list + form** | Search + side-by-side dates + **horizontal** category chips; compact rows; form chips via LazyRow |
| **Expenses hub** | CompactNavRow (not giant cards) |
| **Cattle hub** | Active count + today litres metrics; compact action rows; Add cattle CTA |

**Not redesigned yet:** Milk hub, Care, Finance detail, Reports, Team, Month closing, Settings, Auth (await approval).

---

## Preview / screenshot locations

### Compose previews (layout only — **not** device screenshots)

Source: `android/app/src/main/java/com/dairyfarm/app/ui/preview/PremiumReferencePreviews.kt`

- `PreviewPremiumDashboard`
- `PreviewExpenseChipsLongNames` (includes **Insemination** + long names)
- `PreviewCattleHub`

Open in Android Studio **Split / Design** to render. No emulator PNG capture was produced in this environment (`adb` had no device earlier; this cycle did not invent screenshots).

### Device screenshots

**NOT CAPTURED** — install the debug APK below and photograph Home / Expenses / Cattle for approval.

---

## Test results

| Check | Result |
|-------|--------|
| `:app:compileDebugKotlin` | PASS |
| `:app:testDebugUnitTest` | PASS |
| `:app:assembleDebug` | PASS |
| Backend changes | None |

---

## Known limitations

- Remaining modules still use older hub density until next approval wave.
- Date filters still text fields (YYYY-MM-DD), now side-by-side.
- “Add cattle” on hub opens directory (same destination as before) — not a separate form route.
- Previews use illustrative numbers; runtime Home/Cattle use live Room/API data.
- No reduced-motion system hook yet.

---

## Debug APK path

```
D:\Projects\DairyFarm V2\android\app\build\outputs\apk\debug\app-debug.apk
```

Package: `com.dairyfarm.app.debug`

---

## Approval ask

Please review on a physical phone:

1. Home density and hierarchy  
2. Expenses category chips (especially **Insemination**)  
3. Cattle hub compactness  

**Approve these three** before authorizing redesign of remaining screens.
