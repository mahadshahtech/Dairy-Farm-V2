# DairyFarm Design System

**Status:** Superseded for density by the **Premium Design Rebuild** (2026-10-25).  
See **`docs/PREMIUM_DESIGN_REBUILD.md`** for the approved-in-progress compact tokens and reference screens.

## Palette (unchanged direction)

Light-first: forest green primary, sage secondary, warm ivory background, white surfaces, charcoal text.

## Compact type (premium)

| Role | Approx size |
|------|-------------|
| Screen title | 20–22sp |
| Section / card title | 13–16sp |
| Body | 13–14sp |
| Supporting | 12sp |
| Money emphasis | 22–26sp |

## Spacing (4dp grid)

Screen 16 · card pad 12 · card gap 8 · section ~16–20.

## Critical chip rule

Never place filter chips in a vertical `Column` that forces full-width collapse. Use `DairyFarmChipRow` / `SafeFilterChip` (`LazyRow`, single-line, no soft wrap).
