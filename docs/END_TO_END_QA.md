# End-to-End QA — DairyFarm V2 (Phase 12)

**Date:** 2026-10-23  
**Rule:** Real API + Postgres only. No mock substitution for E2E verification.  
**Device runs:** mark **BLOCKED** unless executed.

---

## Automated (API / Postgres) — executable

| # | Scenario | Automation | Result |
|---|----------|------------|--------|
| 1 | Register farm | `phase12-e2e-lifecycle` + auth tests | **PASS** |
| 2 | Sign in as Owner | auth + e2e | **PASS** |
| 3 | Create customer | e2e sync push | **PASS** |
| 4 | Credit milk sale | e2e | **PASS** |
| 5 | Partial payment | e2e | **PASS** |
| 6 | Outstanding balance | e2e P&L receivables | **PASS** |
| 7 | Add expense | e2e | **PASS** |
| 8 | Register cattle | e2e | **PASS** |
| 9 | Morning/afternoon/evening production | e2e | **PASS** |
| 10 | Feed consumption | `phase7-care` | **PASS** |
| 11 | Veterinary care | `phase7-care` | **PASS** |
| 12 | Breeding | `phase7-care` | **PASS** |
| 13 | Alerts | `phase7-care` + Android unit AlertCalculator | **PASS** (API/unit); UI device **BLOCKED** |
| 14 | Statement | `phase8-reports` | **PASS** |
| 15 | Invoice | `phase8-reports` | **PASS** |
| 16 | PDF/XLSX export | `phase8-reports` | **PASS** |
| 17 | Invite employee | e2e + phase9 | **PASS** |
| 18 | Restrict employee permissions | phase9 + e2e finance 403 | **PASS** |
| 19 | Unauthorized rejected | phases 3–11 | **PASS** |
| 20 | Offline enter records | Android outbox unit tests | **PASS** (unit); device **BLOCKED** |
| 21 | Restart app | — | **BLOCKED** (device) |
| 22 | Reconnect sync | sync regression tests | **PASS** (API); device **BLOCKED** |
| 23 | No duplicate records | idempotent `operationId` | **PASS** |
| 24 | Sync conflict | sync + cattle duplicate session | **PASS** |
| 25 | Close financial month | e2e + phase10 | **PASS** |
| 26 | Closed-period write | e2e `period_closed` | **PASS** |
| 27 | Reopen and correct | e2e + phase10 | **PASS** |
| 28 | Re-close immutable snapshots | e2e snapshot v2 | **PASS** |
| 29 | Logout with pending ops | Android AuthRepository / UI confirm | **NOT TESTED** on device; code path present |
| 30 | Recovery after interruption | sync retries (code); stress **NOT TESTED** on device | **BLOCKED** / partial |

**Command:**

```powershell
cd backend
npm test -- --run
```

Includes `tests/phase12-e2e-lifecycle.test.ts` and `tests/phase12-financial-integrity.test.ts`.

---

## Manual Android acceptance checklist

Use debug APK + running API. Check each box only after observing on emulator or device.

### Setup

1. [ ] Backend migrated and listening on LAN/emulator host.
2. [ ] Install `app-debug.apk` (`com.dairyfarm.app.debug`).
3. [ ] Confirm API connectivity (login).

### Lifecycle (mirror rows 1–30)

4. [ ] Register / login Owner.
5. [ ] Customer → credit sale → partial payment → balance.
6. [ ] Expense; cattle; 3 production sessions; feed; health; breeding; alerts.
7. [ ] Statement + invoice + share PDF/XLSX.
8. [ ] Invite employee; restrict finance; confirm denied screens/API.
9. [ ] Airplane mode: create sale; kill app; reopen; pending outbox visible.
10. [ ] Online: sync; no duplicates.
11. [ ] Two-device conflict (optional): stale version → conflict UI.
12. [ ] Close month; blocked write; reopen; re-close; snapshots.
13. [ ] Logout with pending → warning; discard or sync.
14. [ ] Toggle network mid-sync; no silent financial loss.

**Session status:** all device rows above **BLOCKED** (not executed here).

---

## Offline sync stress (API-backed where possible)

| Stress | Result |
|--------|--------|
| Duplicate submissions | **PASS** (duplicate operationId) |
| Concurrent version conflict | **PASS** |
| Revoked membership | **PASS** |
| Closed-period ops | **PASS** |
| Expired tokens | **PASS** (auth TTL / refresh tests) |
| Long offline / process kill / large outbox / photo upload fail | **NOT TESTED** on device → **BLOCKED** |
| Silent financial loss | No evidence in API suite; device stress still required |

---

## Financial integrity fixtures

`tests/phase12-financial-integrity.test.ts` — **PASS**:

- Voided sales excluded from revenue/litres.
- Partial payment → outstanding.
- Cost per litre = expenses / litresSold.
- Idempotent push preserves original customer name.
