# DairyFarm V2 — Final Execution Plan

**Status:** Phase 13 plan only — **awaiting approval before any application code changes**.  
**Date:** 2026-11-07  
**Principle:** Reuse Android + Fastify foundation; avoid rewrites; no speculative scope.

**Preserve while working:** owner demo tunnel, `dairyfarm_demo`, production keystore, no historical import, no hosting purchase until a dedicated ops phase is approved.

---

## Phase map (dependency order)

| Phase | Name | Depends on | Primary outcome | Gate |
|-------|------|------------|-----------------|------|
| **13A** | Truth & readiness baseline | — | Docs/CI/restore/security matrix accurate | PASS before product code |
| **13B** | Backend web-readiness | 13A | Auth/CORS/audience + thin REST where needed | Security + Vitest PASS |
| **13C** | Web app MVP (desktop) | 13B | Responsive web covering core ops | Browser QA PASS |
| **13D** | PWA + iPhone Safari | 13C | Installable PWA with honest offline limits | Device Safari PASS |
| **13E** | Android release hardening | 13A (parallel after 13A) | Signed release + HTTPS E2E + stress | Device PASS |
| **13F** | Production ops cutover | 13B + 13E (+ 13C recommended) | Hosted API/web, backups, DR, handoff | Ops PASS / owner accept |
| **13G** | Final polish & acceptance | 13C–13F | Defect burn-down, acceptance sign-off | READY TO DELIVER |

Phases **13C** and **13E** may run largely in parallel after **13B** (web) / **13A** (Android). **13F** must not buy hosting until explicitly approved.

---

## Phase 13A — Truth & readiness baseline

### Deliverables

- Reconcile `SECURITY_AUDIT.md`, `RELEASE_READINESS.md`, and SQLCipher reality (`FarmDatabaseManager.kt`).  
- Update ADR note: web/PWA now in product scope (`ARCHITECTURE_DECISIONS.md` addendum).  
- Run and record **isolated Postgres restore** (`verify-restore.ps1` / create restore DB with superuser once).  
- Confirm CI workflow executes (or document BLOCKED with fix list).  
- Freeze demo constraints checklist for engineers.

### Files / modules expected

- `docs/SECURITY_AUDIT.md`, `docs/RELEASE_READINESS.md`, `docs/ARCHITECTURE_DECISIONS.md`, `docs/BACKUP_RECOVERY.md`  
- Possibly `scripts/verify-restore.ps1` usage notes only (no demo DB wipe)

### Backend / DB / API

- No feature changes required. Optional: document restore role requirements.

### Android / web

- None (audit/ops only).

### Testing

- Restore drill PASS logged.  
- `npm test` + Android unit tests green locally (and CI if credentials available).

### Security acceptance

- Docs no longer claim plaintext Room if SQLCipher ships.  
- Demo gates unchanged.

### Gate

**PASS** when restore drill recorded and doc contradictions resolved.  
**BLOCKED** if restore still impossible — escalate DB role setup before claiming DR.

---

## Phase 13B — Backend web-readiness

### Deliverables

- Multi-audience JWT (`dairyfarm-android` + `dairyfarm-web`) or equivalent.  
- Production CORS allowlist for web origin(s).  
- Cookie or token session strategy for browsers (document + implement one).  
- Thin REST write endpoints **only where web cannot reasonably use sync**, reusing existing services (customers, sales, payments, expenses, inventory movements, care activities, cattle, production). Prefer calling the same service methods as sync ops.  
- CSRF/rate-limit review for browser clients.  
- OpenAPI or typed contract export for web client generation (lightweight is fine).

### Files / modules expected

- `backend/src/lib/jwt.ts`, `plugins/auth.ts`, `config/env.ts`, `app.ts`  
- New or extended `backend/src/routes/*.ts` (writes)  
- `backend/tests/auth.test.ts` + new `phase13-web-auth.test.ts` (name flexible)  
- Possibly `backend/src/services/*` (no logic fork)

### Android

- **Compatibility required:** existing Android tokens and sync must keep working unchanged.

### Testing

- Vitest: web audience login, CORS preflight behavior in prod config, RBAC on new writes, period-lock still enforced, cross-farm 403.  
- Regression: full existing backend suite.

### Security acceptance

- No `DEV_EXPOSE_RESET_TOKEN` in production.  
- Registration remains gated.  
- Cookies: `Secure`, `HttpOnly`, `SameSite` appropriate; no tokens in localStorage if cookie model chosen (or justify XSS mitigations if bearer-in-memory).

### Gate

**PASS** when Android suite green **and** web auth/CORS/write tests PASS.  
**BLOCKED** if Android auth breaks.

---

## Phase 13C — Responsive web MVP

### Deliverables

- New `web/` (or agreed package) SPA: auth, shell, dashboard, cattle, milk, customers/payments, expenses, inventory, care, finance, reports downloads, team, month closing, farm settings.  
- Loading / empty / error / offline-unavailable states.  
- Desktop + tablet + mobile layouts.  
- Design tokens aligned with Android premium UI docs.

### Files / modules expected

- New `web/` package (package.json, Vite/React, routes, components)  
- CI job for web typecheck/build/lint  
- Docs: web runbook snippet in `DEPLOYMENT_GUIDE.md`

### Backend

- Consume 13B only; no business rule duplication in the client.

### Testing

- Automated: component/route smoke + Playwright critical paths (login, create sale, expense, permission deny).  
- Manual: Chrome/Edge desktop + narrow mobile viewport.

### Security acceptance

- XSS-safe rendering; auth session handling per 13B; no secrets in repo.

### Gate

**PASS** when critical path E2E green and RBAC spot-checks match Android permissions.  
**BLOCKED** on auth or tenant isolation defects.

---

## Phase 13D — PWA + iPhone Safari

### Deliverables

- Web app manifest, icons, theme color, standalone display.  
- Service worker: app shell + optional read cache; **no promise of background sync**.  
- iPhone Safari install instructions for owner.  
- Offline banner + write disabled when navigator offline.

### Files / modules expected

- `web` PWA plugin/config, `manifest.webmanifest`, icons under `web/public/`  
- Short `docs/PWA_IPHONE_NOTES.md` (limitations + install steps)

### Testing

- iPhone Safari: install, login, dashboard, one write path, report download.  
- Desktop install (Chrome) smoke.

### Security acceptance

- SW must not cache authenticated API responses in a way that leaks across users on shared devices without clear logout wipe guidance.

### Gate

**PASS** on real iPhone Safari checklist.  
**BLOCKED** if install or auth broken on iOS.

---

## Phase 13E — Android release hardening

### Deliverables

- Operator-run release signing per `ANDROID_RELEASE.md` (**do not invent/replace production keystore**).  
- Release APK/AAB against staging/production HTTPS.  
- Device E2E from `END_TO_END_QA.md` (core paths).  
- Offline stress sample (L-09): long offline queue, conflict, failed upload recovery.  
- Optional: add minimal `androidTest` smoke if cost-effective.

### Files / modules expected

- `android/app/build.gradle.kts` (config only as needed)  
- QA evidence under `docs/` (report, not code churn)  
- Bugfix only where E2E fails

### Backend

- Staging env recommended; keep demo DB untouched.

### Testing

- Hardware matrix: at least one physical Android device on HTTPS.  
- Unit tests remain green.

### Security acceptance

- Cleartext disabled for release; SQLCipher intact; logout wipe verified.

### Gate

**PASS** signed release + HTTPS E2E.  
**BLOCKED** without operator keystore access (document and wait).

---

## Phase 13F — Production infrastructure & delivery

### Deliverables

- Hosting plan executed **only after purchase approval** (VPS + Postgres or managed DB per Phase 9 options).  
- TLS reverse proxy, env hardening, `CRON_SECRET` month-close job.  
- Backup schedule + restore runbook executed on prod-like host.  
- Web + API DNS; Android `API_BASE_URL` for release.  
- Privacy disclosure + account/data deletion procedure published for the owner.  
- Optional email provider for invites/resets (recommended).

### Files / modules expected

- `docs/DEPLOYMENT_GUIDE.md` updates  
- Server env templates (no secrets committed)  
- Possibly `backend` health/metrics tweaks only

### Testing

- Production smoke: `/health`, login, sync, web login, backup+restore.  
- Confirm demo stack remains isolated if still running.

### Security acceptance

- Registration gated; rate limits on; CORS locked; secrets rotated from demo values; firewall/SSH hygiene.

### Gate

**PASS** when checklist in `DAIRYFARM_PRODUCTION_READINESS_CHECKLIST.md` High items are PASS.  
**BLOCKED** on restore failure or open registration.

---

## Phase 13G — Final polish & acceptance

### Deliverables

- Defect burn-down from web/Android E2E.  
- Owner acceptance against updated feature list (Android + web + PWA).  
- Handoff package: APK, web URL, staff invite process, backup contacts, limitation sheet.  
- Stop/retain demo per owner instruction (do not auto-kill tunnel in this phase without approval).

### Testing

- Acceptance script walkthrough with owner.  
- Regression suite green.

### Gate

**READY TO DELIVER** vs **BLOCKED** with explicit remaining defects.

---

## Recommended first implementation phase

**Start with Phase 13A (Truth & readiness baseline)** after approval.

Rationale: production claims and security docs currently conflict; isolated restore is a High blocker; web work must not start on a false security baseline. 13A is low risk to the live demo and unblocks 13B/13E cleanly.

**Second:** Phase **13B** (backend web-readiness), then parallelize **13C** (web) and **13E** (Android release).

---

## Explicit non-goals during execution

- No historical client import.  
- No production keystore replacement.  
- No demo DB reset / farm data mutation for “fresh start.”  
- No silent security weakening.  
- No full sync-engine rewrite for web v1.  
- No Play/App Store submission unless separately ordered.
