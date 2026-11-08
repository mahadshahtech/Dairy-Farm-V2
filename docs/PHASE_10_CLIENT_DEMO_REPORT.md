# Phase 10 — Client Demo & Acceptance Preparation

**Status:** Complete — **stop here**. Wait for client review / your approval before hosting purchase, domain, production deploy, or Play Store work.  
**Date:** 2026-10-29 (device verification into 2026-10-30 local)  
**Follow-up polish (approved):** Number display (`Rs.`, trimmed decimals) — see `docs/NUMBER_FORMAT_POLISH_REPORT.md`. Demo APK rebuilt after polish.  
**Product context:** One client initially; multi-farm architecture preserved; **no** Google Play publication planned; future hosting target **$5–7/month** after approval.

---

## Verdict

| Area | Result |
|------|--------|
| Isolated DEMO farm + labeled sample data | **PASS** |
| Debug APK build (not production keystore) | **PASS** |
| Install on physical Android device | **PASS** |
| Login to DEMO farm over LAN HTTP (debug only) | **PASS** |
| Sync pull of cattle / customers / balances | **PASS** |
| Major navigation hubs reachable | **PASS** (device UI) |
| Outside local network / public internet | **Not tested — do not claim** |
| Production hosting / domain | **Not purchased** |
| Production signing keystore | **Not used / not modified** |

---

## 1. Feature audit (what the demo can show)

Implemented product surfaces (Android debug + Fastify API v0.13.0 / phase 12):

| Area | Demo coverage |
|------|----------------|
| Dashboard / Home | KPIs, outstanding balances, alerts teaser, quick actions |
| Cattle | Directory, production, analytics, milk vs sales |
| Milk sales & customers | Customers, sales, monthly overview, outstanding |
| Payments | Customer payments (via milk/customer flows + API) |
| Expenses | List/form/categories/monthly |
| Finance | Revenue, P&L, cost per litre, trends |
| Care | Feed, health/vet, breeding |
| Smart alerts | Care/vaccination/calving-style reminders |
| Reports | Statements, invoices, Excel & PDF export types |
| Team & permissions | Members, invites, roles, audit |
| Month closing | Close / snapshots / reopen |
| Offline & sync | Encrypted local DB, outbox, Sync now / probe |
| Multi-farm | Separate farm rows + JWT `farmId` scoping (DEMO farm isolated) |

No speculative new features were added in this phase.

---

## 2. Isolated demo farm

| Field | Value |
|-------|--------|
| Farm name | **DEMO — Akora Sample Dairy** |
| Farm ID | `4fb87c1f-d4fa-4ee1-bd34-c66c503fcc52` |
| Owner email | `demo.owner.1793300153732@dairyfarm.demo` |
| Password | `DemoFarm2026!` |
| Seed script | `backend/scripts/seed-client-demo-farm.mjs` |
| Login card | `docs/demo/DEMO_LOGIN.md` |

**Sample data (all DEMO-labeled):** 3 animals (`DEMO-C01`, `DEMO-C02`, `DEMO-B01`), milk production rows, 2 customers, credit + cash sales, partial payment, feed + vet expenses, vaccination (overdue next-due for alerts), breeding (AI/insemination).

**Isolation:** Created via `POST /v1/auth/register-farm` (new farm). Existing pilot data (e.g. Mahad / prior Phase 6 farm) was left in place; device was logged out of that session and into the DEMO farm for verification.

Re-seed (creates another new farm — do not spam):

```text
node backend/scripts/seed-client-demo-farm.mjs
```

Requires API up on `http://127.0.0.1:3010`.

---

## 3. Android demo APK

| Item | Detail |
|------|--------|
| **Primary APK** | `android/app/build/outputs/apk/debug/app-debug.apk` |
| **Copy for handoff** | `docs/demo/DairyFarm-V2-client-demo-debug.apk` |
| Package | `com.dairyfarm.app.debug` |
| Version | `0.13.0-debug` (versionCode 13) |
| Signing | **Debug / demo signing only** — permanent production keystore at `D:\secure\` **not** used |
| SHA-256 (handoff copy) | `F86FFCD48A3E77FCF0B64EEB06BDEB98820A5F97C7E6060E3E4967B4FF00CB36` |
| Size | ~44.9 MB (47,073,376 bytes) |
| API base baked in | `http://192.168.100.108:3010/` (from `android/local.properties`) |
| Cleartext HTTP | Allowed in **debug** `network_security_config` only; release still HTTPS-only |

Rebuild:

```text
cd android
.\gradlew.bat :app:assembleDebug
```

Install:

```text
adb install -r android\app\build\outputs\apk\debug\app-debug.apk
```

---

## 4. Demo backend requirements

| Requirement | Notes |
|-------------|--------|
| Dev API running | `dairyfarm-api` v0.13.0, `HOST=0.0.0.0`, `PORT=3010` |
| Postgres | Local/dev database with existing schema; DEMO farm is one tenant row |
| LAN reachability | Phone and PC on same Wi‑Fi; API reachable at PC LAN IP (verified `192.168.100.108`) |
| Optional USB fallback | `adb reverse tcp:3010 tcp:3010` — only if you rebuild debug APK to `http://127.0.0.1:3010/` |
| Firewall | Allow inbound TCP 3010 on the demo PC for LAN demos |
| TLS / public URL | **Not required for this demo**; **not** provisioned |

**Do not** point this debug APK at a production host. **Do not** weaken release HTTPS rules for LAN demos.

---

## 5. Device test results (Vivo V2109 `15570475860001C`)

| Step | Result |
|------|--------|
| `assembleDebug` | BUILD SUCCESSFUL |
| `adb install -r` | Success |
| App launch | Success |
| Logout from prior farm session | Success |
| Login with DEMO credentials over LAN | Success — Home shows **DEMO — AKORA SAMPLE DAIRY** |
| Sync now | Success — last sync timestamp set |
| Cattle directory | **3** DEMO animals listed |
| Milk → Customers | **2** DEMO buyers; outstanding **PKR 3050.00** |
| More hub | Finance, Reports, Care, Alerts, Team, Sync, Settings visible |
| Backend route smoke (LAN, authenticated as DEMO owner) | `/v1/cattle`, customers, milk-sales, payments, expenses, health-events, breeding-events, feed-types, alerts, finance/pnl, reports/types, team/members, me → **200** |
| Outside LAN / cellular / public internet | **Not tested** |

Evidence screenshots (optional): `docs/demo/after-login.png`, `docs/demo/cattle-after-sync.png`.

---

## 6. Limitations the client should know

1. **LAN demo only** — works while the development PC runs the API on the same Wi‑Fi. Not a cloud product yet.
2. **Debug APK** — separate package id from future release; debug signing, not the permanent production keystore.
3. **Sample data** — clearly labeled DEMO; not the client’s real herd/books.
4. **Hosting not purchased** — no custom domain, no production TLS endpoint, no paid VPS yet.
5. **No Play Store** — sideload/install APK for review only.
6. **Welcome screen “I already have an account”** can sit near the bottom edge on tall cutouts; scroll or tap the lower CTA if needed.
7. After first login on a blank device DB, use **More → Data & Sync → Sync now** once so cattle/customers appear.

---

## 7. Deployment planning (unchanged hold)

| Action | Status |
|--------|--------|
| Buy hosting ($5–7/mo target later) | **Do not buy yet** |
| Buy domain | **Do not buy yet** |
| Deploy production backend | **Do not deploy yet** |
| Touch production keystore / USB backup | **Do not** |
| Preserve multi-farm code | **Yes** |

Phase 9 plan remains the post-approval hosting reference: `docs/PHASE_9_SINGLE_CLIENT_DEPLOYMENT_PLAN.md`.

---

## 8. Deliverables checklist

| Deliverable | Path |
|-------------|------|
| This report | `docs/PHASE_10_CLIENT_DEMO_REPORT.md` |
| Demo script | `docs/CLIENT_DEMO_SCRIPT.md` |
| Feedback checklist | `docs/CLIENT_FEEDBACK_CHECKLIST.md` |
| Feature acceptance | `docs/CLIENT_FEATURE_ACCEPTANCE.md` |
| Demo login | `docs/demo/DEMO_LOGIN.md` |
| Demo APK copy | `docs/demo/DairyFarm-V2-client-demo-debug.apk` |

**Stop.** Proceed only after client feedback / your explicit approval of next steps.
