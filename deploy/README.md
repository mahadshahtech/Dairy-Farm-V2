# DairyFarm deploy templates (Phase 13F.0)

**Status:** preparation only — **do not provision or purchase** until the owner approves Phase 13F cutover.

These files are examples for:

- Production VPS + Caddy TLS + systemd API  
- Staging sibling environment  
- Environment variable checklists  

See `docs/PHASE_13F_0_HOSTING_ASSESSMENT.md` for architecture, costs, and required approvals.

| File | Purpose |
|------|---------|
| `env.production.example` | Production API env keys (no secrets) |
| `env.staging.example` | Staging API env keys (no secrets) |
| `../render.yaml` | Render Free Blueprint (Docker web; Neon DB via dashboard secrets) |
| `../Dockerfile` | Same-origin API + `web/dist` image for free staging |
| `../backend/scripts/seed-staging-13f2.mjs` | Neon migrate + synthetic farm seed (local; needs `DATABASE_URL`) |
| `Caddyfile.example` | Same-origin web + API TLS reverse proxy |
| `dairyfarm-api.service.example` | systemd unit sketch |

Copy to the server as `/etc/...` or `/opt/dairyfarm/...` **only after purchase approval**. Never commit real `.env` files.
