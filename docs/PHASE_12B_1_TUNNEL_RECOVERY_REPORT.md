# Phase 12B.1 — Free Tunnel Connectivity Recovery

**Verdict: READY** (with limitations below)  
**Date:** 2026-11-01  
**Budget:** $0  
**Owner handoff:** **Not sent** — wait for explicit approval before distributing APK or credentials.

Based on [`docs/PHASE_12B_SECURE_REMOTE_DEMO_REPORT.md`](PHASE_12B_SECURE_REMOTE_DEMO_REPORT.md). Security posture from 12B unchanged (isolated `dairyfarm_demo`, registration gated, reset tokens hidden).

---

## 1. Cloudflare root cause

| Layer | Finding |
|-------|---------|
| DNS | **OK** — `api.trycloudflare.com` resolves to A (`104.16.230.132`, `104.16.231.132`) and AAAA |
| TCP/443 | **Partial** — `104.16.231.132` succeeded; `104.16.230.132` **failed** |
| HTTPS to tunnel API | **OK now** — GET returns **405 Method Not Allowed** (expected; registration uses POST). Earlier 12B failures were **client timeouts**, not DNS failure |
| cloudflared | `2026.10.7` (winget) |
| Proxy / VPN | None configured (`ProxyEnable=0`) |
| Edge path | After recovery: registered `http2` to Cloudflare edge (`sin12`) |

**Root cause:** Unreliable path to Cloudflare’s Quick Tunnel anycast set under default Happy Eyeballs / dual-stack behavior. At least one advertised IPv4 edge address was unreachable from this network; 12B sessions timed out during **tunnel registration** (`Post https://api.trycloudflare.com/tunnel` deadline exceeded), not during local origin connect.

**Fix that worked (no system DNS/firewall changes):**

```text
cloudflared tunnel --url http://127.0.0.1:3010 --protocol http2 --edge-ip-version 4
```

Operator script updated: `D:\secure\dairyfarm-demo\START_REMOTE_DEMO.ps1`.

**Fallback providers:** Not required — Cloudflare Quick Tunnel recovered. No alternate binaries installed; no new accounts created.

---

## 2. Working tunnel

| Item | Value |
|------|--------|
| Provider | Cloudflare Quick Tunnel (free, no account) |
| Temporary HTTPS endpoint | Ephemeral — see `D:\secure\dairyfarm-demo\CURRENT_TUNNEL_URL.txt` (restarted after 12B.1; prior hostname retired) |
| Origin | `http://127.0.0.1:3010` (locked demo API) |
| Database | `dairyfarm_demo` only (`ALLOW_PUBLIC_REGISTRATION=false`, `DEV_EXPOSE_RESET_TOKEN=false`) |
| Stop immediately | Stop `cloudflared` / run `D:\secure\dairyfarm-demo\STOP_AND_REVOKE.ps1` |

**Note:** Quick Tunnel URLs are **ephemeral**. Restarting `cloudflared` issues a **new** hostname; rebuild the debug APK (or re-pass `DAIRYFARM_API_BASE_URL`) for the new URL.

---

## 3. Public security verification

Executed against the live `*.trycloudflare.com` URL (not LAN). Evidence: `D:\secure\dairyfarm-demo\SECURITY_VERIFY_PUBLIC.json`.

| Check | Result |
|-------|--------|
| `GET /health` over HTTPS | PASS (200) |
| `POST /v1/auth/register-farm` | PASS (403) |
| Demo owner login + `/v1/me` | PASS (OWNER, DEMO farm) |
| Forgot-password without `devResetToken` | PASS |
| Cross-farm probe | PASS (403) |
| Cattle / finance reads | PASS |
| `/docs`, `/debug` | PASS (404) |
| DB farm count on `dairyfarm_demo` | PASS (1) |
| Dev DB exposed | **No** |

Public sync path (same HTTPS endpoint): cattle list, `GET /v1/sync/pull`, inventory, finance, farm-activity — **PASS**.

---

## 4. Android remote testing

| Step | Result |
|------|--------|
| Debug APK with tunnel HTTPS `API_BASE_URL` | Built; host confirmed inside APK |
| `adb install -r` (data preserved) | PASS |
| Artifact | `D:\secure\dairyfarm-demo\dairyfarm-debug-tunnel.apk` |
| Wi-Fi off / cellular on | Device showed **MOBILE[LTE] CONNECTED** (Jazz) with `INTERNET` while tunnel remained up |
| App launch on that network | PASS (Welcome screen) |
| On-device UI login + sync over cellular | **Incomplete** — disabling Wi-Fi dropped **wireless ADB**, so UI automation could not finish after cellular switch |
| Laptop → public HTTPS login/sync (same API the APK uses) | PASS |

Welcome UI note: on this Vivo panel, **“I already have an account”** was clipped to a ~5px strip (`bounds` effectively off-screen), which also hindered automation. Owner may need a short scroll/tap guidance, or a tiny UI padding fix in a later phase (out of 12B.1 scope).

---

## 5. Remaining limitations

1. **Ephemeral URL** — rebuild APK whenever Quick Tunnel restarts.  
2. **Laptop must stay on** — Fastify + Postgres + `cloudflared` for the whole owner session.  
3. **No Access / password on Quick Tunnel** — security relies on gated registration, strong demo password, short window, revoke script.  
4. **IPv4 edge flag required** on this network (`--edge-ip-version 4`).  
5. **On-device cellular UI login** not fully closed out after ADB loss — recommend one USB-ADB confirmation before owner send.  
6. Quick Tunnel has **no uptime SLA** (Cloudflare account-less terms).

---

## 6. Verdict

**READY** for private owner distribution **after operator approval**, provided:

1. Tunnel is running with the current hostname (or APK rebuilt for a new hostname).  
2. Credentials shared only out-of-band from `D:\secure\dairyfarm-demo\DEMO_LOGIN.json` (never commit / never paste into chat).  
3. Prefer a quick USB-ADB smoke login on cellular before the UAE handoff window.

**Not done in 12B.1:** owner send, paid hosting, domain purchase, historical import, web/PWA, production signing changes, development DB exposure.
