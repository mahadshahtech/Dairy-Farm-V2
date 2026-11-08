# Known Limitations — DairyFarm V2 (after Phase 13A)

Honest residual risks and out-of-scope items. Severity: **Critical / High / Medium / Low**.

---

## Security & data

| ID | Severity | Limitation | Mitigation |
|----|----------|------------|------------|
| L-01 | **Low** (cleared Phase 7; docs reconciled Phase 13A) | ~~Room SQLite not encrypted~~ → SQLCipher + Keystore passphrase; plaintext→encrypted in-place migration verified on device; see `SECURITY_AUDIT.md` residual risks | Keep screen lock; wipe-on-logout still clears DB + passphrase |
| L-02 | Medium | No external penetration test | Schedule before multi-farm SaaS; farm-local deploy with trusted network reduces exposure |
| L-03 | Medium | Invite / password-reset tokens not emailed | Share out-of-band; `DEV_EXPOSE_RESET_TOKEN` forbidden in production |
| L-04 | Low | Release APK unsigned without operator `keystore.properties` in workspace | Follow `ANDROID_RELEASE.md`; existing keystore under `D:\secure\` — do not replace |

## Backup & DR

| ID | Severity | Limitation | Mitigation |
|----|----------|------------|------------|
| L-05 | **Low** (cleared Phase 13A) | ~~Isolated restore not completed~~ → **PASS** on 2026-11-07: dump `dairyfarm_dev` → wipe+restore `dairyfarm_restore_test`; counts matched; source + `dairyfarm_demo` unchanged | Keep pre-created `dairyfarm_restore_test`; re-run `verify-restore.ps1` after major schema changes; app role still has no `CREATEDB` (preferred) |
| L-06 | Medium | Encrypted backup storage not verified in CI | BitLocker/KMS on backup volume |
| L-07 | Medium | Upload (photo/receipt) restore drill not run | Pair with DB restore |

## Client / QA

| ID | Severity | Limitation | Mitigation |
|----|----------|------------|------------|
| L-08 | Medium | Full production HTTPS release sideload E2E not run (Phase 6 debug device PASS; Phase 7 release APK unsigned) | Sign release keystore; install release build against HTTPS API; walk `END_TO_END_QA.md` |
| L-09 | Medium | Offline stress (long offline, large outbox, failed uploads) not device-proven | Stress plan in END_TO_END_QA |
| L-10 | Low | Debug APK uses cleartext to emulator hosts | Release uses HTTPS-only base config |

## Product (intentional exclusions)

| ID | Note |
|----|------|
| L-11 | No Super Admin, provider licensing, subscriptions |
| L-12 | No historical Excel import (see `FUTURE_IMPORT_SCHEMA.md`) |
| L-13 | No in-process auto-close scheduler — external cron + `CRON_SECRET` |

## Accounting

Approved definitions from Phases 3–10 are unchanged. Cost/L uses **litres sold** denominator. Production ≠ sales.
