# DairyFarm V2 — Final Product Scope

**Status:** Planning (Phase 13) — not an implementation authorization.  
**Date:** 2026-11-07  
**Supersedes for planning purposes:** Android-only statement in `ARCHITECTURE_DECISIONS.md` (ADR update required at implementation kickoff).

---

## 1. Product definition

Deliver a **secure, polished, production-quality dairy farm management system** with:

1. **Native Android application** (existing foundation — preserve and harden).  
2. **Responsive web application** for laptop/desktop (and usable tablet/phone layouts).  
3. **Installable PWA** where Safari/Chrome capabilities permit (especially iPhone).  
4. **Shared Fastify + PostgreSQL backend** (existing business rules — no parallel domain logic).  
5. **Multi-farm isolation**, owner/staff RBAC, and reliable sync for Android.  
6. **Production infrastructure and final delivery** after explicit purchase/deploy approval.

Further feature requests (import, WhatsApp, meters, full localization packs, etc.) are **post-initial-delivery** unless the owner explicitly pulls them into a phase.

---

## 2. In scope for initial delivery

### 2.1 Clients

| Client | In scope | Notes |
|--------|----------|-------|
| Android native | Yes | Offline-first; SQLCipher; WorkManager sync; release-signed private distribution |
| Responsive web | Yes | Online-first; reuse REST + auth; tables/forms/dashboards/reports |
| iPhone PWA | Yes (capability-limited) | Add to Home Screen; same web app; **not** a native iOS app |

### 2.2 Backend capabilities (reuse)

All domains already implemented for Android remain in scope without rewrite:

- Auth, farm profile/timezone, cattle, milk production/sales, customers/payments, expenses, finance/P&L/daily, inventory, care (feed/health/breeding/care activities), farm activity, team/RBAC, reports/invoices/exports, month closing/locks, alerts (computed), sync protocol.

### 2.3 Production ops (minimum)

- HTTPS hosting with locked-down env (`ALLOW_PUBLIC_REGISTRATION=false`, no `DEV_EXPOSE_RESET_TOKEN`).  
- Automated Postgres (+ uploads) backup and **proven isolated restore**.  
- Signed Android release artifact for owner devices.  
- Privacy disclosure suitable for private distribution; account/data deletion procedure.  
- Monitoring/logging sufficient for single-tenant or small multi-device farm use.  
- CI green for backend + Android unit tests (and web lint/build once added).

---

## 3. Explicitly out of scope (initial delivery)

| Item | Reason |
|------|--------|
| Native iOS / App Store app | Separate product; PWA is the iPhone path |
| Google Play Store listing | Optional later; private APK/AAB first unless owner orders store |
| Marketing / public brochure website | Not the operations app |
| Historical Excel farm import | Documented in `FUTURE_IMPORT_SCHEMA.md`; post-delivery |
| SMS / WhatsApp automation | Integration work |
| Hardware scale / Bluetooth meters | Integration work |
| Accounting sync (QuickBooks, etc.) | Integration work |
| Super Admin / SaaS billing / provider licensing | Rejected in ADRs |
| Second independent farm tenant for this owner | Possible later; architecture ready |
| Weakening registration/reset security for “easier demos” | Forbidden |
| Replacing working Android offline sync with a rewrite | Forbidden |

---

## 4. Web & iPhone (PWA) architecture

### 4.1 Goals

- One **premium responsive web app** sharing the existing API and RBAC.  
- Desktop-first productivity (dense tables, keyboard-friendly forms) with usable tablet/mobile layouts.  
- Installable PWA on supported browsers (including iOS Safari “Add to Home Screen”).  
- Accessible UI: clear loading, empty, error, and offline/unavailable states.  
- **No duplicated business rules** — money, locks, permissions, ledger math stay on the server (and existing shared concepts).

### 4.2 Recommended stack (planning default)

| Concern | Choice | Rationale |
|---------|--------|-----------|
| Framework | TypeScript + Vite + React (or Next.js static/SPA mode) | Fits Fastify API; strong table/form ecosystem |
| UI | Existing visual language from `docs/DESIGN_SYSTEM.md` / Android designsystem tokens mapped to CSS variables | Brand continuity |
| Data | TanStack Query + typed OpenAPI/Zod client generated from backend contracts | Avoid inventing a second sync engine on day one |
| Auth session | Access + refresh tokens in **httpOnly Secure cookies** (preferred for web) **or** memory + refresh rotation with CSRF strategy | Must extend backend carefully; JWT audience cannot stay Android-only |
| AuthZ | Same membership permissions from `/v1/me` | Server remains source of truth |
| PWA | `manifest.webmanifest` + service worker for **shell caching + offline read of last fetched pages** only | Honest limits below |
| Hosting | Static web + API reverse proxy (Caddy/nginx) on single VPS initially | Cost-aligned with Phase 9 notes |

**Backend deltas required for web (minimal):**

- JWT `aud` support for `dairyfarm-web` (or multi-audience).  
- Production `CORS_ORIGINS` for the web origin.  
- Optional cookie-based session endpoints if choosing cookie auth.  
- Rate limits / CSRF as appropriate for browser clients.  
- Do **not** reimplement sync push for web v1 unless a later phase proves need — web is **online-first** using REST + selective mutations (may add thin REST writes where sync-only today, **delegating to the same services**).

### 4.3 Information architecture (web)

| Area | Pattern |
|------|---------|
| Shell | Persistent nav (desktop sidebar / mobile drawer); farm name + role; sync-not-applicable badge (“Live · online”) |
| Home | KPI dashboard (reuse finance/daily + alert summaries) |
| Operations | Cattle, milk sales, production, customers, expenses, inventory, care |
| Finance | Daily, P&L, trends, month closing |
| People | Team, invitations, audit |
| Reports | Statements, invoices, PDF/XLSX download |
| Settings | Farm timezone/profile, password change, alert prefs |

### 4.4 Honest browser / PWA limitations

| Capability | Android | Web / iPhone PWA |
|------------|---------|------------------|
| Background sync while app killed | WorkManager — yes | **No** reliable equivalent on iOS; limited on desktop |
| Local encrypted DB + large offline queue | SQLCipher + outbox | **Not** promised for v1; optional read-cache only |
| Push notifications | Local + future FCM | iOS web push **limited**; do not promise parity |
| Camera / file upload | Native | Browser file picker; background upload unreliable if tab suspended |
| Install | APK/AAB | Add to Home Screen; **not** App Store |
| Biometrics | Device APIs | WebAuthn optional later — not required for v1 |
| Exact offline mutation guarantees | Yes (with conflict UX) | **Online required** for writes in v1 |

**Do not market the PWA as “Android-equivalent offline.”** Market it as: office/laptop full UI + iPhone convenient access when online.

### 4.5 Accessibility & UX bar

- WCAG-oriented: focus order, labels, contrast from design tokens, error text not color-only.  
- Explicit empty states (“No sales this month”) and recoverable errors.  
- When offline: banner + disable destructive actions; show last successful fetch time if cached.

---

## 5. Security & tenancy (non-negotiable)

- `farm_id` isolation on every query/mutation.  
- Production: public registration **off**; no `devResetToken` in responses.  
- Staff permissions enforced server-side (never trust UI hiding alone).  
- Secrets outside git; demo credentials outside repo.  
- Existing owner **demo tunnel and `dairyfarm_demo` DB** remain isolated from production cutover work.

---

## 6. Delivery channels

| Artifact | Initial delivery |
|----------|------------------|
| Android | Signed release APK (and/or AAB if store later) — private install |
| Web | HTTPS URL on owner-approved host |
| PWA | Same origin; install prompts where browsers allow |
| Credentials | Owner + staff accounts via secure out-of-band channel |

Play Store, custom marketing domain, and paid email/SMS providers require **separate approval** and budget.

---

## 7. Success criteria (initial delivery)

1. Owner and staff can run daily farm operations on **Android** (online + offline core ops).  
2. Owner can run office workflows on **web** (online) with same farm data and permissions.  
3. Owner can open the **PWA on iPhone Safari**, install to home screen, log in, and complete core online tasks.  
4. Month close, reports, and team admin work on both Android and web (web online).  
5. Backups restore successfully in an isolated drill; HTTPS production env hardened.  
6. No regression of Phase 12B demo security controls while demo remains active.

---

## 8. Deferred backlog (post-initial delivery)

- Historical import (`FUTURE_IMPORT_SCHEMA.md`).  
- Email/SMS provider for invites & resets (strongly recommended soon after go-live).  
- FCM / web push.  
- Multi-farm switcher UI.  
- Play Store / App Store.  
- Deeper offline for web (only if justified).  
- Urdu/Pashto full UI packs, WhatsApp reminders, meter hardware.
