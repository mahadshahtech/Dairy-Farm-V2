# Release Readiness Matrix — DairyFarm V2 (Phase 13A refresh)

**Date:** 2026-11-07  
**Product version:** backend `0.13.0` / Android `0.13.0`  
**Overall:** **NOT APPROVED for unrestricted real-farm production** — High restore blocker cleared; signed HTTPS release E2E, stable hosting, and web/PWA remain open.

Statuses: **PASS** | **FAIL** | **BLOCKED** | **NOT TESTED** | **PARTIAL**

Unexecuted checks are never marked PASS.

---

## Critical controls

| Control | Status | Evidence |
|---------|--------|----------|
| Farm isolation | **PASS** | Multi-phase API tests |
| RBAC + live membership | **PASS** | auth/sync/team/finance tests |
| JWT + refresh handling | **PASS** | auth tests (rotation, reuse, logout) |
| Production env guards | **PASS** | `phase12-production-env` + `env.ts` |
| HTTPS / cleartext policy | **PASS** (config) | Network security XML; release API HTTPS default |
| Rate limit + secure headers | **PASS** | `app.ts`, `security-headers.ts` |
| Money / financial integrity | **PASS** | `phase12-financial-integrity`, phase5/8 |
| Sync idempotency + conflicts | **PASS** | sync + phase3/6/12 |
| Month close immutability | **PASS** | phase10 + e2e |
| Room at-rest encryption | **PASS** | SQLCipher + Keystore passphrase; see `SECURITY_AUDIT.md` residual risks |
| Backup dump | **PASS** | Phase 13A ~16.1 MB dump of `dairyfarm_dev` |
| Isolated DB restore | **PASS** | Phase 13A `verify-restore.ps1` → `dairyfarm_restore_test` |
| Backend typecheck / tests | **PASS** (local 13A) | Vitest 22 files / 98 tests |
| Android unit tests + assembleDebug | **PASS** / pending log | Phase 13A local run (see 13A report) |
| Signed production APK/AAB | **BLOCKED** | Operator must wire existing `D:\secure\dairyfarm-release.keystore` via `keystore.properties` — **do not replace keys** |
| CI workflow present | **PASS** (definition) | `.github/workflows/ci.yml` |
| Remote GitHub Actions run | **NOT TESTED** | This workspace has **no `.git` remote** — cannot fetch Actions runs from here |
| Emulator E2E | **BLOCKED** | Not executed in 13A |
| Physical device E2E (signed HTTPS) | **BLOCKED** | L-08 |
| Offline stress on device | **NOT TESTED** | L-09 |
| Web / PWA | **FAIL** | Not started (Phase 13B+) |
| Secret scanning (workflow) | **PASS** (definition) | CI job present |
| Attachment privacy | **PASS** | Auth-gated uploads/GETs |

---

## Unrestricted production gate

**Must be PASS before unrestricted approval:**

1. ~~Room encryption~~ → **PASS** (residual device risks accepted with screen lock).  
2. ~~Successful isolated restore~~ → **PASS** (Phase 13A).  
3. Emulator **or** physical device checklist for **signed release + production HTTPS** (**currently BLOCKED** — L-08).  
4. Stable production hosting + TLS (**currently BLOCKED** — not purchased/deployed).  
5. Web/PWA only if full-product scope is required (**currently FAIL** until 13C–13D).

**Conditional Android-only pilot** may proceed after signed HTTPS smoke + hosting, with owner accepting L-03/L-08/L-09 residuals in writing.

---

## Exact steps before first real-farm deployment

1. Provision production Postgres + `UPLOAD_ROOT` + HTTPS proxy (`DEPLOYMENT_GUIDE.md`) — **after purchase approval**.  
2. Set strong secrets; `DEV_EXPOSE_RESET_TOKEN=false`; set `CRON_SECRET`.  
3. Migrate; verify `/ready`.  
4. Re-run `scripts/verify-restore.ps1` against a prod-like dump → **PASS**.  
5. Schedule encrypted backups; alert on failure.  
6. Configure Android `keystore.properties` pointing at **existing** secure keystore; `assembleRelease` with production `apiBaseUrl`.  
7. Install release build; complete `END_TO_E2E` / `END_TO_END_QA.md`.  
8. Obtain **explicit final release approval**.
