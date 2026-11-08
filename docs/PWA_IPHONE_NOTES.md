# DairyFarm PWA — iPhone & install notes

## What this is

DairyFarm web (`web/`) is an **installable progressive web app** sharing the Fastify/PostgreSQL backend with Android. It is **not** a native App Store iOS app and does **not** provide Android-equivalent offline mutation queues.

## Install on iPhone (Safari)

1. Open the DairyFarm URL in **Safari** (Chrome/in-app browsers often cannot Add to Home Screen correctly).  
2. Tap **Share**.  
3. Tap **Add to Home Screen**.  
4. Confirm the name **DairyFarm** → **Add**.  
5. Launch from the home screen for standalone display (no Safari chrome).

## Install on Android Chrome

Use **Install app** / **Add to Home screen** when the browser offers it.

## Install on desktop (Chrome / Edge)

Use the install icon in the address bar or the browser menu when available.

## Offline behaviour (honest limits)

| Capability | Status |
|------------|--------|
| Cached app shell (HTML/JS/CSS/icons) | Yes, where the service worker installed successfully |
| Read farm data offline | **No** — API is NetworkOnly |
| Create/edit/delete offline | **No** — mutations refused; nothing is queued |
| Background sync / push | **Not implemented** |
| Duplicate submit after reconnect | Mitigated — offline mutations throw before fetch; user must re-submit consciously |

When offline, a banner states that writes are disabled. Form values remain in the open UI until you dismiss them — they are not auto-sent later.

## Service worker cache policy

- Precaches versioned app-shell assets.  
- `/v1/*`, `/health`, `/live`, `/ready` → **NetworkOnly** (no caching of authenticated JSON or financial payloads).  
- Same-origin static images/fonts/scripts → CacheFirst with bounded expiration.  
- Updates use a **prompt** (“Refresh”) rather than silent hijack.

## Session security

- Auth uses HttpOnly cookies (`df_access`, `df_refresh`) + readable `df_csrf`.  
- Tokens are **not** stored in `localStorage`.  
- Mutating requests send `X-CSRF-Token`.  
- **Production recommendation:** serve the web app and API on the **same site** (reverse proxy) so Secure cookies and CSRF work without fragile cross-site cookie setups. Cross-origin SPA→API with `SameSite` cookies is restricted on modern browsers — prefer same-origin.

## Shared devices

Log out after use. Clearing site data removes the service worker cache and cookies. Do not rely on the PWA for multi-user kiosk isolation beyond logout.

## Testing status

See `docs/PHASE_13D_IPHONE_PWA_REPORT.md` for automated results and whether physical iPhone Safari was exercised.
