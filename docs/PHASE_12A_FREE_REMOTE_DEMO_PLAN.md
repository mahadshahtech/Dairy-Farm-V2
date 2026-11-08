# Phase 12A — Free Remote Owner Demo Plan

**Verdict: BLOCKED**  
**Budget:** $0 (Cloudflare Quick Tunnel + local Fastify + local Postgres)  
**Date:** 2026-11-01  
**Scope of this phase:** Security and feasibility audit + written plan only.

**Not done in 12A (by design):**

- No public tunnel started  
- No APK sent to the owner  
- No hosting / domain purchase  
- No exposure of the current development database  
- No historical client import  
- No web / PWA work  
- No production signing keystore use or modification  

---

## 1. Executive summary

The Android app has passed functional QA and UI polish. The farm owner in the UAE needs to test personally from an Android phone over mobile data.

Preferred architecture:

```text
[Owner phone UAE]
    --HTTPS--> [*.trycloudflare.com Cloudflare Quick Tunnel]
    --cloudflared--> [127.0.0.1:3010 Fastify HTTP]
    --> [127.0.0.1:5432 Postgres dairyfarm_demo ONLY]
```

This path is **technically feasible** without paid services. It is **not safe to expose the current development stack as-is**. Clear hard blockers before any public URL or remote APK handoff.

---

## 2. Architecture (planned)

```mermaid
flowchart LR
  ownerPhone[OwnerPhone_UAE]
  cfEdge[trycloudflare_HTTPS]
  cloudflared[cloudflared_local]
  fastify[Fastify_301_301_3010]
  demoDb[Postgres_dairyfarm_demo]

  ownerPhone -->|HTTPS| cfEdge
  cfEdge --> cloudflared
  cloudflared -->|HTTP| fastify
  fastify --> demoDb
```

| Component | Role | Cost |
|-----------|------|------|
| Cloudflare Quick Tunnel | Temporary public HTTPS → local HTTP | $0 |
| Fastify (`HOST=0.0.0.0`, `PORT=3010`) | API | Local |
| Postgres `dairyfarm_demo` | Isolated synthetic farm data | Local |
| Android **debug** APK | Built with tunnel HTTPS `API_BASE_URL` | Debug signing only |
| Operator laptop | Must stay powered on, awake, online | Local |

---

## 3. Backend readiness for temporary public HTTPS

### 3.1 What is ready

| Item | Status | Evidence |
|------|--------|----------|
| Listen binding | OK | Defaults `HOST=0.0.0.0`, `PORT=3010` in [`backend/src/config/env.ts`](../backend/src/config/env.ts); started from [`backend/src/index.ts`](../backend/src/index.ts) |
| Local HTTP + proxy TLS | OK | App serves plain HTTP; Quick Tunnel terminates TLS (same pattern as [`docs/DEPLOYMENT_GUIDE.md`](DEPLOYMENT_GUIDE.md)) |
| Auth core | OK | Argon2id; JWT access (`farmId`, `membershipId`, `role`); opaque refresh with rotation |
| Tenant isolation | OK | Services use JWT `farmId`; `requireActiveMembership` re-checks ACTIVE membership; sync asserts membership farm match |
| RBAC | OK | Owner / Manager / Employee via `permissions.ts`; no demo/admin API bypass found |
| Error responses | OK | Generic `internal_error` on 500; no stacks in JSON ([`backend/src/plugins/error-handler.ts`](../backend/src/plugins/error-handler.ts)) |
| Log redaction | OK | Authorization / passwords / tokens redacted in Pino ([`backend/src/app.ts`](../backend/src/app.ts)) |
| Health endpoints | OK | `/`, `/live`, `/ready`, `/health`, `/v1/health` — version/DB status only; no secrets |
| Swagger / HTTP seed | OK | No OpenAPI UI; no HTTP seed/reset (seed is CLI script only) |
| Rate limits present | OK (LAN) | Global 600/min; auth routes 30 / 15 min |

### 3.2 What is not ready for anonymous public exposure

| Item | Severity | Detail |
|------|----------|--------|
| Open farm registration | **BLOCKER** | `POST /v1/auth/register-farm` is unauthenticated ([`backend/src/routes/auth.ts`](../backend/src/routes/auth.ts)); rate-limited only. No `ALLOW_PUBLIC_REGISTRATION` (or equivalent) env gate exists today. |
| Shared `dairyfarm_dev` | **BLOCKER** | Current LAN demos typically use the development database with multiple tenants. Do **not** put this DB behind a public tunnel. |
| Published demo password | **BLOCKER** | [`docs/demo/DEMO_LOGIN.md`](demo/DEMO_LOGIN.md) documents email + `DemoFarm2026!`. Anyone with the tunnel URL can log in. |
| Dev token exposure | **RISK** | `DEV_EXPOSE_RESET_TOKEN` / non-production paths can return reset or invitation tokens. Must be `false` for any public session. |
| CORS in development | **RISK** | Non-production CORS is `origin: true` (reflect any origin). Browser abuse easier if URL leaks. |
| Rate limits behind tunnel | **RISK** | Without validated `TRUST_PROXY` + real client IPs, limits may collapse to a single proxy identity. |
| Quick Tunnel access control | **RISK** | No built-in password/WAF on Quick Tunnel ($0 constraint). Security = short window + strong credentials + registration gated + dedicated DB. |

---

## 4. Isolated demo PostgreSQL plan

**Rule:** Never expose or point the public tunnel API at the current development database.

### 4.1 Target

| Setting | Value |
|---------|--------|
| Database name | `dairyfarm_demo` |
| Contents | Synthetic DEMO farm only (seed script) |
| Connection | Separate env file / process (e.g. `.env.demo`) with its own `DATABASE_URL` |
| Day-to-day dev | Continues on `dairyfarm_dev` — **do not swap casually** |

### 4.2 Procedure (Phase 12B — do not execute in 12A)

1. On local Postgres: `CREATE DATABASE dairyfarm_demo;` (same local server; no cloud DB purchase).  
2. Copy env to a **demo-only** file; set `DATABASE_URL=.../dairyfarm_demo`.  
3. Set `DEV_EXPOSE_RESET_TOKEN=false`.  
4. Run migrations against `dairyfarm_demo` only.  
5. Seed with [`backend/scripts/seed-client-demo-farm.mjs`](../backend/scripts/seed-client-demo-farm.mjs) against the local API (or `DEMO_API_BASE`), using a **new** password (not `DemoFarm2026!`).  
6. Confirm no rows from other farms exist (fresh DB).  
7. Confirm Postgres port **5432 is not** forwarded through the tunnel — only Fastify `:3010`.

### 4.3 What must not be imported

- Historical / live client farm records  
- Restores of production or pilot dumps into `dairyfarm_demo` for this remote session  
- Shared use of `dairyfarm_dev` for the public URL  

---

## 5. Authentication, RBAC, tenant isolation, limits, sensitive data

### 5.1 Authentication

| Control | Assessment |
|---------|------------|
| Login | `POST /v1/auth/login` — Argon2id; rate-limited |
| Session | Short-lived JWT access + DB refresh tokens |
| Password rules | Min 8 chars; letter + number |
| Forgot / reset | Available; must not return `devResetToken` when `DEV_EXPOSE_RESET_TOKEN=false` |
| Registration | **Must be gated** before public exposure |

### 5.2 RBAC and isolation

| Control | Assessment |
|---------|------------|
| JWT `farmId` | All domain queries scoped to claim farm |
| Live membership | `requireActiveMembership` blocks deleted/inactive |
| Cross-farm probes | `GET /v1/farms/:farmId` rejects mismatched farm |
| Sync | Push/pull assert membership farm |
| Client-supplied farmId for data | Not used as authority |

### 5.3 Request limits

| Limit | Value | Caveat for tunnel |
|-------|-------|-------------------|
| Global | 600 / 1 minute | May share one IP behind cloudflared |
| Auth routes | 30 / 15 minutes | Same caveat |
| Sync push | Max 100 ops / batch | OK |
| Sync pull | Max 200 | OK |

Before go-live of a tunnel session: decide whether `TRUST_PROXY=true` is safe for Quick Tunnel forwarded headers; document the choice in the 12B run log.

### 5.4 Sensitive-data exposure checklist

| Surface | Status for public demo |
|---------|------------------------|
| API error JSON stacks | Not returned |
| Auth headers in logs | Redacted |
| Health version string | Acceptable info disclosure |
| `DEV_EXPOSE_RESET_TOKEN` | Must be `false` |
| Android debug HTTP logs | BASIC level; Authorization redacted — still prefer short demo window |
| Local SQL backups under `backups/` | Keep offline; never tunnel Postgres |

---

## 6. Debug endpoints and development credentials

### 6.1 Publicly reachable without auth today

| Route | Action before public tunnel |
|-------|------------------------------|
| `POST /v1/auth/register-farm` | **Disable / gate** (hard blocker) |
| `POST /v1/auth/login` | Keep; use strong unique demo password |
| `POST /v1/auth/forgot-password` | Keep; no token leakage |
| `POST /v1/auth/reset-password` | Keep |
| Health / live / ready | Keep (no secrets) |

### 6.2 Authenticated but note for abuse

| Capability | Note |
|------------|------|
| Sync entity `sync_probe` | Any ACTIVE member on their farm — intentional for offline QA; not cross-tenant |
| Month-closing auto-close | Owner JWT; set `CRON_SECRET` if exposing |

### 6.3 Credentials policy for remote demo

1. Do **not** use the password published in `docs/demo/DEMO_LOGIN.md` for any public URL.  
2. Generate a one-time owner password; share only via private channel (not committed to git).  
3. After the session: rotate password and stop the tunnel.  
4. Do not commit live tunnel URLs or live demo passwords into the repo.

---

## 7. Separate Android demo APK (tunnel URL)

### 7.1 Build rules

| Rule | Detail |
|------|--------|
| Build type | **debug only** (`com.dairyfarm.app.debug`) |
| API URL | `assembleDebug -PapiBaseUrl=https://<subdomain>.trycloudflare.com/` |
| Alternatives | `DAIRYFARM_API_BASE_URL` or `local.properties` `dairyfarm.apiBaseUrl` |
| Resolver | [`android/app/build.gradle.kts`](../android/app/build.gradle.kts) `resolveDebugApiBase()` |
| Network | Debug cleartext config allows HTTP for LAN; **HTTPS tunnel URLs work** without weakening release |
| Existing handoff APK | [`docs/demo/DairyFarm-V2-client-demo-debug.apk`](demo/DairyFarm-V2-client-demo-debug.apk) is baked to LAN `http://192.168.100.108:3010/` — **unusable for UAE remote until rebuilt** |

### 7.2 Production signing — untouched

| Item | Policy |
|------|--------|
| Release keystore (`DAIRYFARM_STORE_*` / `keystore.properties` / `D:\secure\`) | **Do not open, copy, or use** for Phase 12A/12B owner demo |
| Debug keystore | Used for remote demo APK only |
| `assembleRelease` | Out of scope for this free remote demo |

### 7.3 APK handoff (Phase 12B only — not now)

1. Start tunnel; capture HTTPS URL.  
2. Rebuild debug APK with that exact base URL (trailing slash).  
3. Smoke-test on local Vivo over **mobile data**.  
4. Only then side-load to owner (private channel).  
5. If tunnel URL rotates → rebuild + reinstall APK (URL is compile-time `BuildConfig`).

---

## 8. Tunnel lifecycle (planned runbook — execute in 12B)

### 8.1 Prerequisites

- [ ] Hard blockers in §10 cleared  
- [ ] `dairyfarm_demo` migrated and seeded  
- [ ] Demo API process using demo env only  
- [ ] `cloudflared` installed locally (free binary)  
- [ ] Laptop sleep disabled for the session window  
- [ ] Postgres not exposed publicly  

### 8.2 Startup (order)

1. Start Postgres (local).  
2. Start Fastify with **demo** `DATABASE_URL` and `DEV_EXPOSE_RESET_TOKEN=false`, registration gated.  
3. Verify locally: `GET http://127.0.0.1:3010/health`.  
4. Start Quick Tunnel, e.g. `cloudflared tunnel --url http://127.0.0.1:3010`.  
5. Copy the `https://….trycloudflare.com` URL.  
6. Rebuild debug APK with that URL; install and smoke-test on mobile data.  
7. Share APK + login privately; set an end time.

### 8.3 Shutdown / revocation

| Action | Effect |
|--------|--------|
| Stop `cloudflared` | **Immediate** public access cut |
| Stop Fastify | API offline even on LAN |
| Rotate demo password | Invalidates known credentials |
| Discard old APK | Old URL in `BuildConfig` becomes useless after tunnel stop |

### 8.4 URL rotation

1. Stop `cloudflared`.  
2. Start a new Quick Tunnel (new hostname).  
3. Rebuild APK with new `-PapiBaseUrl`.  
4. Reinstall on owner device.  
5. Do not leave old APKs circulating.

### 8.5 Laptop must remain on

Document for the operator and the owner:

> The development laptop must stay **powered on**, **plugged in**, **awake (no sleep/hibernate)**, and **connected to the internet** for the entire remote test window. If the laptop sleeps, loses Wi‑Fi, or the API/`cloudflared` process dies, the owner’s app will fail to sync or log in.

---

## 9. Remote testing over mobile data

| Step | Owner | Operator |
|------|-------|----------|
| Install | Side-load debug APK (unknown sources) | Provide APK + install tip |
| Network | Mobile data or any internet | No VPN required on owner phone |
| Login | Demo email + one-time password | Confirm farm name shows DEMO label |
| Sync | Online sync after mutations | Watch API logs for 401/5xx |
| Offline | Airplane mode optional smoke | Reconnect should flush outbox |
| End | Uninstall or leave idle | Stop tunnel; rotate password |

LAN Wi‑Fi between owner and laptop is **not** required when the tunnel URL is baked into the APK.

---

## 10. Blockers before any public exposure

| # | Blocker | Clearance criteria |
|---|---------|-------------------|
| B1 | Open `POST /v1/auth/register-farm` | Env gate (e.g. `ALLOW_PUBLIC_REGISTRATION=false`) returns 403/404; verified with curl |
| B2 | Shared development DB | Dedicated `dairyfarm_demo` with migrate + synthetic seed only |
| B3 | Published demo password | New password; not committed; `DemoFarm2026!` not used on public URL |
| B4 | Dev token leakage | `DEV_EXPOSE_RESET_TOKEN=false` in demo process env |
| B5 | Tunnel APK | Debug APK rebuilt for the live HTTPS tunnel URL (after tunnel exists) |
| B6 | Operator runbook readiness | This document followed; laptop sleep disabled; stop/revoke practiced once privately |

**Until B1–B4 are cleared: do not start a public tunnel. Until B5–B6: do not send an APK to the owner.**

---

## 11. Risks accepted only after READY (short time-box)

1. Quick Tunnel URL obscurity is not authentication.  
2. Rate limits may be weaker behind the proxy.  
3. Development CORS if `NODE_ENV=development`.  
4. Operator laptop availability is a single point of failure.  
5. Debug APK is not Play Store–signed; owner must allow side-load.

---

## 12. Exact next steps (Phase 12B+)

1. **Implement registration gate** — `ALLOW_PUBLIC_REGISTRATION` (or equivalent) defaulting to false for demo/tunnel profile; unit/integration test that register is rejected when disabled.  
2. **Create `dairyfarm_demo`** — separate env file; migrate; seed synthetic farm with a **new** password; verify isolation.  
3. **Demo env harden** — `DEV_EXPOSE_RESET_TOKEN=false`; confirm forgot-password does not return tokens.  
4. **Private dry-run** — start Fastify + cloudflared locally; hit health over HTTPS URL from phone mobile data; **do not** share URL yet.  
5. **Rebuild debug APK** with tunnel HTTPS base; smoke on Vivo (mobile data).  
6. **Time-boxed owner session** — send APK + credentials privately; operator stays online; stop tunnel at end; rotate password.  

**Still forbidden in 12B unless explicitly re-scoped:** paid hosting, custom domains, historical imports, web/PWA, production keystore.

---

## 13. Restrictions checklist (12A compliance)

| Restriction | 12A status |
|-------------|------------|
| Do not purchase hosting / domains / services | Observed |
| Do not expose current development database | Observed (plan only; not started) |
| Do not start a public tunnel yet | Observed |
| Do not send an APK to the owner yet | Observed |
| Do not import historical client records | Observed |
| Do not begin web / PWA development | Observed |
| Do not touch production signing keys | Observed |

---

## 14. Final status

| Question | Answer |
|----------|--------|
| Is free remote demo via Quick Tunnel feasible? | **Yes**, after guardrails |
| Is the current stack safe to expose today? | **No** |
| **Phase 12A verdict** | **BLOCKED** |
| Resume when | Hard blockers B1–B4 cleared; then execute §12 as Phase 12B |

**Stop here.** No tunnel, no owner APK, no paid services, no production keys.
