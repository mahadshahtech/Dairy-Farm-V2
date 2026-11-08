# RC1 Android Acceptance Checklist

**App:** `com.dairyfarm.app.debug`  
**API:** LAN debug URL (see `LOCAL_ANDROID_TESTING.md`)  
**Rule:** Check a box only after observing the result on a real emulator or physical device.  
**Do not mark PASS from API unit tests alone.**

| Field | Value |
|-------|--------|
| Tester | |
| Device / emulator | |
| Android version | |
| API base URL used | |
| Date | |
| Overall execution | **BLOCKED** (RC1 session: `adb devices` empty — no emulator/physical device) |

---

## Scenarios

| # | Scenario | Steps | Expected | Result | Evidence (screenshot / notes) |
|---|----------|-------|----------|--------|-------------------------------|
| 1 | Farm registration + Owner login | Register new farm; log out; log in | Session opens; farm name visible | ☐ | |
| 2 | Customers | Create customer | Appears in list offline/online | ☐ | |
| 3 | Credit milk sale | Record credit sale for customer | Sale saved; amount = litres × rate | ☐ | |
| 4 | Partial payment | Pay less than outstanding | Balance reduces; not over-allocated | ☐ | |
| 5 | Expenses | Add expense with category | Total updates; receipt optional | ☐ | |
| 6 | Cattle | Register animal with tag | Appears in herd | ☐ | |
| 7 | Production ×3 | Morning, afternoon, evening same day | Three sessions; duplicate session blocked | ☐ | |
| 8 | Feed | Record feed consumption | Saved; not an expense | ☐ | |
| 9 | Health | Add veterinary / health event | Visible on animal timeline | ☐ | |
| 10 | Breeding + alerts | Add breeding; open alerts | Expected dates / alerts show | ☐ | |
| 11 | Reports / invoice | Statement + invoice; export PDF/XLSX | Files shareable; numbers match | ☐ | |
| 12 | Team permissions | Invite employee; deny finance | Employee cannot open finance | ☐ | |
| 13 | Offline + restart | Airplane mode; enter sale; force-stop; reopen | Pending outbox retained | ☐ | |
| 14 | Sync + conflict | Go online; sync; optional second-device conflict | No silent dupes; conflict surfaced | ☐ | |
| 15 | Month close / reopen | Close prior month; write rejected; reopen; re-close | `period_closed` then snapshots v2 | ☐ | |
| 16 | Logout pending | Logout with unsynced ops | Warning; sync or discard required | ☐ | |

---

## RC1 session status

**Device testing: BLOCKED** — `adb devices` showed no authorized device/emulator in the RC1 verification environment (or adb was only reachable via SDK path with empty device list — record actual `adb devices` output when re-running).

API-side coverage for many of these flows already exists in backend tests; that is **not** a substitute for this checklist.
