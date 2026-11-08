# Phase 11D — Owner Visibility & Farm Activity History Report

**Status:** **PASS** (scope complete; stop — do not start 11E)  
**Date:** 2026-10-31  
**Reference:** `docs/PHASE_11A_CLIENT_CHANGE_AUDIT.md`, `docs/PHASE_11B_INVENTORY_REPORT.md`, `docs/PHASE_11C_CARE_INVENTORY_REPORT.md`

---

## 1. Objective delivered

Owners (and members with existing cattle/care/inventory view rights) can review a unified, searchable farm activity history and per-cattle timelines showing feed/medication stock use, related care events, employees, and dual timestamps — without changing finance formulas or importing history.

---

## 2. Backend APIs

| Method | Path | Purpose |
|--------|------|---------|
| GET | `/v1/activities` | Farm-wide chronological feed |
| GET | `/v1/activities/daily-summary` | Daily feed/medication aggregates |
| GET | `/v1/cattle/:cattleId/timeline` | Per-animal merged timeline |

**Query filters (farm feed):** `fromDate`, `toDate`, `cattleId`, `createdByUserId`, `kind`, `status` (`ACTIVE` \| `VOIDED` \| `ALL`), `includeVoided`, `limit`.

**Activity kinds:** `CARE_FEED`, `CARE_MEDICATION`, `LEGACY_FEED`, `HEALTH`, `BREEDING`, `MILK_PRODUCTION`, `INVENTORY`.

**Enrichment:** cattle tag/name, inventory item name, employee `createdByName`, farm timezone display strings.

**Deduping:** CONSUMPTION inventory movements are omitted from the feed (shown only as care lines).

**Implementation:** `backend/src/services/farm-activity-service.ts`, `backend/src/routes/farm-activity.ts` (registered in `app.ts`). No new DB migration (reuses 11B/11C tables + existing care/cattle/inventory entities).

---

## 3. Timestamps

| Field | Meaning |
|-------|---------|
| `occurredAt` / `occurredDate` | When the farm activity happened (`businessAt` / business date / event date) |
| `createdAt` | When the system recorded the row |
| `updatedAt` | Last modification |

Display helpers format instants in the farm timezone (`farms.timezone`, default `Asia/Karachi`). UI labels: **Occurred** vs **Recorded**. System timestamps are not editable.

---

## 4. Permissions & isolation

- OWNER: full farm visibility for all kinds.
- Other roles: each kind gated by existing view rules (`cattleView` / `feedEdit` / `healthEdit` / `breedingEdit` / `productionEdit` / inventory flags).
- Cross-farm: activities for another farm’s cattle return empty; timeline returns **404**.
- Enforced in backend services (not UI-only).
- Voids remain in history when `includeVoided` / `status=VOIDED` requested — never silently rewritten.

---

## 5. Android UI

| Entry | Screen |
|-------|--------|
| More → Livestock → **Farm activity** | Searchable feed, kind/status chips, date filters, daily summary card, detail sheet |
| Cattle profile → **Activity timeline** | Same UI scoped to one animal |

**Offline-first:** Room merge of care lines, legacy feed, health, breeding, milk, non-consumption inventory; best-effort API refresh; status mapping Pending / Synchronized / Needs attention / Voided; merge by stable ids to avoid duplicates after sync.

**Design:** Existing forest-green/cream components (`DairyFarmSurfaceCard`, `SearchField`, `FilterChip`, `EmptyState`).

---

## 6. Tests & builds

| Check | Result |
|-------|--------|
| Backend `tests/phase11d-owner-visibility.test.ts` | **PASS** (8/8) |
| — enriched feed + dual timestamps + employee name | PASS |
| — filters / ordering | PASS |
| — cattle timeline merge | PASS |
| — daily summary | PASS |
| — voided visibility | PASS |
| — no care/inventory duplicate | PASS |
| — farm isolation | PASS |
| — inventory receipt attribution | PASS |
| Android `FarmActivityDisplayTest` | **PASS** |
| `:app:compileDebugKotlin` / `assembleDebug` | **PASS** |
| Demo APK | `docs/demo/DairyFarm-V2-client-demo-debug.apk` |
| SHA-256 | `5F0F64114C88F3746AE1A09A782148CE62EC427AC2D81D20EDA45C28EBF98DE7` |

Finance / P&L code paths were **not** modified.

---

## 7. Limitations / unverified on device

- **Device UI smoke** (More → Farm activity, cattle timeline, offline airplane mode) not run on hardware in this session.
- Health / breeding / legacy feed Room rows still lack `createdByUserId`; offline employee name shows “—” until server refresh enriches care/inventory rows.
- Employee filter chip UI is API-capable (`createdByUserId`) but Android filter UX focuses on search + kind/status/dates (search matches employee name when present).
- No Material date picker (**11E**).
- No historical import (**11F**); no web/PWA; no deploy; release keystore untouched.

---

## 8. Demo / data safety

- Additive API only; no destructive migrations.
- Existing DEMO farm data preserved.
- Debug APK only.

---

## Verdict

**PASS** — Phase 11D owner visibility delivered via farm activity feed, cattle timelines, daily summaries, RBAC-backed APIs, and offline-capable Android screens.

**STOP.** Do not begin Phase 11E until approved.
