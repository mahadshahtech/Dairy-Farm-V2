# Phase 9 Completion Report — Team, Invitations & Permissions

**Project:** DairyFarm V2  
**Phase:** 9 (farm team management, invitations, RBAC, audit, revocation)  
**Report date:** 2026-10-23  
**Versions:** backend `0.10.0`, Android `0.10.0-phase9`

---

## 1. Files created/modified

### Backend

| Path | Role |
|------|------|
| `backend/drizzle/0008_team_invitations_audit.sql` | Migration: `farm_invitations`, `farm_audit_events`, `invitation_status` enum |
| `backend/drizzle/meta/_journal.json` | Journal entry for `0008_team_invitations_audit` |
| `backend/src/db/schema/team.ts` | Drizzle schema for invitations and audit events |
| `backend/src/db/schema/index.ts` | Re-exports `team` schema |
| `backend/src/routes/team.ts` | REST: members, invitations, accept, permissions, audit |
| `backend/src/app.ts` | Registers `registerTeamRoutes` |
| `backend/src/services/team-service.ts` | Invite/accept, membership admin, token hashing, audit writes |
| `backend/src/services/audit-service.ts` | Append/list audit events; payload sanitization |
| `backend/src/services/permissions.ts` | `assertCanManageTeam`, `assertCanAdministerTarget` |
| `backend/src/services/auth-service.ts` | `getMe` requires ACTIVE membership; `issueSessionForMembership` (post-accept) |
| `backend/src/services/membership-guard.ts` | `requireActiveMembership` (used by team, sync, audit) |
| `backend/tests/phase9-team.test.ts` | Vitest: invitations, RBAC, suspend, farm isolation |
| `backend/package.json` | Version `0.10.0` |

### Android

| Path | Role |
|------|------|
| `android/app/src/main/java/com/dairyfarm/app/data/sync/TeamApi.kt` | Retrofit bindings for `/v1/team/*` and `/v1/invitations/accept` |
| `android/app/src/main/java/com/dairyfarm/app/data/sync/TeamRepository.kt` | Team API + session bind on accept; `canManageTeam()` |
| `android/app/src/main/java/com/dairyfarm/app/ui/team/TeamNav.kt` | Team navigation graph |
| `android/app/src/main/java/com/dairyfarm/app/ui/team/TeamScreens.kt` | Overview, invite, invitations, member detail, permissions, audit, accept |
| `android/app/src/main/java/com/dairyfarm/app/ui/shell/DairyFarmAppShell.kt` | More → **Team & Permissions** (`team_hub`) |
| `android/app/src/main/java/com/dairyfarm/app/ui/RootNav.kt` | `accept_invite` route; deep-link bootstrap |
| `android/app/src/main/java/com/dairyfarm/app/MainActivity.kt` | Parses `dairyfarm://invite/accept?token=…` |
| `android/app/src/main/AndroidManifest.xml` | VIEW intent filter for invite deep link |
| `android/app/src/main/java/com/dairyfarm/app/data/auth/AuthRepository.kt` | `establishSessionFromServer`; 401 → refresh or clear session |
| `android/app/src/main/java/com/dairyfarm/app/data/sync/SyncEngine.kt` | 401 handling; rejected ops → `NEEDS_ATTENTION` |
| `android/app/src/main/java/com/dairyfarm/app/di/AppModule.kt` | `provideTeamApi` |
| `android/app/build.gradle.kts` | `versionName = "0.10.0-phase9"` |

---

## 2. Database migrations

- **`backend/drizzle/0008_team_invitations_audit.sql`** applied via project migrate workflow.
- **`farm_invitations`:** email and/or phone, role, permissions JSON, **hashed** `token_hash` (raw token never stored), status, 7-day `expires_at`, accept/cancel metadata; partial unique indexes on pending email/phone per farm.
- **`farm_audit_events`:** append-only farm-scoped audit log (`action`, `entity_type`, `entity_id`, optional `before`/`after`, `request_id`).
- **`invitation_status` enum:** `PENDING`, `ACCEPTED`, `EXPIRED`, `CANCELLED`, `REVOKED`.

---

## 3. Team and invitation APIs

Authenticated team routes require bearer JWT and **`requireActiveMembership`** unless noted.

| Method | Path | Purpose |
|--------|------|---------|
| GET | `/v1/team/members` | List farm members |
| GET | `/v1/team/members/:membershipId` | Member detail |
| GET | `/v1/team/invitations` | List invitations |
| POST | `/v1/team/invitations` | Create invite (body: `email` and/or `phone`, `role` `MANAGER`\|`EMPLOYEE`, optional `permissions`) |
| POST | `/v1/team/invitations/:invitationId/cancel` | Cancel pending invite |
| POST | `/v1/team/invitations/:invitationId/resend` | Rotate token, extend expiry |
| PATCH | `/v1/team/members/:membershipId/role` | Change role (`MANAGER` \| `EMPLOYEE`) |
| PATCH | `/v1/team/members/:membershipId/permissions` | Update permission flags |
| PATCH | `/v1/team/members/:membershipId/status` | `ACTIVE` \| `DISABLED` (suspend/reactivate) |
| DELETE | `/v1/team/members/:membershipId` | Remove member (disables membership) |
| GET | `/v1/team/permission-templates` | Default permission maps for roles |
| GET | `/v1/team/audit` | Audit history (`fromDate`, `toDate`, `limit`) |
| POST | `/v1/invitations/accept` | **Public** accept (optional bearer if existing user); body `token`, optional `fullName`/`password`; returns `{ accepted, session }` |

**Invitation behavior:** invite by **email or phone**; **single-use** token (reuse rejected); **7-day** TTL; **cancel/resend**; **`farm_memberships` row created only on successful accept**. Dev/non-production responses may include `invitationToken` and `invitationLink` (`dairyfarm://invite/accept?token=…`) when `NODE_ENV !== "production"` or `DEV_EXPOSE_RESET_TOKEN`; **no production email/SMS provider** (out-of-band share only).

---

## 4. Permission model

- **Roles:** `OWNER`, `MANAGER`, `EMPLOYEE` (invite targets are `MANAGER` or `EMPLOYEE` only).
- **`assertCanManageTeam`:** Owner always; Manager only with `teamManage`; Employee never.
- **`assertCanAdministerTarget`:** Managers with `teamManage` may administer **EMPLOYEE** memberships only; cannot invite/promote **MANAGER** or manage **OWNER**.
- **Permission grants:** Non-owners cannot assign **`teamManage`** or **`settingsFarm`** (`clampPermissionsForActor`); Employees never receive those flags.
- **Owner:** implicit full access (server bypass); Owner permission JSON is not editable.
- **Last active Owner:** protected — cannot remove/suspend the farm’s last active Owner (`last_owner`); self-remove/self-suspend blocked.

---

## 5. Android screens

- **Entry:** More tab → **Team & Permissions** (visible when role is `OWNER` or `teamManage` is true).
- **Screens** (`TeamNav.kt`): team overview, invite member, pending invitations, member detail, permission editor, team audit log.
- **Accept flow:** `AcceptInviteScreen` via route `accept_invite` or deep link **`dairyfarm://invite/accept?token=…`** (`MainActivity` + manifest intent filter).
- **API parity:** `TeamApi` mirrors backend paths above; accept stores server session via `AuthRepository.establishSessionFromServer`.

---

## 6. Offline revocation behavior

- **Access JWT TTL:** suspended/disabled members may keep using the access token until expiry; **refresh tokens are revoked** on suspend, remove, and permission change.
- **Server re-check:** `requireActiveMembership` and `getMe` require **`ACTIVE`** membership; **`POST /v1/sync/push`** uses the same guard → **401** when disabled.
- **Android:** On **401**, `AuthRepository` / `SyncEngine` attempt refresh; if refresh fails (revoked), **local session is cleared** (and farm DB wiped on failed refresh path).
- **Queued sync:** Operations pushed while revoked are **rejected server-side**; client marks them **`NEEDS_ATTENTION`** in the outbox (existing sync rejection behavior — items remain for operator review).

---

## 7. Audit history

- **Storage:** `farm_audit_events` via `AuditService.append`.
- **Read API:** `GET /v1/team/audit` (requires `teamManage` or Owner).
- **Recorded actions (team flows):** e.g. `invitation.created`, `invitation.cancelled`, `invitation.resent`, `invitation.accepted`, `membership.role_changed`, `membership.permissions_changed`, `membership.suspended`, `membership.reactivated`, `membership.removed`.
- **Sanitization:** audit `before`/`after` omit secrets (`password`, tokens, `tokenHash`, etc.).

---

## 8. Security tests

Covered in **`backend/tests/phase9-team.test.ts`** (and related auth/sync suites):

- Single-use invitation token; duplicate pending invite → **409**.
- Manager without `teamManage` cannot invite (**403**); with `teamManage` still cannot invite **MANAGER** (**403**).
- Last Owner cannot be removed; self-remove blocked.
- Suspend member → **`GET /v1/me`** and **`POST /v1/sync/push`** return **401** with unchanged access token.
- Cross-farm isolation on **`GET /v1/team/members`**.
- Token stored as **hash only**; raw token returned only in dev exposure mode.
- Audit listing requires team-management permission.

---

## 9. Backend test results

| Check | Result |
|-------|--------|
| Backend Vitest (all suites) | **50/50 passed**, including `backend/tests/phase9-team.test.ts` (4 cases) |
| Backend `tsc` (`npm run build`) | **Passed** |
| Database migrate | **Applied** (includes `0008_team_invitations_audit`) |

---

## 10. Android APK build result

| Check | Result |
|-------|--------|
| `:app:testDebugUnitTest` | **BUILD SUCCESSFUL** |
| `:app:assembleDebug` | **BUILD SUCCESSFUL** (`versionName` `0.10.0-phase9`) |

- Artifact: `android/app/build/outputs/apk/debug/app-debug.apk` (built 2026-10-23).
- Cold builds may need elevated Gradle heap (`GRADLE_OPTS=-Xmx4096m`) to avoid KSP OOM.

---

## 11. Known limitations

- **No production email/SMS** for invitations; operators must share links/tokens out-of-band.
- **No Super Admin / multi-tenant SaaS** console — single-farm RBAC only.
- **Access JWT window** after suspend until expiry (mitigated by refresh revocation and `/v1/me`/sync rejection).
- **Device E2E** for deep-link accept and team UI not claimed in this report.
- **`backend/drizzle/meta/0008_snapshot.json`** not present (journal + SQL migration only).

---

## 12. Readiness for Phase 10

**Phase 9 is complete** for server-side team/invitation/audit flows, RBAC enforcement, membership revocation, Android Team & Permissions UI, invite deep link, and automated backend verification above.

**Do not start Phase 10** without explicit approval.

---

*End of Phase 9 completion report.*
