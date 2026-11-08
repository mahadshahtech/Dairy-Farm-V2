# Architecture decisions (locked)

Approved with Phase 0 authorization. Do not reintroduce removed systems.

## Product model

- **Original (Phase 0):** Android-only client + secure API + PostgreSQL
- **Phase 13 scope addendum (2026-11-07):** Responsive web application + installable PWA (iPhone-capable where browsers allow) using the **same** Fastify/PostgreSQL backend and RBAC. No duplicated business rules. Web is online-first; Android remains the offline-capable client. Native iOS App Store app remains out of scope.
- No Super Admin, licensing dashboard, provider provisioning, or SaaS subscription module
- Farm Owner onboarding creates the farm
- `farm_id` isolation everywhere; multi-farm switcher deferred (schema-ready)

## Q1–Q4

| Decision | Choice |
|----------|--------|
| Roles | `OWNER`, `MANAGER`, `EMPLOYEE` in V1 |
| Customer credit | Cash + credit sales, payments, outstanding, overdue alerts |
| Month close | Soft lock + Owner reopen + sync-safe closure |
| Excel import | Deferred; export columns documented |

## Stack

**Android:** Kotlin, Jetpack Compose, Material 3, Room (later), WorkManager (later), Hilt (later), Retrofit + OkHttp (later), Coroutines/Flow, Keystore storage (later), FCM (later)

**Backend:** Node.js, TypeScript, Fastify, Zod, PostgreSQL, Drizzle, versioned REST, OpenAPI (expand in later phases)

**Not used:** Supabase Auth, Firebase database, unnecessary microservices

## Financial rules (later phases)

- Exact decimal arithmetic (`numeric` / `BigDecimal`)
- Accrual sales revenue for P&L; collections reported separately
- Never auto-sum conflicting financial or production rows during sync
