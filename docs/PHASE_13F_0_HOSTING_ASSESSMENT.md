# Phase 13F.0 — Production Infrastructure Assessment

**Date:** 2026-11-08  
**Authorization:** Research / architecture / cost / deployment **preparation only**  
**Verdict:** **ASSESSMENT COMPLETE** — no purchase, no provision, no production deploy  

Phase 13E.1 remains **BLOCKED** (no authorized ADB device; Cloudflare Quick Tunnel API unreachable). This document does **not** claim 13E.1 PASS.

---

## 1. Current-state audit

### What already exists

| Asset | Location / status |
|-------|-------------------|
| Fastify + PostgreSQL API | `backend/` — Node ≥20, Drizzle migrations, `/live` `/ready` `/health` |
| Android release | Signed APK/AAB (13E); HTTPS-only release NSC; permanent keystore in `D:\secure\` |
| Web + PWA | `web/` (13C/13D); cookie/CSRF; same API |
| Deploy docs | `DEPLOYMENT_GUIDE.md`, `PHASE_9_SINGLE_CLIENT_DEPLOYMENT_PLAN.md`, `BACKUP_RECOVERY.md` |
| Backup scripts | `scripts/backup-postgres.ps1`, `backup-uploads.ps1`, `restore-postgres.ps1`, `verify-restore.ps1` |
| Local staging profile | `backend/.local-staging-13e1/` (gitignored) — synthetic farm; registration gated |
| Deploy templates (new) | `deploy/*.example` — **not executed** |

### Product surfaces that must share one backend

```
Android (offline-capable) ─┐
Web desktop/tablet ────────┼── HTTPS ──► TLS proxy ──► Fastify ──► PostgreSQL
iPhone PWA (online-first) ─┘                 │
                                             └── UPLOAD_ROOT (photos/receipts)
```

**Same-origin (or carefully allow-listed CORS) for web cookies** is strongly preferred: serve Vite `dist` and `/v1` behind one hostname (see `deploy/Caddyfile.example`).

### Explicit non-goals today

- No billable cloud resources created  
- Owner demo DB / tunnel untouched  
- Keystore untouched  
- No historical import  
- Staging Postgres must **not** be exposed on the public internet (API only via HTTPS proxy)

---

## 2. Hosting options compared

### Option A — Low-cost VPS (API + Postgres + uploads on one machine)

| Dimension | Assessment |
|-----------|------------|
| Recurring cost | **Estimate** ~**$8–18/mo** (VPS + domain amortized + B2 backups). Hetzner-class CX23 ~**€5.99/mo excl. VAT** (third-party 2026 listings; **confirm on provider site before buy**). |
| Reliability | Single node = single failure domain; acceptable for one farm if backups are off-box and restore drills are quarterly |
| Persistent DB | Local Postgres on NVMe; operator patches/updates |
| Backup/restore | Existing `pg_dump` scripts + offsite object storage; Phase 13A restore pattern already proven locally |
| TLS / domain | Let’s Encrypt via Caddy/Nginx; needs owned domain |
| Email | Still out-of-band unless provider added |
| Complexity | Medium — SSH, systemd, firewall, Postgres care |
| Limits | Disk/RAM on small VPS; no HA |
| Monitoring | External uptime ping on `/health` |
| Privacy / region | Choose EU/SG/US region for latency to client; document processing location to owner |

**Fit:** Budget-first commercial pilot. Requires disciplined backups.

### Option B — VPS API + managed PostgreSQL (**recommended for a paying farm**)

| Dimension | Assessment |
|-----------|------------|
| Recurring cost | **Estimate** ~**$25–50/mo**. Example building blocks: DigitalOcean Droplet 1–2 GiB **verified list** ~$6–12/mo; Managed Postgres 1 GiB **verified** ~$15.15/mo (DO pricing pages, 2026). Hetzner managed DB alternatives vary by region — **confirm live quotes**. |
| Reliability | DB snapshots / PITR from provider; API still single VPS unless duplicated later |
| Persistent DB | Managed volume + automated provider backups |
| Backup/restore | Provider snapshots **plus** weekly logical dump to B2 (defense in depth) |
| TLS / domain | Same as A |
| Email | Same gap until provider chosen |
| Complexity | Lower DB ops burden; still need Linux/API ops |
| Limits | Managed plan size; storage growth billed |
| Monitoring | Provider DB metrics + `/ready` |
| Privacy / region | Keep API + DB **same region**; avoid cross-region DB traffic costs/latency |

**Fit:** Real dairy-farm client with live financial/cattle data — **preferred**.

### Option C — Fully managed PaaS (Railway / Render / Fly + managed DB)

| Dimension | Assessment |
|-----------|------------|
| Recurring cost | **Estimate** often **$20–70+/mo** once always-on + Postgres; free tiers sleep or lack durable prod guarantees |
| Reliability | Good for hobby; cold starts / free limits **not** suitable as sole production for a farm |
| Persistent DB | Usually yes on paid tiers |
| Backup | Provider-dependent; verify PITR before choosing |
| TLS | Often included on `*.onrender.com` etc.; custom domain still recommended |
| Complexity | Lowest deploy UX; less SSH control |
| Limits | Sleep, egress, build minutes — **reject free tier for production** |

**Fit:** Optional **staging only** on a paid always-on mini plan; not first choice for production of farm money data.

### Option D — Free-tier / Quick Tunnel (**staging experiments only**)

| Dimension | Assessment |
|-----------|------------|
| Recurring cost | $0 |
| Reliability | **Poor** — 13E.1 showed `api.trycloudflare.com` **timeouts** in this environment; Quick Tunnels have no uptime SLA |
| Persistent DB | Local laptop DB only — not a production host |
| TLS | Ephemeral hostnames; APK must be rebuilt when URL changes |
| Complexity | Low for demos; high operational churn |
| Limits | Not for client live data |

**Fit:** Temporary signed-E2E unblocking **when network allows** — never production.

### What not to use for production

- Ephemeral containers without persistent `UPLOAD_ROOT`  
- Shared “demo” database for a paying client  
- Cleartext / LAN URLs in release APKs  
- Kubernetes for a single farm (ops overhead)  
- Exposing PostgreSQL port `5432` to `0.0.0.0`

---

## 3. Recommendation (real dairy farm client)

**Primary recommendation: Option B**

1. **Small VPS** (2 vCPU / 2–4 GB RAM, 40–80 GB SSD) in a region with acceptable latency for the farm (document choice with owner).  
2. **Managed PostgreSQL** (1–2 GB class to start) with automated daily backups.  
3. **Caddy** terminating TLS for:
   - `https://app.<domain>/` → web/PWA static + `/v1` proxy (same-origin)  
   - optional `https://api.<domain>/` for Android if desired  
4. **Persistent disk** for `UPLOAD_ROOT`.  
5. **Offsite** logical dumps + upload tarballs to **Backblaze B2** (**verified** list ~$6.95/TB-mo; first 10 GB free — confirm [Backblaze pricing](https://www.backblaze.com/cloud-storage/pricing)).  
6. **Private APK** distribution (sideload) unless Play is separately approved later.  
7. Keep multi-tenant schema; first client = one `farms` row.

**Fallback if budget is hard-capped:** Option A with **mandatory** daily off-box dumps + quarterly restore drill (scripts already exist).

---

## 4. Environment isolation design

| Env | Purpose | Database | Public URL | Data |
|-----|---------|----------|------------|------|
| **Development** | Laptop engineering | `dairyfarm_dev` | `http://127.0.0.1:3010` / LAN debug | Synthetic / eng only |
| **Staging** | Signed APK + web E2E | **New** `dairyfarm_staging` on cloud (or dedicated local DB) | `https://staging.<domain>` | Synthetic only |
| **Production** | Live farm | `dairyfarm_prod` | `https://app.<domain>` / `api.<domain>` | Client live data |
| **Demo (optional retain)** | Owner sales demo | `dairyfarm_demo` | Existing demo tunnel **until owner says stop** | Synthetic demo — **never** merge into prod |

Rules:

- Distinct JWT secrets per env.  
- `ALLOW_PUBLIC_REGISTRATION=false` and `DEV_EXPOSE_RESET_TOKEN=false` on staging + prod.  
- Staging firewall: SSH from operator IPs; 80/443 only; **Postgres not public**.  
- No restore of prod dumps into staging without anonymization policy (default: **forbid**).

---

## 5. Deployment preparation (not executed)

Templates added under `deploy/`:

- `env.production.example` / `env.staging.example`  
- `Caddyfile.example` (same-origin web + API)  
- `dairyfarm-api.service.example`  
- `README.md`  

Existing runbooks remain authoritative: `DEPLOYMENT_GUIDE.md`, Phase 9 plan, `BACKUP_RECOVERY.md`.

### Intended cutover sequence (after purchase approval only)

1. Register/transfer domain; create DNS records.  
2. Provision VPS + managed DB; harden SSH; UFW allow 22 (restricted), 80, 443.  
3. Create empty prod DB role; set production `.env`; `npm ci --omit=dev` → `build` → `db:migrate`.  
4. Deploy web `dist` to `/var/www/dairyfarm-web`.  
5. Enable Caddy + systemd; verify `/health` on cellular.  
6. Enable backup cron → B2; run one isolated restore drill.  
7. Build signed Android release with production HTTPS base URL (existing keystore).  
8. Owner onboarding: create farm; invite staff out-of-band until email provider exists.

---

## 6. Backup, restore, migration, monitoring, rollback

| Topic | Plan |
|-------|------|
| **RPO** | ≤ 24 h (daily logical dump); tighter if managed PITR used |
| **RTO** | ≤ 4 h restore to standby + API restart (per `BACKUP_RECOVERY.md`) |
| **Schedule** | Daily `pg_dump` + `UPLOAD_ROOT` archive; retain ≥14 days hot; monthly cold copy optional |
| **Offsite** | B2 (or equivalent) with bucket versioning; encrypt at rest (provider + optional client-side) |
| **Verify** | Quarterly `verify-restore.ps1` (or Linux equivalent) into scratch DB whose name contains `restore` |
| **Migrations** | Forward-only; migrate **before** forcing APK upgrades that need new schema |
| **Monitoring** | Uptime check on `/health` + `/ready`; alert on backup job failure; disk ≥80% |
| **Rollback** | Redeploy previous `dist`; prefer forward DB migrations; APK rollback via previous signed artifact (same keystore) |
| **Uploads DR** | Still **NOT TESTED** (checklist B-UPLOAD-DR) — schedule first drill on staging |

---

## 7. Stable HTTPS staging plan (unblock 13E.1)

Priority order once purchases/network allow:

| Priority | Approach | Notes |
|----------|----------|-------|
| **1 (preferred)** | Staging subdomain on the **same cheap VPS** as a second Caddy site + second API process/DB | Stable hostname; rebuild APK once; reusable for web/PWA |
| **2** | Cloudflare **named** Tunnel (account login) to local/staging API | More stable than Quick Tunnel; still $0 tunnel; requires CF account |
| **3** | Retry Quick Tunnel when `api.trycloudflare.com` is reachable | Ephemeral URL → APK rebuild each time; OK for one-shot E2E |
| **Reject** | Self-signed TLS for release APK | Release trust store will fail without custom CA install |

**Also required for 13E.1:** connect **Vivo V2109** with USB debugging authorized (`adb devices -l` non-empty). Emulator must not substitute hardware evidence.

Suggested staging smoke after HTTPS is up:

1. Rebuild signed APK: `-PapiBaseUrl=https://staging.<domain>/`  
2. Install beside debug demo (do not clear demo data).  
3. Login, cattle write, offline queue sync, logout.  
4. Confirm rows only in staging DB.

---

## 8. Security, privacy, email, deletion (remaining)

| Item | Status | Action |
|------|--------|--------|
| B-HOST | **BLOCKED** | Owner approval to purchase + deploy |
| B-SIGN hardware HTTPS | **PARTIAL / 13E.1 BLOCKED** | Device + staging HTTPS |
| B-MAIL | **FAIL** | Choose Resend/Postmark/SES **or** written waiver for out-of-band invites/resets |
| B-PRIV | **FAIL** | Publish privacy policy URL; define account/farm data deletion runbook (ops and/or API) |
| Registration / reset tokens | Enforced false in prod templates | Keep gated |
| CORS | Explicit origins for web; empty OK for Bearer-only Android | Same-origin preferred |
| Keystore | Offline vault + BitLocker USB | Never in cloud git |
| Play Store | Optional later | Privacy/Data safety/deletion harder requirements |

Email cost **estimate** (when approved): transactional providers often ~$0–20/mo at low volume — **confirm provider pricing**; until then, invite/reset tokens stay out-of-band.

---

## 9. Monthly cost estimate (USD)

**Legend:** **Verified** = published provider list price retrieved 2026-11-08 via web search / vendor pages. **Estimate** = range / FX / optional add-ons.

| Line item | Option A (VPS+local PG) | Option B (VPS+managed PG) | Confidence |
|-----------|-------------------------|---------------------------|------------|
| Compute VPS | ~$6–12 | ~$6–12 | Verified ballpark (Hetzner CX23 ~€5.99 excl. VAT; DO Droplet from $6) — **re-quote at purchase** |
| Managed Postgres | — | ~$15–31 | **Verified** DO 1 GiB ~$15.15; 2 GiB ~$30.45 |
| Domain | ~$1/mo amortized | ~$1/mo | Estimate (TLD-dependent) |
| Object backup (≤50 GB) | ~$0–1 | ~$0–1 | **Verified** B2 ~$0.00695/GB-mo after 10 GB free |
| Uptime monitor | $0–5 | $0–5 | Estimate / free tier |
| Email (optional) | $0–20 | $0–20 | Estimate |
| **Typical total** | **~$8–18** | **~$25–50** | Combined estimate |
| One-time | Domain + setup labor | Same | Estimate |

**Not included:** operator labor, phones, Play fees, pen-test, multi-region HA.

---

## 10. Concrete deployment checklist (approval-gated)

### Approvals required before any spend

- [ ] **Owner approves Option B (or A)** and monthly budget ceiling  
- [ ] **Owner approves domain** name / DNS control  
- [ ] **Owner approves cloud region** (latency + data location acknowledgment)  
- [ ] **Owner approves email provider** or **signs out-of-band invite waiver**  
- [ ] **Owner approves privacy policy publication** + deletion procedure  
- [ ] Explicit **Phase 13F deploy authorization** (separate from this 13F.0 assessment)

### After approval (execution phase — not this document)

- [ ] Purchase VPS + (if B) managed Postgres + domain  
- [ ] Harden SSH/firewall; install Node 20+, Caddy, (Postgres if A)  
- [ ] Create empty prod + staging databases/roles  
- [ ] Deploy API + web using `deploy/` templates  
- [ ] TLS green; `/health` OK on cellular  
- [ ] Backups to B2; first restore drill PASS  
- [ ] Staging HTTPS live → resume **13E.1** signed E2E on Vivo  
- [ ] Production owner farm create; staff invites  
- [ ] Signed production APK with prod URL; private distribute  

---

## 11. Remaining blockers (rollup)

1. **Purchase / deploy authorization** (B-HOST)  
2. **ADB device** for signed E2E (13E.1)  
3. **Reachable stable staging HTTPS** (named tunnel or cheap staging host)  
4. **Privacy + deletion** (B-PRIV)  
5. **Email or waiver** (B-MAIL)  
6. **Upload restore drill** (B-UPLOAD-DR)  
7. Optional: iPhone Safari hardware (13D PARTIAL)

---

## Verdict

**ASSESSMENT COMPLETE.** Recommended production shape is **VPS + managed PostgreSQL + Caddy same-origin web/API + offsite B2 dumps**, ~**$25–50/mo** estimated for a real single-farm client, with a cheaper all-in-one VPS fallback. Staging should be a stable HTTPS sibling to finish 13E.1 — not Quick Tunnel alone.

**No infrastructure was purchased or deployed in Phase 13F.0.**

**Stop here.** Await explicit approval before Phase 13F provisioning or any billable action.
