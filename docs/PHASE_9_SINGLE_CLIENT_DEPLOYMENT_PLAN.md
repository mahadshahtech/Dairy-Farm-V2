# Phase 9 — Single-Client Production Deployment Plan

**Status:** Planning only — **no deployment performed**. Awaiting approval before any cloud provision or cutover.  
**Date:** 2026-10-29  
**Product context:** One paying dairy farm client; private signed APK (no Google Play); multi-tenant code retained for later farms.

---

## 1. Current architecture (audit summary)

```
[Owner/Employee Android apps]
        |  HTTPS (release) / LAN HTTP (debug only)
        v
[TLS reverse proxy]  -->  [Fastify API :3010, Node ≥20]
                                |
                    +-----------+-----------+
                    v                       v
              [PostgreSQL]            [UPLOAD_ROOT volume]
         (farms, members,           (cattle photos, receipts)
          sales, sync, …)
```

| Layer | Facts |
|-------|--------|
| API | Fastify 5, version `0.13.0`, health `/live` `/ready` `/health` |
| Auth | JWT access + opaque refresh; RBAC OWNER/MANAGER/EMPLOYEE |
| Isolation | JWT `farmId` + live membership check; all queries/uploads scoped by farm |
| Android release | `com.dairyfarm.app`, HTTPS-only `apiBaseUrl`, SQLCipher Room, `allowBackup=false` |
| Android debug | `com.dairyfarm.app.debug` — **keep for your pilot; do not wipe** |
| Signing | Existing permanent keystore at `D:\secure\` (+ BitLocker USB backup) — **do not regenerate** |
| Backups | Scripts: `scripts/backup-postgres.ps1`, `backup-uploads.ps1`, `verify-restore.ps1` |

**Multi-farm today:** One physical deployment can host many farms in one Postgres. For the first client, create **one farm** via owner registration / onboarding; do not remove farm-scoped tables or JWT claims.

---

## 2. Recommended infrastructure (low-cost, one client)

### Target topology (recommended)

| Component | Recommendation | Why |
|-----------|----------------|-----|
| **VM / VPS** | 1× small VPS (2 vCPU, 2–4 GB RAM, 40–80 GB SSD) — e.g. **Hetzner CX22/CPX21**, **DigitalOcean Droplet**, or **Linode Nanode/shared** in a region near the client | Simple, cheap, full control; enough for one farm’s API + light traffic |
| **OS** | Ubuntu 24.04 LTS | Straightforward Node + Caddy/Nginx + systemd |
| **TLS proxy** | **Caddy** (auto HTTPS) or Nginx + Let’s Encrypt | Terminate TLS; proxy to `127.0.0.1:3010`; `TRUST_PROXY=true` |
| **API process** | systemd running `node dist/index.js` | Matches existing `DEPLOYMENT_GUIDE.md` |
| **PostgreSQL** | **Managed Postgres** (preferred) *or* Postgres on same VPS with automated dumps | Managed = easier backups/PITR; same-VPS = lowest cost |
| **Object/files** | Persistent disk directory for `UPLOAD_ROOT` (bind-mounted volume) | Photos/receipts must survive redeploys |
| **DNS** | One domain/subdomain you control (e.g. `api.yourdomain.com`) | Required for Let’s Encrypt + release APK URL |
| **CDN / WAF** | Optional Cloudflare proxy (orange cloud) in front of API | DDoS/basic WAF; disable caching for API |

### What we are **not** recommending (for one client)

- Kubernetes, multi-region active-active, separate microservices  
- Google Play, Firebase App Distribution (optional later; not required)  
- SaaS billing / Stripe  
- Separate staging cluster (optional cheap second droplet later)

### Two concrete options

#### Option A — Lowest cost (~**$8–15 / month**)

- 1 VPS: API + Postgres + uploads on one machine  
- Daily `pg_dump` + upload tarball to **off-box** storage (Backblaze B2 / Wasabi / second USB encrypted offline)  
- Caddy + Let’s Encrypt  

**Tradeoff:** You operate Postgres (updates, restore drills). Restore already proven in Phase 8.5 against `dairyfarm_restore_test`.

#### Option B — Balanced reliability (~**$20–35 / month**) — **preferred for a paying client**

- 1 small VPS: API + `UPLOAD_ROOT` only  
- **Managed PostgreSQL** (e.g. Hetzner Managed DB, DigitalOcean Managed DB, Neon/Supabase paid tier with daily backups)  
- Automated provider backups + your weekly `pg_dump` export to B2  
- Caddy + Let’s Encrypt  

**Tradeoff:** Slightly higher cost; much less “DB on a single disk fails” risk.

**Recommendation for first commercial client: Option B** if budget allows; otherwise Option A with **strict off-box backup** and a quarterly restore drill.

---

## 3. Estimated monthly operating costs (USD, indicative)

| Line item | Option A | Option B |
|-----------|----------|----------|
| VPS 2 vCPU / 2–4 GB | $5–12 | $5–12 |
| Managed Postgres (1 GB–shared) | — | $10–20 |
| Domain (.com) | ~$1/mo amortized | ~$1/mo |
| Object storage for backups (10–50 GB) | $0.50–2 | $0.50–2 |
| Outbound traffic (light) | usually included | usually included |
| **Total (typical)** | **~$8–15** | **~$20–35** |

One-time: domain registration, TLS (free via Let’s Encrypt), your time for cutover.  
Not included: your support labor, client phones, SMS/email invite channel (still out-of-band until a provider is added).

---

## 4. Backend & database deployment architecture

### Production data plane

1. Empty production Postgres database + role with DML + migrate rights (**new** DB — never point prod at `dairyfarm_dev`).  
2. Run `npm ci --omit=dev` → `npm run build` → `npm run db:migrate` on the server.  
3. Persistent `UPLOAD_ROOT` (e.g. `/var/lib/dairyfarm/uploads`).  
4. Production `.env` (on server only):

| Variable | Rule |
|----------|------|
| `NODE_ENV` | `production` |
| `DATABASE_URL` | Managed/remote URL (**not** localhost — enforced) |
| `JWT_*_SECRET` | Distinct `openssl rand -hex 32` values |
| `DEV_EXPOSE_RESET_TOKEN` | `false` |
| `CORS_ORIGINS` | Empty (mobile Bearer clients) or explicit if you add a web admin later |
| `TRUST_PROXY` | `true` behind Caddy/Nginx |
| `CRON_SECRET` | Set; call month-close cron with header |
| `UPLOAD_ROOT` | Persistent path |
| `HOST` / `PORT` | `127.0.0.1` / `3010` (proxy-only) or `0.0.0.0` if needed |

5. systemd unit + proxy health checks: `/live` (liveness), `/ready` (readiness).

### Multi-tenant preservation

- Keep single schema / `farms` / `farm_memberships`.  
- First client = **one row in `farms`** + owner membership.  
- Future clients = additional farms on the **same** API/DB (or later split by connection string) without rewriting Android.  
- Do not hard-code one farm ID into the APK.

### Dev vs prod separation

| Environment | Database | Purpose |
|-------------|----------|---------|
| Laptop | `dairyfarm_dev` | Development — **do not deploy / overwrite** |
| Laptop | `dairyfarm_restore_test` | Restore drills only |
| Cloud | `dairyfarm_prod` (name TBD) | Client live data only |

---

## 5. HTTPS & domain strategy

1. Register a domain you control (or use a subdomain of an existing one).  
2. DNS `A`/`AAAA` → VPS public IP (or CNAME to host).  
3. Caddy example:

```caddy
api.yourdomain.com {
  reverse_proxy 127.0.0.1:3010
}
```

4. Confirm `https://api.yourdomain.com/health` returns OK from a phone on cellular (not only Wi‑Fi).  
5. Build release APK with:

```powershell
.\gradlew.bat :app:assembleRelease -PapiBaseUrl=https://api.yourdomain.com/
```

(Requires loading existing `DAIRYFARM_STORE_*` from `D:\secure\dairyfarm-keystore-secrets.txt` — **do not create a new keystore**.)

6. Release network security already denies cleartext; Gradle rejects `http://` API bases.

---

## 6. Private APK distribution & updates (no Play Store)

### Install (first time)

1. Build **signed** `com.dairyfarm.app` release APK (same permanent keystore).  
2. Deliver via private channel: encrypted USB, Signal/WhatsApp document, or HTTPS link on your domain (e.g. `https://updates.yourdomain.com/dairyfarm-1.x.x.apk`) with basic auth or a short-lived signed URL.  
3. Client enables **Install unknown apps** for the installer source (Files / Browser) on Android.  
4. Install release app **alongside** any debug build — different application IDs; **debug data is not erased**.

### Updates (preserve local data)

| Rule | Detail |
|------|--------|
| Same `applicationId` | Always `com.dairyfarm.app` |
| Same signing key | Always the permanent keystore in `D:\secure\` |
| Higher `versionCode` | Bump in `app/build.gradle.kts` each release |
| Install method | `adb install -r` or on-device “update” install over previous APK |
| Local DB | SQLCipher DB retained across upgrades when package name + keystore identity unchanged |
| Server | Run migrations **before** forcing clients to update if schema/API changed |

### Update playbook

1. Migrate production DB if needed.  
2. Deploy new API `dist`.  
3. Build APK with bumped `versionCode` / `versionName`.  
4. Smoke-test on your device (login, sync, one sale).  
5. Send APK + short changelog to owner; they install over existing app.  
6. Keep previous APK + git tag for rollback.

### Rollback

- API: redeploy previous `dist` + matching migration policy (prefer forward-only migrations).  
- APK: reinstall previous signed APK (same key); local data remains if DB schema still compatible.

---

## 7. Client onboarding & staff access

1. **Provision prod** (API + DB + TLS) and confirm `/health`.  
2. **Register owner** once (existing register endpoint / first-run flow) → creates farm + OWNER.  
3. Owner invites staff (Manager/Employee) via in-app invite; share invite link/token **out-of-band** (Phase 12: no email provider yet).  
4. Employees install the **same** release APK; accept invite; RBAC enforced server-side.  
5. Train: offline entry → Sync Status; do not uninstall to “fix”; screen lock recommended (SQLCipher + Keystore).  
6. Document owner contacts and your support channel.

Future farms: repeat farm registration (or admin tooling later); same APK can point at same API.

---

## 8. Security, backups, recovery

### Security (retain)

- HTTPS only for release clients  
- Distinct JWT secrets; `DEV_EXPOSE_RESET_TOKEN=false`  
- Farm isolation + RBAC (already tested)  
- SQLCipher + Keystore-backed session/DB secrets on device  
- Rate limits; `CRON_SECRET` for auto-close  
- Keystore + secrets: `D:\secure` + BitLocker USB only  

### Backups

| Asset | Cadence | Retention | Location |
|-------|---------|-----------|----------|
| Postgres logical dump | Daily | ≥14 days | Off-box object storage + optional weekly offline |
| Managed provider snapshot | If Option B | Provider default | Provider console |
| `UPLOAD_ROOT` | Daily | ≥14 days | Same off-box store |
| Keystore / JWT secrets | On change | Forever (vault) | `D:\secure` + BitLocker USB |

Use existing scripts adapted to Linux cron or keep Windows jump host; after restore, prefer isolated DB verification (Phase 8.5 pattern).

### Recovery (RTO/RPO targets — from BACKUP_RECOVERY.md)

- **RPO:** ≤ 24 h with daily dumps (tighter if provider PITR).  
- **RTO:** ≤ 4 h for DB restore to a standby host + API restart.  
- Quarterly: restore dump into empty DB → count/finance checks → document PASS.

### Monitoring & responsibilities

| Area | You (operator) | Client |
|------|----------------|--------|
| VPS uptime, TLS renew, API process | Own | Report outages |
| DB backups / restore drills | Own | — |
| APK builds & private distribution | Own | Install updates |
| Owner invites / staff RBAC | Guide | Day-to-day invites |
| Device screen locks / lost phone | Advise wipe/reinstall + re-login | Physical security |
| Feature requests | Backlog | — |

Lightweight monitoring: UptimeRobot/Better Stack free tier on `https://api…/health`; optional log rotation (`LOG_LEVEL=info`).

---

## 9. Deployment checklist (when approved)

**Do not execute until Phase 9 approval.**

- [ ] Domain DNS ready  
- [ ] VPS provisioned; SSH hardened; firewall allow 80/443 only (API not public raw 3010)  
- [ ] Postgres provisioned (**new** empty DB)  
- [ ] Production `.env` set; start fails if misconfigured  
- [ ] `UPLOAD_ROOT` persistent  
- [ ] `npm ci --omit=dev` / `build` / `db:migrate` / systemd enabled  
- [ ] Caddy/Nginx TLS; `/live` `/ready` OK from cellular  
- [ ] Backup cron + first successful off-box dump  
- [ ] One restore drill on empty scratch DB  
- [ ] Load existing signing secrets; build signed release with `https://api…/`  
- [ ] `apksigner verify`; install on test phone **without** removing debug app  
- [ ] Owner onboarding + one employee invite smoke test  
- [ ] Hand off APK + short user guide  

---

## 10. Remaining blockers & risks

| ID | Severity | Item |
|----|----------|------|
| P9-A | **High** | No production domain/HTTPS endpoint yet — APK cannot be pointed at real API |
| P9-B | **High** | Signed release APK against production URL not yet built/installed (keystore exists; build deferred) |
| P9-C | Medium | Invite/reset tokens still out-of-band (no email/SMS provider) |
| P9-D | Medium | Single-VPS Option A = single point of failure without off-box backups |
| P9-E | Medium | Client must allow unknown-app installs; training required |
| P9-F | Low | Cost estimates vary by region/provider currency |
| P9-G | Low | Future multi-farm on one DB needs capacity/backup sizing revisit |

**Not blockers for planning:** multi-tenant schema, RBAC, offline sync, SQLCipher, permanent signing key, isolated restore procedure (proven in Phase 8.5).

---

## 11. Approval gate

| Decision | Ask |
|----------|-----|
| Hosting option | **A** (cheapest) or **B** (managed DB — recommended) |
| Cloud provider / region | e.g. Hetzner Falkenstein, DO Singapore, etc. |
| Domain name | For `api.…` |
| Proceed to provision | Explicit **YES — begin Phase 10 deployment** (name TBD) |

---

**Phase 9 stopped for approval. No servers provisioned, no production deploy, no APK build, no changes to `dairyfarm_dev` or the debug app.**
