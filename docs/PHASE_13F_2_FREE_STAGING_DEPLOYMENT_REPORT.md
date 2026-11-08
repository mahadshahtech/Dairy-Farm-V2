# Phase 13F.2 — Free HTTPS Staging Deployment Report

**Date:** 2026-11-08 (resumed with Cursor Neon + Render integrations)  
**Authorization:** Free-tier staging only ($0). No paid plans, cards, trial upgrades, or production deploy.  
**Verdict:** **PARTIAL**

| Track | Result |
|-------|--------|
| Neon Free staging DB + migrations + synthetic seed | **PASS** |
| Render Free HTTPS web deploy | **BLOCKED** (no Git repository accessible to Render; GitHub token cannot create repos) |
| Public HTTPS / same-origin / browser E2E | **NOT TESTED** (no Render URL) |
| Android hardware E2E | **NOT TESTED** — Phase **13E.1** remains **BLOCKED** |
| Spend | **$0** (Neon org plan `free`; no Render service created) |

Secrets, connection strings, and passwords are **not** recorded in this document.

---

## 1. Integration access (verified this session)

| Integration | Namespace status | Evidence |
|-------------|------------------|----------|
| **Neon** | `ready` | `list_organizations` → org `Mahad` (`org-old-bonus-03549410`), **`plan: free`** |
| **Render** | `ready` | `list_workspaces` → single workspace **My Workspace** (`tea-daeimtlbedkc73de5tig`) |
| GitHub (for Render source) | Authenticated as `mahadshahtech` | `create_repository` → **403** Resource not accessible by personal access token |
| Local git | **Absent** | `fatal: not a git repository` under `D:\Projects\DairyFarm V2` |
| Cursor Origin | No namespaces | Cannot host deploy source there |

**Free / card check:** Neon organization plan is explicitly **`free`**. Render `create_web_service` supports `plan: free` (default). No payment card was added. No paid Render or Neon resources were created.

**Render workspace:** Only one workspace exists (`My Workspace`). Services were listed with that `workspaceId` → empty / null (no existing DairyFarm staging service).

---

## 2. Existing resources inspected (before create)

### Neon

| Project | Action |
|---------|--------|
| `peshawar-wholesale-preview` | Left untouched |
| `DairyFarm` (`red-glitter-53316986`) | Inspected only — default branch **archived**, contains an older/unrelated schema (`platform_users`, `plans`, etc.). **Not used** for V2 staging |

### Render

No existing DairyFarm staging web service found in the workspace.

---

## 3. Neon staging created (minimum free resources)

| Field | Value (non-secret) |
|-------|--------------------|
| Project name | `dairyfarm-v2-staging-13f2` |
| Project id | `dry-wildflower-27857654` |
| Region | `aws-ap-southeast-1` |
| Postgres | 17 |
| Branch | `staging` (`br-royal-butterfly-a1uutw5d`) |
| Database | `dairyfarm_staging` |
| Compute | 0.25–0.25 CU (Free-compatible) |
| Org plan | `free` |

**Isolation checks (SQL):**

| Metric | Result |
|--------|--------|
| `farms` count | 1 |
| Farm name | `13F2 Staging Synthetic Farm` |
| `users` / `memberships` | 1 / 1 |
| Touched `dairyfarm_dev` / `dairyfarm_demo` | **No** (cloud Neon only) |
| Owner demo / tunnel / keystore | **Untouched** |

**Migrations:** applied successfully via `backend/scripts/seed-staging-13f2.mjs` (Drizzle).  
**Seed:** synthetic owner via `AuthService.registerFarm` (HTTP registration remains disabled).  
**Local artifacts (gitignored):** `backend/.local-staging-13f2/` (`.env`, login card, `DATABASE_URL.txt` — do not commit).

**Staging gates in generated env:**

- `ALLOW_PUBLIC_REGISTRATION=false`
- `DEV_EXPOSE_RESET_TOKEN=false`
- `COOKIE_SECURE=true`
- `TRUST_PROXY=true`
- `DB_POOL_MAX=5`
- `CORS_ORIGINS=` (same-origin when UI is served)

**Postgres exposure:** Neon Free provides a TLS + password endpoint (no VPC). Connection string kept local only; not printed here. Not equivalent to an unauthenticated open port.

---

## 4. Render deploy — BLOCKED

Render Free Docker deploy requires a Git repository URL (`create_web_service.repo`). This workspace has **no `.git`**, and creating `mahadshahtech/dairyfarm-v2-staging` failed with GitHub **403** (token lacks repo-create scope).

Prepared but **not executed** against Render:

- Root `Dockerfile` (API + `web/dist`)
- `render.yaml` (`plan: free`, no Render Postgres)
- Same-origin static serving (`WEB_STATIC_ROOT`)

**No Render web service was created** (avoids a half-configured billable or failed deploy).

### Owner actions required to unblock Render

1. Create a **private** GitHub repository (e.g. `dairyfarm-v2-staging`) in the browser (token cannot).  
2. Initialize git in this project folder, commit the staging-ready tree (respect `.gitignore` — especially `.local-staging-13f2/`), and push.  
3. In Render Dashboard → connect that GitHub repo (or grant the Cursor GitHub integration `repo` create/push scopes and ask to resume).  
4. Confirm Render workspace **My Workspace** (`tea-daeimtlbedkc73de5tig`) is the intended target.  
5. Authorize resume: create **Free** web service + set env vars from local `backend/.local-staging-13f2/` (paste secrets only in Render dashboard, never in chat).

Optional safer path: expand the GitHub personal access token / Cursor GitHub integration permissions so the agent can create the private repo and push.

---

## 5. Android staging configuration

| Item | Status |
|------|--------|
| Build notes | Ready — `docs/android-staging-13f2-build.md` |
| Signed APK with staging URL | **NOT DONE** (no `*.onrender.com` URL) |
| Keystore | **Untouched** |
| Prior release artifacts | **Not overwritten** |

---

## 6. Verification

| Suite | Result |
|-------|--------|
| Neon SQL isolation | **PASS** (synthetic farm only) |
| Web unit tests | **PASS** — 6 files / 13 tests |
| Backend auth/health/13B web-auth (targeted, 30s timeout) | **PASS** |
| Backend full `npm test` | **PARTIAL** — first run contaminated by staging `DAIRYFARM_ENV_FILE` (registration 403); cleaned re-run still had timeouts on slower suites (28 failed / 77 passed). Targeted auth suites green after cleanup. Full green suite should be re-run on a clean shell before calling regression PASS. |
| Browser E2E vs staging HTTPS | **NOT TESTED** |
| HTTPS `/live` `/ready` `/health` on Render | **NOT TESTED** |
| CSRF / cookies on staging host | **NOT TESTED** |
| Android hardware | **NOT TESTED** — `adb` unavailable; **13E.1 BLOCKED** |

---

## 7. Free-tier limitations (still apply after Render is up)

- Render Free: ~15 min idle spin-down; ~1 min cold start; ephemeral disk  
- Neon Free: scale-to-zero; 1 GB storage / CU-hour caps  
- Not suitable for live farm production  

---

## 8. Revised PASS / PARTIAL / BLOCKED

| Gate | Result |
|------|--------|
| Neon + Render MCP authenticated | **PASS** |
| Neon Free without card | **PASS** |
| Isolated Neon staging + migrate + synthetic seed | **PASS** |
| Render Free HTTPS deploy | **BLOCKED** (Git source) |
| Same-origin staging URL live | **BLOCKED** |
| Browser E2E / HTTPS auth proof | **BLOCKED** |
| Android hardware / 13E.1 | **BLOCKED** / **NOT TESTED** |
| **Phase 13F.2 overall** | **PARTIAL** |

---

## Stop

Neon free staging database is live and seeded with synthetic data only.  
**Awaiting owner Git repository** (or GitHub token scopes) before creating the Render Free web service and completing HTTPS verification.

Do not paste `DATABASE_URL`, JWT secrets, or staging passwords into chat.
