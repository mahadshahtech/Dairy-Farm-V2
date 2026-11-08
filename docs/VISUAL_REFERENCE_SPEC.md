# Visual Reference Spec — DairyFarm V2 Premium

**Source:** Attached showcase image (design direction only — not production data)  
**Iteration:** Premium Dashboard implementation  

Illustrative names (e.g. “Mahad’s Farm”), sample figures, and fictional cattle in the mockup are **not** to be copied into live data.

---

## Color tokens (implementation)

| Role | Hex | Usage |
|------|-----|--------|
| Primary forest | `#1B4332` | Profit card fill, selected nav disc, primary buttons |
| Primary mid | `#2D6A4F` | Accents, icon tints |
| Mint soft | `#D8F3DC` | Icon tile backgrounds, chip selected |
| Page background | `#F7F4EF` | Warm off-white scaffold |
| Surface | `#FFFFFF` | Cards |
| Charcoal text | `#1B1F1C` | Titles |
| Muted text | `#6B7280` | Labels / captions |
| Revenue / success | `#2F9E44` | Positive deltas, milk accents |
| Expense / alert | `#E76F51` | Expenses, alert counts |
| Milk blue | `#4C8BF5` | Milk sold icon tile |
| Cattle amber | `#F4A261` | Cattle / production tiles |
| Outline | `#E5E1D8` | Card borders (hairline) |

Elevation: soft shadow ~`0 4dp 16dp` alpha 8–12% black — prefer `Modifier.shadow` or Material3 elevated surface with low tonal elevation.

---

## Typography

| Role | Size | Weight |
|------|------|--------|
| Farm name (header) | 16–18sp | SemiBold |
| Greeting | 22–24sp | Bold |
| Metric value | 18–20sp | SemiBold |
| Metric label | 11–12sp | Medium / Regular |
| Section label | 13–14sp | SemiBold |
| Nav label | 11sp | Medium |
| Body | 13–14sp | Regular |

Font: platform SansSerif (Inter-compatible metrics). Respect fontScale.

---

## Geometry & spacing

- Card corner radius: **16–20dp**
- Icon tile radius: **12–14dp**
- Primary / stadium buttons: **full pill** (`50%` height)
- Screen horizontal padding: **16dp**
- Card gap: **10–12dp**
- Metric grid: **2×2**, equal weights
- Bottom nav height ~**64–72dp** with circular selected indicator (~40dp disc)

---

## Dashboard composition (top → bottom)

1. **FarmHeader** — avatar initials, farm name, optional location subtitle, alerts bell (badge if alerts > 0)
2. **Hero illustration** — full-width rounded card with original farm landscape (barn, pasture, cows) — Compose Canvas, offline
3. **Greeting** — time-of-day + first name
4. **Metric grid (4)** — Milk produced, Litres sold, Revenue, Expenses — colorful icon tiles + values (omit % deltas unless real prior-day data exists; do not invent %)
5. **FinancialSummaryCard** — dark green, “This month profit”, optional sparkline from real month series if available else decorative bars from current profit only
6. **Outstanding** row — white card, chevron → Finance
7. **Cattle | Alerts** — two compact stats
8. **Quick actions** — 4 tiles: production, sale, expense, cattle (permission-gated)
9. **Premium bottom nav** — Home selected = green circular fill behind icon

---

## Icon system

Do **not** rely solely on Material Outlined icons for dashboard metrics/actions.

Implement offline Compose vector tiles:

- Milk droplet (blue tile)
- Cart / sale (mint tile)
- Coin / revenue (green tile)
- Receipt / expense (coral tile)
- Cow / cattle (amber tile)
- Bell / alert
- Quick action glyphs (milk, sale, expense, cattle)

---

## Navigation

Selected tab: solid forest-green **circle** behind icon; label remains charcoal. Unselected: muted icons, no pill track (avoid oversized M3 indicator pill).

---

## Motion

- Metric cards: fade + slight slide up on first composition (120–220ms)
- Profit card: fade in
- Quick tiles: stagger 30ms
- Button: scale 0.97 on press
- Respect `AccessibilityManager` / reduced motion when feasible

---

## Explicit non-goals this iteration

- Do not redesign Expenses / Milk / Cattle / Reports screens yet  
- Do not seed fake % changes, fake charts from mock customers, or fake cattle photos  
