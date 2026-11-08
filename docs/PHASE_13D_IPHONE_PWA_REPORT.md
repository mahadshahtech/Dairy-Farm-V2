# Phase 13D — iPhone PWA & Mobile Web Report

**Date:** 2026-11-08  
**Authorization:** Phase 13D approved after 13C PASS  
**App:** `web/` (React 19 + Vite PWA)  
**Verdict:** **PARTIAL**

PWA foundation, mobile UX, secure service-worker caching, honest offline behaviour, and automated regressions are complete. **Physical iPhone Safari install/login was not available in this environment** and is reported as **NOT TESTED** (not claimed as PASS via desktop emulation).

No demo DB mutation, tunnel rotation, keystore changes, hosting purchase, production deploy, or historical imports.

---

## PASS gate

| # | Criterion | Result |
|---|-----------|--------|
| 1 | Valid PWA manifest + install assets | **PASS** — `dist/manifest.webmanifest`, icons 192/512/180, theme/standalone |
| 2 | Mobile UI functional & responsive | **PASS** — bottom nav, safe-area, 44px targets, overflow checks 320–768 + desktop |
| 3 | Browser security checks | **PASS** — cookies/CSRF unchanged; SW NetworkOnly for `/v1/*`; no localStorage tokens |
| 4 | Offline behaviour safe & documented | **PASS** — shell cache only; mutations refused offline; `docs/PWA_IPHONE_NOTES.md` |
| 5 | Automated regressions | **PASS** — web Vitest 13/13; Playwright 3/3; backend Vitest 108/108 |
| 6 | Actual iPhone testing status honest | **PASS (honesty)** / hardware **NOT TESTED** |

**Overall:** **PARTIAL** — implementation and automation gate met; real-device Safari checklist remains open until an operator runs install + critical paths on hardware.

---

## 1. Implemented PWA features

| Feature | Implementation |
|---------|----------------|
| Web app manifest | `vite-plugin-pwa` → `dist/manifest.webmanifest` (name DairyFarm, standalone, theme `#1B4332`) |
| Icons | `web/public/icons/icon-192.png`, `icon-512.png`, `apple-touch-icon.png` |
| iOS meta | `apple-mobile-web-app-*`, `apple-touch-icon`, `viewport-fit=cover` in `index.html` |
| Service worker | `generateSW` + versioned precache; update via **prompt** (`UpdatePrompt`) |
| App-shell offline | Precached HTML/JS/CSS/icons where SW installs |
| API cache safety | `/v1/*`, `/health`, `/live`, `/ready` → **NetworkOnly** |
| Install UX | `InstallHelp` modal + iOS Safari auto-hint; login/header Install control |
| Connectivity | `ConnectivityBanner` + offline mutation gate in `apiRequest` |
| Standalone | `display: standalone` + CSS safe-area insets |

---

## 2. Installation steps

### iPhone Safari

1. Open the site in **Safari**.  
2. Share → **Add to Home Screen**.  
3. Confirm **DairyFarm** → Add.  
4. Launch from the home screen.

Full copy: [`docs/PWA_IPHONE_NOTES.md`](PWA_IPHONE_NOTES.md).

### Android / desktop

Chrome/Edge install prompts or “Add to Home screen” / address-bar Install when offered.

**Not claimed:** App Store publication or native iOS APIs.

---

## 3. Mobile UX changes

- Safe-area padding (top/bottom/sides) and `100dvh`.  
- Bottom primary nav (Home / Cattle / Milk / Finance / More) on `<lg`.  
- Touch targets ≥ ~44px (`min-h-11` / `.touch-target`).  
- Inputs at 16px on small screens (reduces iOS focus zoom).  
- Bottom-sheet style modals with body scroll lock.  
- Tables: horizontal overscroll without page-level overflow.  
- Offline banner; login disabled when offline.

---

## 4. Screenshots (mobile)

Under `docs/phase13d-screenshots/`:

| File | Notes |
|------|-------|
| `login-390.png` | Login + install affordance |
| `dashboard-390.png` | Dashboard + bottom nav |
| `cattle-320.png` | Narrow width |
| `milk-430.png` | Milk hub |
| `offline-banner-390.png` | Offline banner (Playwright `setOffline`) |

Viewport overflow automation: **320, 360, 390, 430, 768** (plus prior 13C desktop widths still covered by auth e2e).

---

## 5. Offline limitations (no overclaim)

| Claim | Reality |
|-------|---------|
| Full offline parity with Android | **No** |
| Offline mutation queue / background sync | **Not implemented** (by design — safety) |
| Cached financial/API JSON | **Forbidden** (NetworkOnly) |
| App shell opens offline | **Yes**, after successful SW install |
| User notified | Banner + 503 `offline` / `network_unavailable` errors |
| Silent duplicate posts on reconnect | Mitigated — offline mutations never leave the device |

---

## 6. Browser compatibility

| Browser | Expectation | Tested here |
|---------|-------------|-------------|
| Chromium (Playwright) | Install assets, SW in production build, mobile UX | **PASS** |
| Desktop Chrome/Edge PWA install | Supported where browser allows | Smoke via build/manifest |
| Android Chrome | Installable PWA | Emulated mobile viewport only |
| iPhone Safari Add to Home Screen | Primary iPhone path | **NOT TESTED** (no hardware) |
| Non-Safari iOS browsers | Limited A2HS | Documented limitation |

---

## 7. Security checks

| Check | Result |
|-------|--------|
| No auth tokens in `localStorage` | **PASS** (13C e2e + code review) |
| CSRF header on mutating cookie requests | **PASS** (existing client) |
| SW does not cache `/v1/*` | **PASS** (`NetworkOnly` in `dist/sw.js`) |
| Same-origin production architecture | **Documented** — prefer reverse-proxy same site for Secure cookies |
| Cross-origin cookie caveats | Documented in `PWA_IPHONE_NOTES.md` |
| Demo / keystore / tunnel | Untouched |

---

## 8. Automated test results

| Suite | Result |
|-------|--------|
| `web` Vitest | **13 passed** (format, CSRF, permissions, Button, SW policy, offline API gate) |
| `web` Playwright | **3 passed** (auth/modules, mobile PWA, icons) |
| `backend` Vitest | **108 passed** (24 files) — Android/API regression green |
| `web` production build | **PASS** — emits `sw.js`, `workbox-*.js`, `manifest.webmanifest` |

---

## 9. Actual iPhone testing status

| Step | Status |
|------|--------|
| Physical iPhone available | **No** (this agent environment) |
| Safari Add to Home Screen | **NOT TESTED** |
| Standalone launch | **NOT TESTED** |
| Login / CSRF / farm switch on device | **NOT TESTED** |
| One write path + report download on device | **NOT TESTED** |

Desktop Chromium mobile emulation is **not** substituted as an iPhone hardware PASS.

**Operator follow-up checklist (when a device is available):**

1. Serve web+API same-origin over HTTPS.  
2. Install via Safari A2HS.  
3. Login, dashboard, cattle create, milk sale or payment, logout.  
4. Toggle Airplane Mode — confirm banner + refused save.  
5. Confirm update prompt after a new deploy.

---

## 10. Boundaries respected

- No historical imports · no production deploy · no hosting purchase · no signing-key changes · no demo DB edits · no tunnel rotation · Android body-token auth preserved · no false offline-sync claims.

---

## Verdict

**PARTIAL** — Phase 13D delivers an installable, mobile-first PWA with safe caching and honest offline limits; automated and security gates pass. Close to full **PASS** after a recorded real iPhone Safari checklist.

**Stop here.** Await approval before Phase 13E (Android release hardening).
