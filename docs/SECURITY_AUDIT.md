# Security Audit — DairyFarm V2 (Phase 13A refresh)

**Date:** 2026-11-07 (refreshed from Phase 12 audit dated 2026-10-23)  
**Scope:** Android client + Fastify/Postgres API (Phases 0–12 + 13A verification)  
**Method:** Code review, production env guards, automated regression tests, SQLCipher implementation inspection. No third-party penetration test.

---

## Verdict

**Conditional.** Core farm isolation, live membership checks, RBAC, opaque refresh tokens, production env guards, and **SQLCipher at-rest encryption for farm Room databases** are in place. Unrestricted production approval remains **blocked** by incomplete signed-release HTTPS device evidence, stable hosting cutover, and (until Phase 13A) was also blocked by isolated restore — **isolated restore is now PASS** (see `BACKUP_RECOVERY.md` / `PHASE_13A_READINESS_BASELINE_REPORT.md`).

---

## Architecture findings

| Area | Status | Notes |
|------|--------|-------|
| Farm isolation | PASS | Sync pull/push and domain queries filter by `farmId`; cross-farm tests in phases 2–12 |
| Live membership | PASS | Auth plugin reloads membership; revoked/suspended rejected (sync + auth tests) |
| Role / permissions | PASS | Owner/Manager/Employee + fine-grained flags; finance/team/reports denied without flags |
| JWT access tokens | PASS | Short TTL (default 900s), signed with `JWT_ACCESS_SECRET`; audience currently `dairyfarm-android` |
| Refresh tokens | PASS | Opaque DB-backed, rotation + reuse detection |
| Credential storage (Android) | PASS | `EncryptedSharedPreferences` (Keystore-backed) via `SecureTokenStore` |
| Room DB encryption | **PASS** (with residual risks below) | SQLCipher via Zetetic `SupportOpenHelperFactory`; per-farm passphrase in Keystore-backed prefs; plaintext→encrypted migrator |
| Android backup | PASS | `android:allowBackup="false"` |
| Logout / account switch | PASS | Farm-scoped DB wipe on logout/switch; pending-outbox discard confirmation |
| Attachment privacy | PASS | Uploads under `UPLOAD_ROOT`; photo GET authenticated + farm-scoped |
| Audit integrity | PASS | Team/month-closing events persisted; voids soft-delete |
| Month closing | PASS | Closed-period writes rejected `period_closed`; immutable snapshot versions |
| Optimistic concurrency | PASS | `expectedVersion` conflicts without overwrite |
| Idempotent mutations | PASS | Duplicate `operationId` → `duplicate` |
| Decimal money | PASS | `decimal.js` / money helpers; financial integrity fixtures |
| Production secrets | PASS | Weak/placeholder JWT, localhost DB, `DEV_EXPOSE_RESET_TOKEN` refused in production |
| CORS | PASS (mobile) / PARTIAL (web) | Production uses explicit `CORS_ORIGINS` (empty = disabled; mobile-first). Web origins needed in Phase 13B |
| Rate limiting | PASS | Global + auth-sensitive routes |
| Secure headers | PASS | nosniff, DENY frame, referrer, Permissions-Policy, HSTS in production |
| Error redaction | PASS | Password/token paths redacted in Pino |
| Health / readiness | PASS | `/live`, `/ready`, `/health` |
| Cron endpoint | PASS | `process-auto-close` requires Owner JWT; production also requires `CRON_SECRET` header |
| Secrets in Git | PASS | `.env`, keystores, uploads, backups gitignored; CI secret-scan heuristics |
| Isolated Postgres restore | **PASS** (Phase 13A) | `scripts/verify-restore.ps1` into `dairyfarm_restore_test`; source + demo unchanged |

---

## Android data security (detail)

### Verified implementation (Phase 13A)

| Component | Path | Behavior |
|-----------|------|----------|
| Encrypted open helper | `FarmDatabaseManager.kt` | Loads SQLCipher native lib; opens Room with `SupportOpenHelperFactory(passphrase)` |
| Passphrase storage | `FarmDbPassphraseStore.kt` | 32-byte SecureRandom → URL-safe Base64; stored in `EncryptedSharedPreferences` + `MasterKey` AES256_GCM |
| Plaintext migration | `PlaintextToSqlCipherMigrator.kt` | Non-destructive `sqlcipher_export`; failure restores plaintext; does not delete source until smoke check |
| Unit tests | `PlaintextToSqlCipherMigratorTest.kt` | Header inspect (MISSING / PLAINTEXT / ENCRYPTED heuristics) — **not** a full native export test |
| Dependency | `android/app/build.gradle.kts` | `net.zetetic:sqlcipher-android` |
| On-device history | Phase 7 / `KNOWN_LIMITATIONS` L-01 | In-place migration verified on device in Phase 7 |

Debug and release both use the same `FarmDatabaseManager` path; there is **no** debug plaintext Room bypass in current code.

### Residual risks (honest — do not claim “complete encryption security”)

1. **Unlocked / rooted device:** An attacker who can extract the Keystore-backed prefs **and** the encrypted DB file for that user profile may still decrypt farm data. Screen lock + device integrity remain required.
2. **Pre-migration window:** Devices that have never opened a legacy plaintext farm DB still migrate on first open; a crash mid-migration is designed to leave plaintext intact (failure-safe), which means plaintext can briefly exist as `.pre_sqlcipher` backup until deleted after success.
3. **Non-DB prefs:** `AlertNotifier` uses ordinary `SharedPreferences` for alert dedupe keys only (non-sensitive).
4. **No external crypto audit** of SQLCipher integration or key lifecycle.
5. **JVM unit tests do not exercise native `sqlcipher_export`** — rely on Phase 7 device evidence + header unit tests.

**Lost/stolen device (updated)**

- Tokens: Keystore-encrypted prefs; refresh revocation on logout; access TTL limits window.
- Local DB: ciphertext at rest under SQLCipher; still require screen lock; wipe on logout clears DB + passphrase.

---

## Backend production checklist

- [x] `NODE_ENV=production` validation
- [x] No `DEV_EXPOSE_RESET_TOKEN` in production
- [x] Distinct strong JWT secrets
- [x] Non-localhost `DATABASE_URL`
- [x] HTTPS terminated at reverse proxy + `TRUST_PROXY` when appropriate
- [x] HSTS when production
- [x] Rate limits
- [x] Connection pool (`DB_POOL_MAX`)
- [x] Graceful SIGINT/SIGTERM shutdown
- [x] Structured request IDs
- [x] `CRON_SECRET` required for auto-close in production

---

## Defects fixed in Phase 12 (unchanged)

1. Production env refuse weak secrets / reset-token exposure / localhost DB.
2. Global rate limit + security headers + CORS production mode.
3. Health `/live` + `/ready`; version/phase metadata → 0.13.0 / phase 12.
4. Upload paths honor `UPLOAD_ROOT`.
5. Weak-secret marker false positive on `dairyfarm_phase12` fixed (`dairyfarm_phase1_`).
6. Cron auto-close gated by `CRON_SECRET` in production.

## Phase 13A documentation corrections

1. Removed stale claim that Room is plaintext / SQLCipher deferred.
2. Recorded isolated restore **PASS**.
3. Clarified residual encryption risks (above).

---

## Unresolved (see KNOWN_LIMITATIONS)

| ID | Severity | Item |
|----|----------|------|
| ~~SEC-01~~ | ~~High~~ | ~~Room not encrypted at rest~~ → **cleared** (SQLCipher shipped; residual risks remain Medium/Low) |
| SEC-02 | Medium | No external pen-test / bug bounty |
| SEC-03 | Medium | Invitation/reset delivery is out-of-band (no email provider) |
| SEC-04 | Low | Release APK unsigned until operator configures `keystore.properties` (existing keystore at `D:\secure\` — do not replace) |
| SEC-05 | Medium | Signed release + production HTTPS device E2E not completed (L-08) |
| SEC-06 | Low (planning) | Web JWT audience / cookie session not implemented (Phase 13B) |
