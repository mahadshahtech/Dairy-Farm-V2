# DairyFarm V2

Professional Android dairy farm management application — offline-first, Owner / Manager / Employee roles, secure API + PostgreSQL.

**Current milestone: Phase 2 — Offline-first sync infrastructure**

## Repository layout

```text
android/          Kotlin + Jetpack Compose + Hilt + Room + WorkManager
backend/          Node.js + TypeScript + Fastify + Drizzle + PostgreSQL
docs/             Architecture notes
```

## Prerequisites

| Tool | Notes |
|------|--------|
| JDK 17 | Android Gradle builds |
| Android SDK | platforms;android-36+ |
| Node.js 20+ | Backend |
| PostgreSQL 14+ | Local API database |

No paid cloud services required for local development.

## Backend

```powershell
cd backend
copy .env.example .env   # set JWT secrets
npm install
npm run db:migrate
npm run dev              # http://127.0.0.1:3010/health
npm test
```

### Sync API (Phase 2)

- `POST /v1/sync/push` — authenticated, allowlisted entity ops, idempotent `operationId`
- `GET /v1/sync/pull?cursor=&limit=` — farm-scoped change log cursor

Infrastructure probe entity: `sync_probe` (not a dairy business module).

Password reset in development may expose `devResetToken` when `DEV_EXPOSE_RESET_TOKEN=true`. Not production recovery.

## Android

```powershell
cd android
$env:JAVA_HOME = "C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot"
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
```

Debug API base URL defaults to `http://10.0.2.2:3010/` (emulator → host).

Override: `.\gradlew.bat assembleDebug -PapiBaseUrl=http://192.168.x.x:3010/`

### Sync Status

After login: **More → Data & Sync**

- Online/offline, pending count, needs attention, last successful sync
- Save a sync probe offline; WorkManager uploads when connected

## Phase gate

Do **not** start Phase 3 until explicitly approved.
