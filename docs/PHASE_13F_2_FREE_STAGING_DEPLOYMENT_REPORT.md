# Phase 13F.2 — Free HTTPS Staging Deployment Report

**Date:** 2026-11-08 (Render Free deploy attempt)  
**Authorization:** One Render Free web service + existing Neon Free staging; **$0** / no payment card.  
**Verdict:** **PARTIAL** (Neon staging remains live) / Render deploy **BLOCKED**

| Track | Result |
|-------|--------|
| GitHub private source (`Dairy-Farm-V2` / `main`) | **PASS** (prior push) |
| Neon Free `dairyfarm-v2-staging-13f2` | **PASS** (unchanged; synthetic seed retained) |
| Render Free web service create | **BLOCKED** — HTTP **402** Payment information required |
| Public HTTPS hostname | **none** |
| Browser / Android hardware E2E | **NOT TESTED** |
| Spend | **$0** — no Render resource created |

Secrets, connection strings, and passwords are **not** recorded in this document.

---

## 1. Pre-deploy verification

| Check | Result |
|-------|--------|
| Render MCP authenticated | **Yes** — workspace `My Workspace` (`tea-daeimtlbedkc73de5tig`) |
| Neon MCP / Free org | **Yes** — project `dairyfarm-v2-staging-13f2` (`dry-wildflower-27857654`) |
| GitHub repo private + Dockerfile / `render.yaml` | **Yes** |
| Staging secrets in git | **No** (gitignored `.local-staging-13f2/`) |
| Free plan requested | `plan: free`, region `singapore`, runtime `docker` |
| Payment card on Render | **Required by Render API** despite Free plan |

### Render create attempt (exact outcome)

```
create_web_service → 402
Payment information is required to complete this request.
To add a card, visit https://dashboard.render.com/billing
```

**No** web service, disk, or paid instance was created. This conflicts with the phase rule **never add a payment card** / **maximum spend $0**, so deployment stopped.

---

## 2. Deployment safety audit (code — ready when hosting unblocks)

| Topic | Assessment |
|-------|------------|
| Docker image | Multi-stage: build `web/dist` + `backend/dist`; runtime serves both |
| Same-origin UI | `WEB_STATIC_ROOT=/app/public` via `@fastify/static` |
| Health check | `/live` (liveness; no DB). `/ready` for DB readiness |
| PORT binding | `PORT` from env (Render injects); `HOST=0.0.0.0` |
| Trusted proxy / HTTPS cookies | `TRUST_PROXY=true`, `COOKIE_SECURE=true` |
| Registration / reset tokens | Forced `false` in staging profile |
| JWT | Distinct access/refresh secrets ≥32 chars (local staging profile) |
| DB pool | `DB_POOL_MAX=5` for Neon Free |
| CORS | Empty = same-origin (correct for single hostname) |

### Ephemeral filesystem / uploads (**important**)

Cattle photos and expense receipts write under `UPLOAD_ROOT` on the **local disk** (`cattle-service`, `expense-service`).

**Render Free has no persistent disk.** Uploads are **lost** on spin-down, redeploy, and restart.

| Feature | Durable on Free Render? |
|---------|-------------------------|
| Postgres data (Neon) | **Yes** |
| Auth / cattle rows / inventory / milk (DB) | **Yes** |
| Cattle photos / expense receipt **files** | **No** — ephemeral only |
| Claiming durable media storage | **Must not** until object storage (e.g. B2) is wired |

---

## 3. Deploy results

| Item | Status |
|------|--------|
| Service name intended | `dairyfarm-staging` |
| Service created | **No** |
| Build / deploy logs | **N/A** (create rejected before provision) |
| HTTPS URL | **none** |
| Neon connectivity from Render | **NOT TESTED** (no service) |

---

## 4. Public HTTPS / workflows

| Test | Status |
|------|--------|
| `/live` `/ready` `/health` | **NOT TESTED** |
| React frontend | **NOT TESTED** |
| Login / logout / refresh / CSRF | **NOT TESTED** |
| Farm isolation / cattle / inventory / milk | **NOT TESTED** |
| Browser E2E / mobile viewport | **NOT TESTED** |
| Cold-start / spin-down | **NOT TESTED** (documented as Free-tier risk) |

---

## 5. Android readiness

| Item | Status |
|------|--------|
| Staging HTTPS URL for `-PapiBaseUrl=` | **Unavailable** |
| Signed APK rebuild | **Not performed** |
| Keystore | **Untouched** |
| Hardware E2E | **NOT TESTED** — `adb` unavailable |
| Phase **13E.1** | Remains **BLOCKED** |

Build notes remain in `docs/android-staging-13f2-build.md` for when a URL exists.

---

## 6. Local regression (this session)

| Suite | Result |
|-------|--------|
| Backend `auth` + `health` + `phase13b-web-auth` | **PASS** — 3 files / **20** tests |
| Web unit tests | **PASS** — 6 files / **13** tests |
| Full backend suite | Not re-run in full this attempt |
| Staging HTTPS E2E | **NOT TESTED** (no Render URL) |

---

## 7. Remaining blockers

1. **Render billing gate (402)** — Free web service create requires a payment method on this account. Adding a card is **outside** current $0 / no-card authorization; owner must explicitly approve that policy exception **or** choose another no-card host.  
2. No public HTTPS URL → browser E2E and Android signed staging blocked.  
3. Upload durability on Free Render remains architecturally limited even after deploy.  
4. Phase 13E.1 device + HTTPS still open.

### Owner options (choose explicitly)

| Option | Implication |
|--------|-------------|
| **A.** Add a Render payment method, keep Free instance, authorize resume | May stay $0 if usage stays in Free limits; card on file |
| **B.** Keep no-card rule; pick alternate free host from 13F.1 assessment | New research/deploy path |
| **C.** Pause cloud HTTPS staging | Neon staging DB can remain for later |

---

## 8. PASS / PARTIAL / BLOCKED

| Gate | Result |
|------|--------|
| Neon Free staging + synthetic data | **PASS** |
| GitHub private deploy source | **PASS** |
| Render Free HTTPS service | **BLOCKED** (402 payment required) |
| End-to-end staging proof | **BLOCKED** |
| Android hardware / 13E.1 | **NOT TESTED** / **BLOCKED** |
| **Phase 13F.2 overall** | **PARTIAL** |

---

## Stop

No Render service was created. No paid resources. Neon staging and GitHub repo unchanged for this attempt. Awaiting owner decision on Render billing exception vs alternate hosting.
