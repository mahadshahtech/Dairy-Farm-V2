# DairyFarm V2 — Production Readiness Checklist

**Date:** 2026-11-08 (Phase 13F.2 resume)  
**Overall (unrestricted production):** **NOT APPROVED**  
**Overall (Android demo / conditional pilot):** **CONDITIONAL** — **13F.2 PARTIAL** (Neon Free staging seeded; Render Free blocked on missing Git source); **13E.1 BLOCKED**; B-HOST still **BLOCKED** for production.

Legend: **PASS** | **PARTIAL** | **FAIL** | **NOT TESTED** | **N/A** | **BLOCKED**

---

## Blocker register (Phase 13A)

| ID | Item | Status | Evidence | Remaining work | Owner / dependency | Acceptance criteria |
|----|------|--------|----------|----------------|--------------------|---------------------|
| B-ENC | Room at-rest encryption docs vs code | **PASS** | SQLCipher in `FarmDatabaseManager.kt`; passphrase store; migrator; Phase 7 device; unit header tests; `SECURITY_AUDIT.md` refreshed | Accept residual rooted-device risk; optional crypto review later | Engineering (done for 13A) | Docs no longer claim plaintext; residual risks listed |
| B-RESTORE (L-05) | Isolated Postgres restore | **PASS** | `verify-restore.ps1` 2026-11-07: `dairyfarm_dev` → `dairyfarm_restore_test`; counts matched; source+demo unchanged | Re-run after major schema changes; encrypt backup volume (L-06); upload restore (L-07) | Ops | Script prints `RESTORE VERIFICATION: PASS`; source fingerprint unchanged |
| B-CI-LOCAL | Backend + Android local checks | **PASS** | Backend Vitest 22 files / 98 tests exit 0; Android `assembleDebug` SUCCESS; unit tests 71 failures=0 | Keep green on each phase | Engineering | `npm test -- --run` and `:app:testDebugUnitTest :app:assembleDebug` exit 0 |
| B-CI-REMOTE | GitHub Actions on remote | **NOT TESTED** | `.github/workflows/ci.yml` present; workspace has **no `.git`** → cannot query Actions runs | Initialize/push git remote or run Actions from a clone that has remotes | Operator / git hosting | At least one green workflow run URL recorded |
| B-SIGN (L-08) | Signed release + prod HTTPS E2E | **PARTIAL** | 13E signed APK/AAB verified; 13E.1 prepared isolated staging API + synthetic farm; **device empty on adb**; **Quick Tunnel API timed out** — HTTPS hardware E2E **BLOCKED** | Connect Vivo V2109; restore reachable free HTTPS tunnel or trusted TLS; rebuild release with staging URL; run E2E | Operator + Engineering | Signed APK installs; login+sync on HTTPS; core paths PASS on hardware |
| B-HOST | Stable production hosting / TLS | **BLOCKED** | 13F.2 PARTIAL: Neon `dairyfarm-v2-staging-13f2` Free seeded; Render Free **blocked** (no git repo / GitHub 403 create) | Owner creates private GitHub repo + push (or grant token scopes); resume Render Free deploy | Owner approval | Public HTTPS `/health` 200 on stable hostname |
| B-WEB-API | Browser-ready API (auth/CORS/REST) | **PASS** | Phase 13B: web JWT audience, cookies+CSRF, memberships/switch-farm, REST sync façades, OpenAPI | — | Engineering (13B done) | See `PHASE_13B_WEB_BACKEND_READINESS_REPORT.md` |
| B-WEB | Responsive web app | **PASS** | Phase 13C `web/` React app; E2E + modules | Keep green; expand deep mutation e2e as needed | Engineering (13C done) | See `PHASE_13C_WEB_APPLICATION_REPORT.md` |
| B-PWA | iPhone-capable PWA | **PARTIAL** | Manifest/SW/icons/mobile UX/offline honesty; Chromium e2e PASS; **physical iPhone Safari NOT TESTED** | Operator device checklist in 13D report | Engineering + operator | Safari A2HS + online critical paths on real iPhone |
| B-MAIL (L-03) | Invite/reset email delivery | **FAIL** (ops) | Out-of-band only | Choose provider post-go-live or accept waiver | Owner | Tokens delivered without `DEV_EXPOSE_RESET_TOKEN` |
| B-PRIV | Privacy policy + account/data deletion | **FAIL** | Draft only in `ANDROID_RELEASE.md`; no deletion API/UI | Publish policy; add deletion procedure (ops or API) | Owner + Engineering | Written policy URL + tested deletion runbook |
| B-OFFLINE (L-09) | Offline stress | **NOT TESTED** | 11F.1 partial proof only | Dedicated stress pass | Engineering | Long offline queue + conflict recovery documented PASS |
| B-UPLOAD-DR (L-07) | Upload restore drill | **NOT TESTED** | Script exists | Run with DB restore | Ops | Restored photos/receipts readable |
| B-BACKUP-ENC (L-06) | Encrypted backup volume | **NOT TESTED** | — | BitLocker/KMS | Ops | Dump directory encrypted at rest |
| B-PENTEST (L-02) | External pen-test | **NOT TESTED** | — | Optional before multi-tenant SaaS | Owner | Report filed |

**Explicitly not marked complete in 13A:** signed Android release E2E, stable hosting, web/PWA.

---

## 1. API security, authorization, tenant isolation

| Item | Status | Evidence / action |
|------|--------|-------------------|
| JWT access + refresh rotation | **PASS** | `lib/jwt.ts`, `auth-service.ts`, `auth.test.ts` |
| Password hashing (argon2) | **PASS** | `lib/password.ts` |
| Membership re-check on requests | **PASS** | auth plugin / membership guard |
| `farm_id` query isolation | **PASS** | Services + cross-farm tests |
| RBAC on sync/REST | **PASS** | phase9 + sync guards |
| Public registration gate | **PASS** | `ALLOW_PUBLIC_REGISTRATION` |
| Reset token not exposed in prod | **PASS** | env validation |
| Rate limits | **PASS** | `app.ts` |
| Security headers / HSTS | **PASS** | `security-headers.ts` |
| CORS for browser clients | **PASS** (config) | Explicit `CORS_ORIGINS`; credentials when allow-listed; prod rejects `*` |
| JWT audience for web | **PASS** | `dairyfarm-web` + android compatibility |
| Cookie session + CSRF | **PASS** | `df_access`/`df_refresh`/`df_csrf`; verified in 13B tests |
| External pen-test | **NOT TESTED** | L-02 |
| Email for reset/invite | **PARTIAL** | Abstraction + `none`/`console`; no paid provider (L-03) |

---

## 2. Database migrations & constraints

| Item | Status | Evidence / action |
|------|--------|-------------------|
| Drizzle migrations 0000–0011 | **PASS** | Restored dump included `mig=12` |
| Money / locks / inventory integrity | **PASS** | Prior phase tests + restore FK count 104 |

---

## 3. Android local data protection

| Item | Status | Evidence / action |
|------|--------|-------------------|
| SQLCipher Room | **PASS** | `FarmDatabaseManager.kt` |
| Plaintext→SQLCipher migration | **PASS** | Migrator + Phase 7 device; unit header tests |
| Token store encrypted | **PASS** | `SecureTokenStore.kt` |
| Wipe on logout | **PASS** | AuthRepository / FarmDatabaseManager |
| Docs claim plaintext Room | **PASS** (fixed 13A) | `SECURITY_AUDIT.md` / `RELEASE_READINESS.md` updated |

---

## 4. Secrets & environment

| Item | Status | Evidence / action |
|------|--------|-------------------|
| Zod env + prod guards | **PASS** | `phase12-production-env.test.ts` |
| Secrets not in git | **PASS** | CI secret-scan definition; no `keystore.properties` in tree |
| Demo secrets outside repo | **PASS** | `D:\secure\dairyfarm-demo\` |
| Production keystore | **PASS** (preserved) | `D:\secure\dairyfarm-release.keystore` untouched (2026-10-29) |
| Workspace `keystore.properties` | **FAIL** (expected until release) | Operator configures without replacing keystore |

---

## 5. HTTPS, cookies/tokens, rate limiting

| Item | Status | Evidence / action |
|------|--------|-------------------|
| TLS design | **PARTIAL** | Proxy docs; prod host not deployed |
| Demo Quick Tunnel | **PARTIAL** | URL on file; **process was already down** at 13A start — not rotated by 13A |
| Stable hostname | **FAIL** | Not purchased |
| Browser cookie session | **N/A** → 13B | — |
| Rate limiting | **PASS** | — |

---

## 6. Backup, restore, disaster recovery

| Item | Status | Evidence / action |
|------|--------|-------------------|
| `pg_dump` scripts | **PASS** | — |
| Isolated restore drill | **PASS** | Phase 13A — see `BACKUP_RECOVERY.md` |
| Upload restore | **NOT TESTED** | L-07 |
| Encrypted backup volume | **NOT TESTED** | L-06 |
| RPO/RTO signed off | **PARTIAL** | Targets documented; owner sign-off pending |

---

## 7. Logging, monitoring, error reporting

| Item | Status | Evidence / action |
|------|--------|-------------------|
| Pino + health probes | **PASS** | — |
| Central error tracking | **FAIL** | Optional |
| Uptime monitoring | **FAIL** | After host |

---

## 8. CI/CD & automated testing

| Item | Status | Evidence / action |
|------|--------|-------------------|
| Workflow file | **PASS** | `.github/workflows/ci.yml` |
| Remote Actions green | **NOT TESTED** | No `.git` in this workspace |
| Backend Vitest (local) | **PASS** | 98 tests, 2026-11-07 |
| Android unit + debug APK (local) | **PASS** | BUILD SUCCESSFUL; 71 unit tests 0 failures |
| Instrumentation | **FAIL** | No `androidTest` |
| Web CI | **PARTIAL** | Local Vitest + Playwright green; not wired into remote Actions |
| Web unit + e2e (local) | **PASS** | Phase 13D: Vitest 13; Playwright 3 |
| Backend Vitest (local, 13D recheck) | **PASS** | 108 tests, 2026-11-08 |

---

## 9–13. Signing, Play, privacy, hosting, web

Signed E2E, Play, privacy publication, and hosting purchase remain **not complete**. Web MVP **PASS** (13C). PWA implementation **PARTIAL** pending real iPhone Safari (13D).

---

## 14. Go-live decision matrix

| Mode | Allowed now? | Conditions |
|------|--------------|------------|
| Owner Android **demo** (isolated DB + tunnel) | **Ops dependent** | Restore demo stack only with explicit approval; 12B controls |
| Real-farm **production** Android-only | **No** | Need B-SIGN + B-HOST |
| Full product (Android + web + PWA) | **No** | Need B-PWA hardware close-out + B-SIGN + B-HOST |
| Play Store public | **No** | Extra compliance |

---

## 15. Phase exit notes

### 13A
- [x] Encryption documentation matches implementation  
- [x] Isolated PostgreSQL restore demonstrated  
- [x] Backend + Android local checks PASS  
- [x] CI status reported accurately (local PASS; remote NOT TESTED)  
- [x] Demo DB unchanged; keystore untouched; tunnel not rotated by this phase  

### 13D
- [x] Manifest, icons, SW app-shell, mobile UX, offline honesty  
- [x] Automated web + backend regressions  
- [ ] Physical iPhone Safari install + critical paths (operator)

### 13E
- [x] Release config audit (HTTPS-only release NSC, R8, SQLCipher, no keystore rotation)  
- [x] Signed APK + AAB; signing identity verified  
- [x] Android unit tests 73; backend Vitest 108; instrumentation smoke **compiled**  
- [ ] Production-like HTTPS E2E on hardware (operator + staging host)  
- [ ] Play listing / privacy / deletion (still open)

### 13E.1
- [x] Signed APK re-verified; staging API + synthetic data isolated from demo/dev  
- [x] Registration gated + reset tokens hidden on staging profile  
- [ ] `adb` shows Vivo V2109  
- [ ] Reachable free HTTPS (Quick Tunnel API currently times out here)  
- [ ] Signed release install + full E2E + instrumentation on device  

### 13F.0
- [x] Hosting assessment + cost ranges + staging HTTPS plan (`PHASE_13F_0_HOSTING_ASSESSMENT.md`)  
- [x] Non-executable deploy templates under `deploy/`  
- [ ] Owner purchase / deploy approval  
- [ ] Actual provision + TLS + backups (Phase 13F execution)

### 13F.1
- [x] free-for-dev research + official-doc verification (`PHASE_13F_1_FREE_FOR_DEV_ASSESSMENT.md`) — **PARTIAL**  
- [x] Recommended $0 staging: Render Free web + Neon Free Postgres (no card, `*.onrender.com` HTTPS)  
- [x] Confirmed $0 long-term **not** safe for live farm production  

### 13F.2
- [x] Neon + Render Cursor integrations authenticated (`plan: free` on Neon org)  
- [x] Same-origin static UI + `Dockerfile` / `render.yaml`  
- [x] Neon project `dairyfarm-v2-staging-13f2` created; migrations + synthetic seed **PASS**  
- [x] Report updated — **PARTIAL** (`PHASE_13F_2_FREE_STAGING_DEPLOYMENT_REPORT.md`)  
- [ ] Private GitHub repo for this tree (agent create_repository → 403)  
- [ ] Render Free web service + HTTPS verify  
- [ ] Browser E2E against staging  
- [ ] Signed staging APK (after URL) — preserve prior release copies  
- [ ] Hardware E2E if ADB device present (else 13E.1 stays BLOCKED)

**Next:** Owner creates a private GitHub repo, pushes this project (keep `.local-staging-13f2/` gitignored), connects it to Render, then authorize resume of Render Free deploy. Do not paste secrets in chat.
