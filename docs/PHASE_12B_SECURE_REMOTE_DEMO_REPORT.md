# Phase 12B — Secure Free Remote Demo Setup

**Verdict: BLOCKED** (security blockers cleared; Cloudflare Quick Tunnel dry-run failed in this environment)  
**Date:** 2026-11-01  
**Budget:** $0  
**Owner handoff:** **Not started** — stop after preparation; wait for approval before sending APK or credentials.

---

## Executive summary

Phase 12A blockers **B1–B4 are resolved** with automated verification. An isolated `dairyfarm_demo` database is migrated and seeded with synthetic data only. Demo credentials live **outside the repository**. Public farm registration is gated. Reset/invite tokens are not returned unless `DEV_EXPOSE_RESET_TOKEN=true`.

Remote demo preparation is **not complete**: Cloudflare Quick Tunnel could not be established from this laptop (`api.trycloudflare.com` connection timeout). Without a public HTTPS URL, a tunnel-bound debug APK cannot be built or tested over the public internet. **Do not distribute** the APK or credentials to the owner yet.

| Area | Result |
|------|--------|
| B1 Registration gate | **PASS** |
| B2 Isolated `dairyfarm_demo` | **PASS** |
| B3 Strong demo password (outside repo, not printed) | **PASS** |
| B4 `DEV_EXPOSE_RESET_TOKEN=false` | **PASS** |
| Security verification suite | **PASS** (15/15) |
| Cloudflare Quick Tunnel dry-run | **FAIL** (API timeout) |
| Public HTTPS APK test | **NOT DONE** (blocked by tunnel) |
| Ready for private owner distribution | **NO** |

---

## 1. Public farm registration gate

**Change:** `ALLOW_PUBLIC_REGISTRATION` in [`backend/src/config/env.ts`](../backend/src/config/env.ts).

| Environment | Default when unset |
|-------------|--------------------|
| `development` / `test` | `true` (local onboarding preserved) |
| `production` | `false` (hard-fail if set `true`) |
| Remote demo `.env` | **`false` explicitly** |

`POST /v1/auth/register-farm` returns **403** when disabled ([`backend/src/routes/auth.ts`](../backend/src/routes/auth.ts)).

**Tests:** `backend/tests/auth.test.ts` (gated registration), `backend/tests/phase12-production-env.test.ts`.

**Live check (demo API):** unauthenticated register → **403**.

---

## 2. Isolated demo database

| Item | Value |
|------|--------|
| Database | `dairyfarm_demo` |
| Role | `dairyfarm_demo` (login, owns DB; least privilege vs app `dairyfarm` on `dairyfarm_dev`) |
| Migrations | Applied (36 public tables) |
| Seed | Synthetic DEMO farm only via `backend/scripts/seed-client-demo-farm.mjs` |
| `dairyfarm_dev` | **Unmodified** (farm count remained 1804 after demo work) |

Demo env file (outside git): `D:\secure\dairyfarm-demo\.env`  
Seed-only profile (registration temporarily allowed): `D:\secure\dairyfarm-demo\.env.seed`  
Load via `DAIRYFARM_ENV_FILE` (overrides ambient `DATABASE_URL`).

**Not done / not applicable:** no historical client import; no copy from `dairyfarm_dev`.

---

## 3. Demo account security

| Control | Status |
|---------|--------|
| New strong password (not `DemoFarm2026!`) | Generated; seed refuses the retired password |
| Printed in terminal / chat / report | **No** |
| Stored in git | **No** — repo `docs/demo/DEMO_LOGIN.*` sanitized |
| Stored securely | `D:\secure\dairyfarm-demo\DEMO_LOGIN.json` (+ companion `.md`) |
| Role | OWNER on the single synthetic DEMO farm only |
| Immediate revoke | `D:\secure\dairyfarm-demo\STOP_AND_REVOKE.ps1` + `REVOKE.md` (stop tunnel/API; optionally `INACTIVE` user / password change) |

---

## 4. Reset-token security

| Control | Status |
|---------|--------|
| Demo `.env` | `DEV_EXPOSE_RESET_TOKEN=false` |
| Auth forgot-password | Exposes `devResetToken` **only** when flag is `true` (no longer inferred from `NODE_ENV`) |
| Team invitations | Same flag-only rule for invitation tokens |
| Live check | Forgot-password **200** with **no** `devResetToken` |
| Debug HTTP routes | None found beyond normal health/auth/domain APIs |

---

## 5. Security verification results

Executed against the locked demo API (`DAIRYFARM_ENV_FILE=D:\secure\dairyfarm-demo\.env`). Evidence file (local only): `D:\secure\dairyfarm-demo\SECURITY_VERIFY.json`.

| Check | Result |
|-------|--------|
| Registration gated (403) | PASS |
| Demo owner login | PASS |
| Authenticated `/v1/me` | PASS |
| Reset token absent in response | PASS |
| Invalid password (401) | PASS |
| Invalid / missing session (401) | PASS |
| Cross-farm probe (403) | PASS |
| Cattle / inventory / finance reads | PASS |
| Auth rate limit (429) | PASS |
| Refresh rejected after logout | PASS |
| Demo DB single farm | PASS |
| Live password absent from repo login card | PASS |

**Secrets in source control:** live demo password not in repo; `.env` / `.env.demo` gitignored; seed no longer writes credentials under `docs/demo/`.

---

## 6. Remote demo preparation (tunnel + APK)

### 6.1 Cloudflare Quick Tunnel dry-run — FAIL

- `cloudflared` installed (free): `2026.10.7`
- Command: `cloudflared tunnel --url http://127.0.0.1:3010`
- Result: **`failed to request quick Tunnel: Post "https://api.trycloudflare.com/tunnel": context deadline exceeded`**
- `https://cloudflare.com` reachable; **`https://api.trycloudflare.com` times out** from this network
- Retries: multiple; same failure

**Implication:** no public HTTPS URL → no tunnel APK → no owner-phone-over-mobile-data test in this phase.

Operator scripts prepared for when the API is reachable:

- `D:\secure\dairyfarm-demo\START_REMOTE_DEMO.ps1`
- `D:\secure\dairyfarm-demo\STOP_AND_REVOKE.ps1`
- `D:\secure\dairyfarm-demo\BUILD_TUNNEL_APK.ps1 -TunnelHttpsUrl https://….trycloudflare.com`

### 6.2 Local debug APK (not for owner distribution)

| Item | Status |
|------|--------|
| Built | `assembleDebug` with `DAIRYFARM_API_BASE_URL=http://127.0.0.1:3010/` |
| Installed on Vivo V2109 | Success (`com.dairyfarm.app.debug`) |
| Transport | `adb reverse tcp:3010` (LAN/USB only — **not** public HTTPS) |
| Copy outside repo | `D:\secure\dairyfarm-demo\dairyfarm-debug-localreverse.apk` |
| Ready for private owner send | **NO** |

### 6.3 Laptop requirement

The owner demo (when unblocked) **requires the operator laptop to stay powered on, awake, and online** for the entire test window (Fastify + Postgres + `cloudflared`). Stopping the tunnel or sleeping the PC ends access immediately.

---

## 7. Restrictions compliance

| Restriction | Compliance |
|-------------|------------|
| $0 budget | Met (local Postgres, winget cloudflared, Quick Tunnel attempt) |
| No historical client import | Met |
| No web/PWA | Met |
| No production signing keys | Met (debug APK only) |
| No APK/credentials sent to owner | Met |
| No exposure of `dairyfarm_dev` | Met |
| Stop if security blocker remains | Security blockers cleared; **stopped before public exposure** due to tunnel failure |

---

## 8. Unblock checklist (before owner send)

1. Restore reachability to `https://api.trycloudflare.com` (network/firewall/DNS), then re-run Quick Tunnel dry-run.  
2. Confirm `https://<subdomain>.trycloudflare.com/health` returns OK.  
3. Run `BUILD_TUNNEL_APK.ps1` with that HTTPS URL; install on a test phone **over mobile data**.  
4. Re-verify login, inventory, cattle care, activity history, finance, sync through the tunnel.  
5. Confirm registration still 403 and forgot-password still omits tokens on the public URL.  
6. Only after operator approval: send APK + credentials privately; keep session short; run `STOP_AND_REVOKE.ps1` afterward.

---

## 9. Verdict

**PHASE 12B: BLOCKED**

- Security preparation for a free remote demo: **ready** (B1–B4 + verification PASS).  
- Public tunnel + HTTPS demo APK for owner distribution: **not ready** (Quick Tunnel API unreachable).  
- **Do not send** the APK or credentials to the owner until the unblock checklist is complete and explicitly approved.
