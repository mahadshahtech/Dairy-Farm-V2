# Phase 13B — Web Backend Readiness Report

**Date:** 2026-11-07  
**Authorization:** Phase 13B approved after 13A PASS  
**API version:** `0.14.0` (phase metadata **13**)  
**Verdict:** **PASS**

Backend is prepared for a responsive web / PWA client without weakening Android sync security. No web frontend, hosting purchase, demo DB mutation, tunnel rotation, or keystore changes.

---

## PASS gate

| # | Criterion | Result |
|---|-----------|--------|
| 1 | Required web REST workflows supported | **PASS** — thin REST writes over `SyncService.push` for all sync entity types used by farm ops |
| 2 | Browser auth + session security verified | **PASS** — web JWT audience, HttpOnly cookies, CSRF, CORS credentials rules |
| 3 | Farm isolation + RBAC tests | **PASS** — existing suites + 13B switch-farm / REST tests |
| 4 | Android regression | **PASS** — prior phase Vitest suites green with default `dairyfarm-android` audience |
| 5 | OpenAPI matches behavior | **PASS** — `backend/openapi/openapi.yaml` |
| 6 | Demo / signing assets preserved | **PASS** |

---

## 1. API coverage (audit summary)

| Domain | Reads (pre-13B) | Writes |
|--------|-----------------|--------|
| Auth / me / farm settings | REST | REST (+ switch-farm, memberships) |
| Team / month closing / reports / alerts | REST | REST |
| Customers, sales, payments, expenses, cattle, production, inventory, care | REST GET | **Sync** historically; **REST façades** added in 13B |
| Farm activity | REST GET | N/A (derived) |

Sync contract `POST /v1/sync/push` + `GET /v1/sync/pull` **unchanged** for Android.

---

## 2. Implemented endpoints (new / extended)

### Auth & multi-farm

| Method | Path | Notes |
|--------|------|-------|
| POST | `/v1/auth/login` | `client`, `cookieSession`, optional `membershipId` |
| POST | `/v1/auth/register-farm` | `client`, `cookieSession`, audience-aware |
| POST | `/v1/auth/refresh` | Body **or** `df_refresh` cookie |
| POST | `/v1/auth/logout` | Body **or** cookie; clears web cookies |
| POST | `/v1/auth/switch-farm` | Server verifies ACTIVE membership ownership |
| GET | `/v1/me/memberships` | Farm switcher list |

### REST write façades (all → `SyncService.push`)

`POST` collection + `PATCH`/`DELETE` item for:

- `/v1/customers`, `/v1/milk-sales`, `/v1/payments`
- `/v1/expense-categories`, `/v1/expenses`
- `/v1/cattle`, `/v1/milk-productions`
- `/v1/inventory/categories|items|movements`
- `/v1/feed-types`, `/v1/feed-consumptions`
- `/v1/health-events`, `/v1/breeding-events`
- `/v1/care/activities`

Body shape: `{ id?, operationId?, expectedVersion?, payload }` — inherits idempotency, optimistic concurrency, RBAC, period locks from sync.

---

## 3. Authentication architecture

```
Android: identifier/password → access JWT aud=dairyfarm-android + opaque refresh (body)
Web:     client=web → access JWT aud=dairyfarm-web + optional HttpOnly cookies
         df_access (HttpOnly) + df_refresh (HttpOnly) + df_csrf (readable)
         Mutating cookie requests require X-CSRF-Token == df_csrf
```

| Property | Behavior |
|----------|----------|
| Issuer | `dairyfarm-api` (verified) |
| Audience | `dairyfarm-android` \| `dairyfarm-web` (verify accepts both; sign per client) |
| Token type | `tokenUse: access` on new tokens; legacy android tokens without claim still accepted |
| Refresh | Opaque DB tokens; rotation + reuse detection unchanged |
| CORS | Explicit origins + `credentials` when allow-listed; production refuses `*` / `true` |
| Cookies | `Secure` in production (`COOKIE_SECURE`); `SameSite=Lax`; `HttpOnly` on access/refresh |

**Not weaker than Android:** same password hashing, membership checks, refresh rotation; CSRF added for cookie path.

---

## 4. Invitation / password reset

| Item | Behavior |
|------|----------|
| Token issuance | Opaque, hashed at rest, TTL, single-use (reset) / expiry (invite) |
| Public API exposure | **Only** when `DEV_EXPOSE_RESET_TOKEN=true` (forbidden in production) |
| Email | `EMAIL_PROVIDER=none\|console` via `EmailProvider` abstraction; no paid provider required |
| Console adapter | Dev/test only; refused in production boot |

---

## 5. Security verification (tests)

| Area | Evidence |
|------|----------|
| Web audience + tokenUse | `phase13b-web-auth.test.ts` |
| Android default audience | same file |
| Bad issuer / bad tokenUse | same file |
| CSRF required for cookie POST | same file |
| Farm switch + fake membershipId | same file |
| Cookie refresh/logout | same file |
| Reset token hidden when flag false | same file |
| REST create + idempotency | `phase13b-rest-writes.test.ts` |
| Version conflict | same file |
| Prior RBAC / isolation / sync / closing | existing phase suites |

---

## 6. Test counts

| Suite | Result (2026-11-07) |
|-------|---------------------|
| Backend Vitest | **PASS** — **24** files, **108** tests (`backups/phase13b-backend-test-final.log`) |
| New 13B tests | `phase13b-web-auth.test.ts` (7) + `phase13b-rest-writes.test.ts` (3) |
| Typecheck | `npm run typecheck` **PASS** |

---

## 7. Android compatibility

- Default login/register/refresh without `client=web` still issues **`dairyfarm-android`** tokens.
- `verifyAccessToken` accepts both audiences so mixed deployments work.
- Sync push/pull payloads and entity types unchanged.
- No Android app code modified in 13B.

---

## 8. Preservation

| Asset | Status |
|-------|--------|
| `dairyfarm_demo` | Not modified |
| Owner Cloudflare tunnel | Not started/rotated (already down pre-13B) |
| `D:\secure\dairyfarm-release.keystore` | Untouched (mtime 2026-10-29) |
| Historical import | Not performed |

---

## 9. Remaining blockers (not 13B scope)

| Item | Status |
|------|--------|
| Web UI / PWA | **FAIL** — Phase 13C/13D |
| Signed Android release HTTPS E2E | **BLOCKED** — Phase 13E |
| Stable hosting / TLS | **BLOCKED** — Phase 13F |
| Real email provider (SendGrid/etc.) | Optional post-go-live |
| Remote GitHub Actions | **NOT TESTED** (no `.git` in workspace) |

---

## 10. Files touched (high level)

- `src/lib/jwt.ts`, `cookies.ts`, `csrf.ts`, `web-session.ts`, `rest-sync.ts`
- `src/config/env.ts`, `src/plugins/auth.ts`, `src/app.ts`
- `src/services/auth-service.ts`, `email-service.ts`, `team-service.ts`
- `src/routes/auth.ts`, `me.ts`, `rest-writes.ts`
- `openapi/openapi.yaml`, `.env.example`
- Tests: `phase13b-*.test.ts`, `health.test.ts` (phase metadata)
- Docs: this report + production checklist update

---

## Recommendation

**Proceed to Phase 13C — Responsive web MVP**, consuming:

- `client: "web"` + cookie/CSRF session
- `/v1/me/memberships` + `/v1/auth/switch-farm`
- REST writes **or** sync push (same rules)
- OpenAPI as contract reference

Do not purchase hosting or start PWA polish until 13C desktop/tablet flows are approved.
