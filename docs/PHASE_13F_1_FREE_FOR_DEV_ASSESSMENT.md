# Phase 13F.1 — Free-for-Dev Infrastructure Assessment

**Date:** 2026-11-08  
**Authorization:** Research and feasibility verification **only**  
**Reference catalog:** [ripienaar/free-for-dev](https://github.com/ripienaar/free-for-dev)  
**Constraints:** Owner has **no domain** and will **not** purchase hosting or add a **payment card** at this stage  

**Verdict:** **PARTIAL** — a genuine **$0 / no-card HTTPS staging stack** is identified and documented; **no $0 stack is appropriate for real dairy-farm production**; Pakistan signup eligibility remains **UNVERIFIED** until the owner creates accounts (accounts were **not** created in this phase).

Phase 13E.1 remains **BLOCKED**. This document does **not** claim 13E.1 PASS. Nothing was purchased, deployed, or provisioned.

---

## Evidence classes

| Tag | Meaning |
|-----|---------|
| **VERIFIED** | Confirmed from current official provider documentation / pricing pages retrieved 2026-11-08 |
| **UNVERIFIED** | Plausible from marketing, free-for-dev, or third-party writeups; not confirmed in official docs, or requires live signup |
| **UNSUITABLE** | Conflicts with no-card / no-domain / Fastify+Postgres / farm-data requirements |

**Important:** free-for-dev entries can lag reality. Prefer the VERIFIED rows below over the catalog wording (notably Koyeb and Alwaysdata).

---

## 1. What DairyFarm V2 needs

| Surface | Requirement |
|---------|-------------|
| API | Fastify / Node.js ≥20, cookie+CSRF web auth, Bearer Android |
| DB | **PostgreSQL** (Drizzle) — do **not** rewrite to another engine for a free tier |
| Web / iPhone PWA | Prefer **same-origin** with API (cookies) |
| Android signed release | Stable **public HTTPS** base URL (ephemeral Quick Tunnel URLs force APK rebuilds) |
| Uploads | Persistent object/file storage (local disk on free PaaS is usually ephemeral) |
| Staging DB | Must not be casually open; password + TLS; never expose `5432` without auth |
| Ops | Backups, restore drill, monitoring — even for staging |

---

## 2. Comparison table (serious candidates)

| Provider | Role | Free forever? | No card? | Free HTTPS hostname without owned domain | Fastify/Node | PostgreSQL | Sleep / expire | Verdict |
|----------|------|---------------|----------|------------------------------------------|--------------|------------|----------------|---------|
| **Render** | PaaS web service | **VERIFIED** free compute (limits) | **VERIFIED** no card for Free | **VERIFIED** `*.onrender.com` + managed TLS | **VERIFIED** Node / Docker | Free PG **expires 30d** — **UNSUITABLE** as sole long DB | Web: spin down **15 min**; 750 Free instance hours/mo | **Staging API host — YES** |
| **Neon** | Managed Postgres | **VERIFIED** Free plan $0 | **VERIFIED** no card | N/A (DB only) | N/A | **VERIFIED** 1 GB/project, scale-to-zero after 5 min, 100 CU-h/mo | Compute suspends if monthly CU/egress exhausted; data not deleted | **Staging DB — YES** |
| **Aiven PG** | Managed Postgres | **VERIFIED** free indefinite | **VERIFIED** no card | N/A | N/A | **VERIFIED** 1 CPU / 1 GB RAM / 1 GB disk; max_connections 20; idle power-off | May power off after inactivity (power-on allowed) | **Staging DB alt — YES** |
| **Prisma Postgres** | Managed Postgres (+ optional Compute) | **VERIFIED** Free plan | **VERIFIED** no card | Compute hostname pattern **UNVERIFIED** for same-origin cookies | Compute claims Node — Fastify long-process fit **UNVERIFIED** | **VERIFIED** ~2 GB / 200k ops/mo | Ops hard-cap; daily backups on **paid** | **Staging DB alt — YES**; app host **UNVERIFIED** |
| **Cloudflare Pages** | Static web | **VERIFIED** Free | **VERIFIED** CF account (no domain needed for `*.pages.dev`) | **VERIFIED** `*.pages.dev` HTTPS | Static only; Functions ≠ Fastify | No | Build limits 500/mo Free | **Static web only** — split-origin unless API proxied |
| **Cloudflare Tunnel** | Publish local/staging | Free Zero Trust / Quick Tunnel | Account free; Quick Tunnel no account | Quick: `*.trycloudflare.com` (**ephemeral**). Named public hostname **needs domain on CF** (**VERIFIED**) | Yes (proxies to Fastify) | Local only | Quick Tunnel unstable (13E.1 timeouts) | **Staging aid PARTIAL**; not sole stable URL without domain |
| **Backblaze B2** | Object / backups | **VERIFIED** first **10 GB** free | **VERIFIED** signup no card; **public** buckets need payment history (**VERIFIED**) | N/A | N/A | N/A | Pay after 10 GB | **Private staging dumps — YES** |
| **Cloudflare R2** | Object storage | Free allowance **VERIFIED** (10 GB) | **VERIFIED** payment method required to enable R2 | N/A | N/A | N/A | Usage over free billed | **UNSUITABLE** under no-card |
| **Koyeb** | PaaS + PG | Docs list free Instance | **VERIFIED** card required; $29 hold | Custom domains on paid plans | Yes | Free PG: **5 active hours/mo**, 1 GB | Sleep / limited | **UNSUITABLE** (card) |
| **Northflank** | PaaS | Sandbox free | Pricing says “no card”; **docs VERIFIED**: payment method required to create resources | `*.code.run` TLS claimed | Containers | 1 addon DB | Always-on within Sandbox | **UNSUITABLE** until card policy reconciled |
| **Alwaysdata** | Shared hosting | Marketing: free / personal | Marketing “no card”; **register page VERIFIED** requires card validation | Free subdomain claimed; no custom domain on free (catalog) | Node claimed | PostgreSQL claimed | Personal-use wording | **UNSUITABLE** (card gate) |
| **Oracle Always Free** | VPS-class | Always Free exists | **VERIFIED** card/debit for identity | Needs domain or IP+LE | Self-host Fastify | Self-host PG | Idle reclaim risk | **UNSUITABLE** (card) |
| **Fly.io** | PaaS | **VERIFIED** no free forever; short trial | Trial no card; then card/credits | `*.fly.dev` style | Yes | Paid Managed PG | Trial ends | **UNSUITABLE** for $0 long run |
| **Resend** | Transactional email | Free tier **VERIFIED** | **VERIFIED** no card | Needs **owned domain** to send (**VERIFIED**) | API | N/A | 100/day, 3k/mo | **BLOCKED** without domain |
| **Brevo** | Email | Free **VERIFIED** 300/day | **VERIFIED** no card | Can verify a sender email without owning a domain (**VERIFIED** help docs); deliverability weaker on free-mail From | SMTP/API | N/A | Daily cap | **Staging email — YES** (prod wants domain later) |

### Pakistan eligibility

| Finding | Status |
|---------|--------|
| Official docs for Render / Neon / Aiven / Brevo / B2 / Cloudflare do **not** list Pakistan as excluded | **UNVERIFIED** (absence ≠ guarantee) |
| Oracle FAQ: Free Tier available where commercial OCI exists; PK may use adjacent region | Card still required → **UNSUITABLE** here |
| Live signup success from Pakistan | **UNVERIFIED** — owner must confirm at account creation |

---

## 3. Official documentation links (primary)

| Topic | URL |
|-------|-----|
| free-for-dev catalog | https://github.com/ripienaar/free-for-dev |
| Render Free | https://render.com/docs/free |
| Render web services / TLS | https://render.com/docs/web-services · https://render.com/docs/tls |
| Neon Free plans | https://neon.com/docs/introduction/plans |
| Aiven PG free tier | https://aiven.io/docs/products/postgresql/concepts/pg-free-tier |
| Prisma Postgres | https://www.prisma.io/postgres |
| Cloudflare Pages limits | https://developers.cloudflare.com/pages/platform/limits/ |
| Cloudflare Tunnel concepts / Quick Tunnels | https://developers.cloudflare.com/tunnel/concepts/ |
| Cloudflare Tunnel get started (domain required to publish) | https://developers.cloudflare.com/tunnel/get-started/ |
| Koyeb pricing FAQ (card) | https://www.koyeb.com/docs/faqs/pricing |
| Backblaze B2 pricing | https://www.backblaze.com/cloud-storage/pricing |
| B2 public bucket payment note | https://www.backblaze.com/docs/cloud-storage-create-and-manage-buckets |
| Cloudflare R2 get started (subscription/checkout) | https://developers.cloudflare.com/r2/get-started/ |
| Northflank billing (payment method) | https://northflank.com/docs/v1/application/billing/pricing-on-northflank |
| Oracle Free Tier FAQ (card) | https://www.oracle.com/cloud/free/faq/ |
| Fly.io free trial | https://docs.fly.io/about/free-trial |
| Resend domain requirement | https://resend.com/docs/dashboard/domains/introduction |
| Brevo Free plan limits | https://help.brevo.com/hc/en-us/articles/208580669 |

---

## 4. Architecture proposals

### A. Best **$0** HTTPS staging stack (recommended for next approved phase)

**Goal:** Stable HTTPS URL for signed Android E2E + web cookie tests, **synthetic** staging data only, **no card**, **no purchased domain**.

```
Android / browser
      │ HTTPS
      ▼
 https://dairyfarm-staging-XXXX.onrender.com   ← Render Free Web Service
      │  Fastify serves /v1 + web/dist (same-origin)
      │
      ├──► Neon Free Postgres (TLS connection string; strong password)
      │      (alt: Aiven Free PG)
      └──► Optional: B2 private bucket for pg_dump + upload blobs
```

| Piece | Choice | Why |
|-------|--------|-----|
| API + web | **Render Free** Node/Docker web service | No card; free `onrender.com` HTTPS; Node/Docker compatible; same-origin if Fastify serves `web/dist` |
| Postgres | **Neon Free** (primary) or **Aiven Free** (alt) | No card; no 30-day delete clock (unlike Render Free Postgres) |
| Uploads | Prefer **B2 private** bucket **or** accept ephemeral disk + synthetic-only photos | Render Free: local FS lost on spin-down/redeploy (**VERIFIED**) |
| Backups | Cron/`pg_dump` → B2 private (≤10 GB free) | Render Free Postgres backups: none — do not use it |
| Email | **Brevo Free** sender verification (optional for staging) | Works without owned domain; Resend blocked without domain |
| Monitoring | External free HTTP uptime ping on `/health` (e.g. catalog monitors) | Cold starts expected |

**Same-origin:** Serve Vite production build from Fastify static middleware behind one `onrender.com` host. Avoid Cloudflare Pages + separate API unless CORS/cookie design is reworked.

**Explicitly rejected for this stack under current constraints:** Koyeb, Oracle, Fly long-term, R2, Alwaysdata (card), Northflank (docs require payment method), Render Free Postgres as durable store, Quick Tunnel as sole stable URL.

### B. Best **$0** long-term stack — if “realistically safe”?

**Verdict: NOT safe for a real dairy farm client.**

| Risk | Detail |
|------|--------|
| Availability | Render Free **spin-down ~1 min cold start**; monthly hour/bandwidth caps can **suspend** services |
| Data durability | Free Neon/Aiven: size caps, idle power-off / scale-to-zero; free tiers **explicitly not for production** (Aiven docs) |
| Uploads | No free persistent disk on Render Free |
| Compliance / trust | Farm money + cattle + PII on sleeping hobby tiers is inappropriate |
| Commercial ToS | Alwaysdata free = personal; others discourage production |

**Acceptable $0 long-term use:** keep **staging / demo-adjacent** synthetic environments indefinitely on Architecture A — **not** live client production.

### C. Lowest-cost **reliable paid** production fallback

Unchanged from Phase 13F.0 **Option B** (preferred for a paying farm):

- Small VPS (API + Caddy same-origin) + **managed PostgreSQL** + offsite B2 dumps  
- **Estimated** ~**$25–50/mo** (mix of verified list prices and estimates — see `PHASE_13F_0_HOSTING_ASSESSMENT.md`)  
- Requires: payment method, domain (recommended), owner approvals  

Cheaper fallback: all-in-one VPS with local Postgres ~**$8–18/mo** estimated — more ops risk.

---

## 5. Environment isolation (free staging vs later paid)

| Env | Hosting | Data | URL |
|-----|---------|------|-----|
| **Development** | Local laptop | Local Postgres / existing demo DB untouched | `http://127.0.0.1` |
| **Staging (13F.1 plan)** | Render Free + Neon/Aiven Free | **Synthetic only** (`dairyfarm_staging` / new empty DB); registration gated | Stable `https://….onrender.com` |
| **Production** | Paid Option B/A after approval | Empty farm create for client; no historical import in this track | Owned domain HTTPS |

Do **not** point staging at owner demo DB. Do **not** expose Postgres publicly without TLS + credentials; prefer provider private networking when available (Render Free **cannot** receive private inbound — DB will be remote TLS URL; treat secrets accordingly).

---

## 6. Staging HTTPS plan (unblocks 13E.1 when device ready)

1. Owner creates **Render** + **Neon** accounts (no card) — confirm Pakistan signup works.  
2. Create empty Neon project/DB; apply Drizzle migrations; seed **synthetic** farm only.  
3. Deploy Fastify on Render Free with env from `deploy/env.staging.example` patterns (`DATABASE_URL`, cookie secrets, `UPLOAD_ROOT` or B2 config, registration gated).  
4. Build `web/` → copy/serve `dist` from API for same-origin.  
5. Confirm `https://<service>.onrender.com/health` and `/ready` from cellular.  
6. Rebuild signed APK: `-PapiBaseUrl=https://<service>.onrender.com/` (single stable URL).  
7. Authorize Vivo ADB → run 13E.1 E2E.  

**Cold-start note:** First request after idle may take ~1 minute (**VERIFIED** Render Free). Android E2E should warm `/health` before timing assertions.

**Postgres public exposure:** Neon/Aiven free endpoints are internet-reachable with credentials. Mitigations: strong password, TLS-required URL, rotate after tests, no production data, optional IP allowlists if the provider UI offers them (**UNVERIFIED** on free plans).

---

## 7. Backup / restore / monitoring (staging + path to prod)

| Item | Staging ($0) | Production (paid, later) |
|------|--------------|---------------------------|
| Schedule | Weekly `pg_dump` (manual or local scheduled script) | Daily dump + provider snapshots/PITR |
| Offsite | B2 **private** bucket (≤10 GB free) | B2/R2 after card approved |
| Verify | Restore into throwaway Neon branch / local DB | Quarterly drill (existing `verify-restore.ps1` pattern) |
| Uploads | Synthetic only or B2 objects | Persistent volume or object store |
| Monitor | Free uptime check → `/health` | Same + provider metrics |
| Rollback | Redeploy previous Render build (Free keeps last 2 rollbacks **VERIFIED**) | Image + DB dump restore |

---

## 8. Security, privacy, email (remaining)

| ID | Status under $0 constraints |
|----|-----------------------------|
| B-HOST | Still **BLOCKED** for **production**; staging path **READY FOR OWNER ACTIONS** |
| B-MAIL | Staging: Brevo possible; production-quality From-domain still needs a **purchased domain** (Resend) |
| B-PRIV | Still **FAIL** until privacy policy URL + deletion runbook |
| Account deletion | Unchanged — define ops/API before live client |
| Secrets | Render/Neon dashboards only; never commit; keystore untouched |
| Commercial use of free tiers | Staging/synthetic OK; live farm on free tiers = **reject** |

---

## 9. Estimated monthly cost

| Item | Cost | Confidence |
|------|------|------------|
| Render Free web service | **$0** | **VERIFIED** |
| Neon Free Postgres | **$0** | **VERIFIED** |
| B2 ≤10 GB private | **$0** | **VERIFIED** |
| Brevo Free ≤300 emails/day | **$0** | **VERIFIED** |
| Owned domain | **$0** (none) | Constraint |
| Payment card | **Not used** | Constraint |
| **Staging total** | **$0 / mo** | While within free limits |
| **Production (fallback C)** | **~$25–50 / mo** | Estimate + verified components from 13F.0 |

Overage traps (stay free): Render bandwidth / Free instance hours; Neon CU-hours & 5 GB egress; B2 >10 GB. Exceeding with **no** card typically means **suspension**, not surprise charges (**VERIFIED** for Render Free bandwidth behavior when no payment method).

---

## 10. Exact user actions required (next approved phase — not executed now)

Owner / operator must personally:

1. Approve **Phase 13F.1 → staging provision** (still $0; creates third-party accounts).  
2. Sign up: **Render**, **Neon** (or Aiven), optional **Backblaze B2**, optional **Brevo**.  
3. Confirm each signup succeeds from **Pakistan** without demanding a card.  
4. Connect GitHub/GitLab (or Docker image) to Render; set secrets.  
5. Authorize **Vivo V2109** USB debugging for 13E.1.  
6. Approve signed APK rebuild with the new `onrender.com` base URL.  
7. Later, separately approve **paid production** (domain + card + Option B/A).

**Agent / engineering (after approval):** prepare Render build commands, Dockerfile or start script, static `dist` serving, staging seed script, B2 dump script — **without** spending.

---

## 11. Remaining blockers

1. **Owner account creation** (Render + Neon) and PK eligibility confirmation  
2. **Staging deploy authorization** (still non-billable, but creates cloud resources)  
3. **ADB hardware** for 13E.1  
4. **B-PRIV** / **B-MAIL** for real production  
5. **No domain** blocks Resend-class branded email and Cloudflare named Tunnel public hostnames  
6. Free-tier **cold starts** / hour caps — acceptable for staging E2E only  

---

## 12. PASS / PARTIAL / BLOCKED

| Gate | Result |
|------|--------|
| Research complete against free-for-dev + official docs | **PASS** |
| Identify $0 no-card HTTPS staging architecture | **PASS** (Render + Neon) |
| Identify $0 stack safe for live farm production | **BLOCKED / FAIL** — use paid Option B/A |
| Pakistan eligibility proven live | **UNVERIFIED** |
| Staging deployed / 13E.1 unblocked | **BLOCKED** (awaiting approval + device) |
| **Phase 13F.1 overall** | **PARTIAL** |

---

## Stop

No accounts created. No infrastructure provisioned. No production deploy. Owner demo and signing keystore untouched.

**Await explicit approval** before any staging account creation or Render/Neon provision (Phase 13F.1 execution / 13E.1 retry).
