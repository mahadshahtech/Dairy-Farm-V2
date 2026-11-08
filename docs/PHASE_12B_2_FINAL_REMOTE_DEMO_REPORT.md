# Phase 12B.2 — Final Remote Demo Validation

**Verdict: PASS**  
**Date:** 2026-11-01  
**Budget:** $0  
**Owner handoff:** **Not sent** — package ready under `D:\secure\dairyfarm-demo\handoff\`; wait for explicit approval before distributing APK or credentials.

Prior blocker (missing USB ADB) cleared on retest. Reads: [`PHASE_12B_SECURE_REMOTE_DEMO_REPORT.md`](PHASE_12B_SECURE_REMOTE_DEMO_REPORT.md), [`PHASE_12B_1_TUNNEL_RECOVERY_REPORT.md`](PHASE_12B_1_TUNNEL_RECOVERY_REPORT.md).

---

## Executive summary

USB ADB to Vivo V2109 worked. The debug APK was rebuilt once because the installed build still pointed at a retired Quick Tunnel hostname; after reinstall it matched the active URL. Owner login, dashboard, inventory, cattle, care, farm activity, finance/expenses all opened over **cellular LTE** with Wi‑Fi off and USB retained. One online cattle create and one offline cattle create synced through the public HTTPS tunnel into **`dairyfarm_demo` only**, with **exactly one** sync receipt for the offline entity.

| Gate | Result |
|------|--------|
| USB ADB (`adb devices -l`, serial not TCP) | **PASS** |
| Current tunnel URL from `CURRENT_TUNNEL_URL.txt` | **PASS** |
| Tunnel → `127.0.0.1:3010` with `--edge-ip-version 4 --protocol http2` | **PASS** |
| External HTTPS `/health` → 200 | **PASS** |
| Installed APK hostname = active tunnel | **PASS** (after rebuild/`adb install -r`) |
| Wi‑Fi off + LTE + USB ADB retained | **PASS** |
| Demo owner login over cellular | **PASS** |
| Dashboard / inventory / cattle / care / activity / finance | **PASS** |
| Online mutation → server | **PASS** (`12B2ON1`) |
| Offline mutation → reconnect → exactly-once apply | **PASS** (`12B2OFF1`, 1 receipt, 1 row) |
| Only `dairyfarm_demo` affected | **PASS** (`dairyfarm_dev` farms 1804 unchanged; 0 leak tags) |
| Ready to send to owner | **Pending approval** (not sent) |

---

## 1. Tunnel status

| Item | Value |
|------|--------|
| Source | `D:\secure\dairyfarm-demo\CURRENT_TUNNEL_URL.txt` |
| Active HTTPS | `https://exactly-load-retreat-homeland.trycloudflare.com` |
| `cloudflared` | `--url http://127.0.0.1:3010 --protocol http2 --edge-ip-version 4` |
| Local API | `/health` 200; env DB `dairyfarm_demo`; registration gated; reset tokens hidden |
| Public `/health` | **200** (DNS retries / `curl --resolve` to `104.16.231.132` when local NXDOMAIN) |
| Stability during session | Remained up through login, smoke, online/offline sync (`/health` 200 at end) |

Quick Tunnel hostnames remain **ephemeral**. Laptop must stay powered on and online for owner testing. Restart: stop tunnel → start with same flags → update `CURRENT_TUNNEL_URL.txt` → rebuild APK with `DAIRYFARM_API_BASE_URL=<url>/` → `adb install -r`.

---

## 2. APK vs hostname

| Check | Result |
|-------|--------|
| Initially installed APK | Contained retired host `assist-angel-attitudes-leasing…` |
| Action | `assembleDebug` with current `DAIRYFARM_API_BASE_URL` + `adb install -r` (data preserved) |
| Post-install pull/verify | **Matches** `exactly-load-retreat-homeland.trycloudflare.com` |
| Artifacts | `D:\secure\dairyfarm-demo\dairyfarm-debug-tunnel.apk`, handoff `DairyFarm-Demo-debug.apk` |
| Production signing | Not used / not modified |

---

## 3. USB ADB + cellular verification

| Step | Evidence |
|------|----------|
| Device | `15570475860001C` · `model:V2109` · serial transport (not `IP:port`) |
| Wi‑Fi | `svc wifi disable`; USB ADB remained connected |
| Cellular | `MOBILE[LTE] CONNECTED` (Jazz) with `INTERNET` |
| Login | Welcome → Login → demo owner → Home dashboard (`DEMO — Akora Sample Dairy`, milk/sales/expenses widgets) |
| Cattle | Hub: 3→5 active; Directory shows `DEMO-C01/C02/B01` plus test tags |
| Inventory | More → Inventory hub (SKUs / shortcuts) |
| Care | More → Cattle care hub |
| Farm activity | More → Farm activity list/summary |
| Finance | More → Finance hub; Expenses tab with DEMO expense history |
| Online mutation | Created cattle **`12B2ON1` / `12B2Online`** while on LTE; row present in `dairyfarm_demo.cattle` |
| Offline mutation | `svc data disable` → created **`12B2OFF1` / `12B2Offline`** on device; **0** server rows before reconnect |
| Reconnect + sync | `svc data enable` → auto sync / Sync now; server row present; sync UI Pending **0**, Attention **0** |
| Exactly-once | `sync_operation_receipts` matching `12B2OFF1`: **count = 1**; cattle rows with that tag: **1** |

UI dumps / screenshots retained under `D:\secure\dairyfarm-demo\` (`uidump-*.xml`, `screen-*.png`) — no passwords.

---

## 4. Database isolation

| Check | Result |
|-------|--------|
| Baseline `dairyfarm_demo` | 1 farm, 3 cattle, … |
| After tests | 1 farm, **5** cattle (includes `12B2ON1`, `12B2OFF1`) |
| `dairyfarm_dev` farm count | **1804 → 1804** |
| Tags `12B2ON1`/`12B2OFF1` in `dairyfarm_dev` | **0** |

---

## 5. Owner handoff (prepared, not sent)

`D:\secure\dairyfarm-demo\handoff\`:

- `DairyFarm-Demo-debug.apk`
- `INSTALL_GUIDE.md`
- `CREDENTIALS_CHANNEL.md` (password only via separate private channel / `DEMO_LOGIN.json`)
- `OWNER_FEEDBACK_CHECKLIST.md`
- `STOP_AND_REVOKE.md`
- `README.md` (status: 12B.2 PASS; do not send until approval)

---

## 6. Remaining limitations (non-blocking)

1. Quick Tunnel URL is temporary; rebuild APK if `cloudflared` restarts.  
2. No Cloudflare Access password on the free Quick Tunnel — rely on gated registration, strong demo password, short window, revoke script.  
3. Welcome “I already have an account” control is easy to miss on this panel (thin hit target); owner guide notes tapping just under **Create Your Farm**.  
4. Not a production deployment; debug APK only.

---

## Verdict

**PHASE 12B.2: PASS** — isolated Android demo validated over public Cloudflare HTTPS on cellular via USB ADB. **Do not send** APK or credentials until explicit approval.
