# Premium UI Phase 2 Refine — Visual Review Package

**Status:** Ready for visual review — **not self-approved**  
**Date:** 2026-10-25  
**Scope:** Milk hub, Expenses hub, Add Expense only (no Phase 3)

---

## What changed

### Design system
- Expanded `DairyFarmIconKind` with **distinct** glyphs: Customers, Calendar, Cash, History, Categories, Excel, Pdf, plus-badged AddSale/AddExpense (no more shared cart/receipt for unrelated actions).
- New shared controls: `ModulePrimaryCta`, `HighlightStatCard`, `ExportActionRow` / `ExportActionChip`.

### Milk hub
- Primary **Record milk sale** CTA at top.
- Quiet-day empty guidance when no sales.
- Clear **Today** metric hierarchy (Sales / Litres / Revenue / Cash with distinct icons).
- Forest **Outstanding balances** highlight strip.
- Shortcuts card: Customers · Daily sales · Monthly (distinct icons).
- Monthly overview row with calendar tile + chevron.
- Polished Excel/PDF export chips → Reports (real, not fake).

### Expenses hub
- Primary **Add expense** CTA.
- Prominent **This month’s expenses** highlight card.
- Today metrics with distinct expense/history icons.
- Category breakdown with real chart **or** honest empty copy (no fake bars).
- Recent expenses list **or** professional empty state + secondary Add CTA.
- Shortcuts: History · Categories · Monthly (distinct icons).
- Export chips → Reports.

### Add Expense
- Tighter vertical spacing under TopAppBar.
- Horizontal single-line category chips preserved.
- Qty / Unit / Rate on one row.
- Highlighted **Calculated amount** strip.
- Receipt as a bordered attachment card (short sync copy).
- **Save expense** pinned in bottom bar with `imePadding()` so it stays reachable with keyboard open.
- Scrollable body for small screens.

---

## Verification

| Check | Result |
|-------|--------|
| `:app:assembleDebug` | PASS |
| `:app:testDebugUnitTest` | PASS |
| Device install (Vivo V2109) | PASS |
| Screenshots captured | PASS (screen stay-on required) |

### Screenshot paths
- `docs/screenshots/phase2_refine_milk_hub.png`
- `docs/screenshots/phase2_refine_expenses_hub.png`
- `docs/screenshots/phase2_refine_add_expense.png`

APK: `android/app/build/outputs/apk/debug/app-debug.apk`

---

## Remaining issues (for reviewers)

1. Compose vector tiles are improved but still not photographic/illustration-grade assets.
2. Module hubs still show zeros/empty states on farms without today’s data — intentional, not fake data.
3. Nested forms still show the app bottom navigation (shell behavior unchanged).
4. Export chips open the Reports hub; they do not pre-select milk/expense report types.
5. Dashboard refinement backlog from earlier remains untouched (as requested).

---

## Stop

Phase 2 refine complete. **Awaiting your visual approval before Phase 3.**
