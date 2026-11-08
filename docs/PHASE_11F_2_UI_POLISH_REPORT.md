# Phase 11F.2 — Inventory UI/UX Polish Report

**Verdict: PASS**  
**Device:** Vivo V2109 (`15570475860001C`)  
**Date:** 2026-11-01  
**APK:** `app-debug.apk` (demo `com.dairyfarm.app.debug`)  
**SHA-256:** `7C21014EAAB3F83A4E3E6C48D2F58D117D72C6E76B17712B4283241E16E2B600`  
**Install:** `adb install -r` (data preserved)

---

## Scope

Presentation-only polish for Inventory (hub / items / adjust / receive) plus quantity display consistency on Care Activity, Farm Activity, and Daily Finance surfaces. **No** inventory business-logic or sync changes. **No** web/PWA, deployment, or historical import work.

---

## Changes

### 1. Inventory dashboard (`InventoryHubScreen`)

- Shortcuts rebuilt as a compact responsive grid.
- **Receive stock** remains the full-width primary CTA (`ModulePrimaryCta`).
- Row 1: **Items** | **Adjust / waste** (equal weight tiles).
- Row 2: **Categories** full-width (no orphan half-tile / empty spacer).
- Tighter vertical spacing via `DairyFarmSpacing.cardGap` / `sm`; forest-green/cream identity preserved.

### 2. Adjust / Waste (`InventoryAdjustScreen`)

- Reduced top/vertical padding (`xs` vertical screen padding).
- Item, movement-type, and unit selectors use compact `FlowRow` chips (`xxs` vertical chip gap).
- Quantity, unit, date, notes, and **Save movement** remain grouped in one scrollable form.
- Same chip pattern applied to **Receive stock** for consistency.

### 3. Inventory items (`InventoryItemsScreen`)

- Single `LazyColumn`: horizontal filter chips as the first item, then item cards (no nested scroll / blank gap).
- Filters remain horizontally scrollable.
- FAB bottom content padding `88.dp` so cards clear the Add button / system nav.
- On-hand shown prominently via `DisplayFormat.volumeLitres`.

### 4. Number formatting

Reused centralized `DisplayFormat` helpers (display-only; DB precision / money math untouched):

| Before (UI) | After (UI) |
|-------------|------------|
| `On-hand 85.000000 kg` | `On-hand 85 kg` |
| `On-hand 35.000000 ml` | `On-hand 35 ml` |
| `On-hand 0.000000 kg` | `On-hand 0 kg` |

Also applied on:

- Item detail / movement list titles
- Farm Activity repository summary strings (care lines, feed, milk, inventory)
- Care Activity line labels
- Daily Finance feed/medication qty-base labels

### 5. Consistency audit (spot-check)

| Area | Result |
|------|--------|
| Excessive whitespace (items filters → cards) | Fixed (~98 px chip→card vs large blank before) |
| Adjust vertical unit stack | Fixed (FlowRow wraps) |
| Duplicate units | Avoided via `volumeLitres` / `volume` |
| Trailing decimal zeros | Stripped by `DisplayFormat.volume` |
| Buttons behind system nav | FAB padding / form bottom spacer present |
| Small-screen scroll | Forms use `verticalScroll`; items use `LazyColumn` |

---

## Verification

| Check | Result |
|-------|--------|
| `:app:testDebugUnitTest` | PASS |
| `:app:assembleDebug` | PASS |
| Install without clear (`-r`) on Vivo V2109 | PASS |
| Hub / Items / Adjust / Receive screenshots | Captured |
| Quantity formatting on device | PASS (`85 kg`, `35 ml`, `0 kg`) |
| Item detail balances / movements | PASS (`85 kg`, `WASTE · 5 kg`, etc.) |
| Categories list usable | PASS |
| Inventory navigation / open actions | PASS (smoke) |

### Screenshots

| Path | Notes |
|------|--------|
| `docs/demo/screenshots/phase11f2/before/` | Pre-polish hub / items / adjust |
| `docs/demo/screenshots/phase11f2/after/01_hub.png` | Shortcuts grid + Receive primary |
| `docs/demo/screenshots/phase11f2/after/02_items.png` | Filters + cards; formatted on-hand |
| `docs/demo/screenshots/phase11f2/after/03_adjust.png` | Compact chips |
| `docs/demo/screenshots/phase11f2/after/04_receive.png` | Compact receive form |
| `docs/demo/screenshots/phase11f2/after/05_item_detail.png` | Formatted on-hand / movements |
| `docs/demo/screenshots/phase11f2/after/06_categories.png` | Categories list |

Before items UI dump confirmed `85.000000 kg` / `35.000000 ml` / `0.000000 kg`.  
After items UI dump confirmed `85 kg` / `35 ml` / `0 kg`.

---

## Explicitly out of scope (not started)

- Web / PWA development  
- Deployment  
- Historical imports  

---

## Final status

**PASS** — Inventory UI polish verified on Vivo V2109 with unit tests green, debug APK installed without data wipe, layouts tightened, and quantity displays using `DisplayFormat`.
