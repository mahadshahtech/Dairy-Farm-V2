import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { AppContext } from "../src/app.js";
import { farmMemberships } from "../src/db/schema/index.js";
import { defaultEmployeePermissions } from "../src/db/schema/memberships.js";
import { eq } from "drizzle-orm";
import { createTestApp, uniqueSuffix } from "./helpers.js";

type Session = {
  accessToken: string;
  farm: { id: string };
  membership: { id: string; role: string };
  user: { id: string; email: string | null };
};

async function registerOwner(ctx: AppContext, label: string): Promise<Session> {
  const suffix = uniqueSuffix();
  const response = await ctx.app.inject({
    method: "POST",
    url: "/v1/auth/register-farm",
    payload: {
      farmName: `${label} ${suffix}`,
      ownerFullName: `${label} Owner`,
      email: `${label}_${suffix}@example.com`,
      password: "SecurePass1",
    },
  });
  expect(response.statusCode).toBe(201);
  return response.json() as Session;
}

describe("Phase 9 team / invitations / audit", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp({ DEV_EXPOSE_RESET_TOKEN: "true" });
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  it("invites new employee, rejects token reuse, accepts once", async () => {
    const owner = await registerOwner(ctx, "p9_inv");
    const email = `emp_${uniqueSuffix()}@example.com`;

    const invite = await ctx.app.inject({
      method: "POST",
      url: "/v1/team/invitations",
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: { email, role: "EMPLOYEE" },
    });
    expect(invite.statusCode).toBe(201);
    const token = invite.json().invitationToken as string;
    expect(token).toBeTruthy();

    const dup = await ctx.app.inject({
      method: "POST",
      url: "/v1/team/invitations",
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: { email, role: "EMPLOYEE" },
    });
    expect(dup.statusCode).toBe(409);

    const accept = await ctx.app.inject({
      method: "POST",
      url: "/v1/invitations/accept",
      payload: {
        token,
        fullName: "New Employee",
        password: "SecurePass1",
      },
    });
    expect(accept.statusCode).toBe(200);
    expect(accept.json().session.membership.role).toBe("EMPLOYEE");
    expect(accept.json().session.accessToken).toBeTruthy();

    const reuse = await ctx.app.inject({
      method: "POST",
      url: "/v1/invitations/accept",
      payload: { token, fullName: "X", password: "SecurePass1" },
    });
    expect(reuse.statusCode).toBeGreaterThanOrEqual(400);

    const members = await ctx.app.inject({
      method: "GET",
      url: "/v1/team/members",
      headers: { authorization: `Bearer ${owner.accessToken}` },
    });
    expect(members.statusCode).toBe(200);
    expect(
      (members.json().members as Array<{ email: string | null }>).some(
        (m) => m.email === email,
      ),
    ).toBe(true);
  });

  it("prevents privilege escalation and last-owner removal", async () => {
    const owner = await registerOwner(ctx, "p9_esc");
    const email = `mgr_${uniqueSuffix()}@example.com`;
    const invite = await ctx.app.inject({
      method: "POST",
      url: "/v1/team/invitations",
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: { email, role: "MANAGER" },
    });
    const token = invite.json().invitationToken as string;
    const accept = await ctx.app.inject({
      method: "POST",
      url: "/v1/invitations/accept",
      payload: {
        token,
        fullName: "Manager User",
        password: "SecurePass1",
      },
    });
    const managerToken = accept.json().session.accessToken as string;
    const managerMembershipId = accept.json().session.membership.id as string;

    // Manager without teamManage cannot invite
    const deniedInvite = await ctx.app.inject({
      method: "POST",
      url: "/v1/team/invitations",
      headers: { authorization: `Bearer ${managerToken}` },
      payload: {
        email: `x_${uniqueSuffix()}@example.com`,
        role: "EMPLOYEE",
      },
    });
    expect(deniedInvite.statusCode).toBe(403);

    // Grant teamManage to manager
    const perms = {
      ...defaultEmployeePermissions(),
      customersEdit: true,
      paymentsEdit: true,
      expenseCategoriesEdit: true,
      financeView: true,
      reportsExport: true,
      teamManage: true,
    };
    const patch = await ctx.app.inject({
      method: "PATCH",
      url: `/v1/team/members/${managerMembershipId}/permissions`,
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: { permissions: perms },
    });
    expect(patch.statusCode).toBe(200);

    // Re-login manager to get fresh JWT after refresh revoke — use login
    const login = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/login",
      payload: { identifier: email, password: "SecurePass1" },
    });
    expect(login.statusCode).toBe(200);
    const mgrTok2 = login.json().accessToken as string;

    // Manager still cannot invite another manager
    const escalate = await ctx.app.inject({
      method: "POST",
      url: "/v1/team/invitations",
      headers: { authorization: `Bearer ${mgrTok2}` },
      payload: {
        email: `m2_${uniqueSuffix()}@example.com`,
        role: "MANAGER",
      },
    });
    expect(escalate.statusCode).toBe(403);

    // Cannot remove last owner
    const removeOwner = await ctx.app.inject({
      method: "DELETE",
      url: `/v1/team/members/${owner.membership.id}`,
      headers: { authorization: `Bearer ${owner.accessToken}` },
    });
    // Self-remove blocked
    expect(removeOwner.statusCode).toBeGreaterThanOrEqual(400);
  });

  it("suspends member and rejects sync with same access token", async () => {
    const owner = await registerOwner(ctx, "p9_sus");
    const email = `emp2_${uniqueSuffix()}@example.com`;
    const invite = await ctx.app.inject({
      method: "POST",
      url: "/v1/team/invitations",
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: { email, role: "EMPLOYEE" },
    });
    const accept = await ctx.app.inject({
      method: "POST",
      url: "/v1/invitations/accept",
      payload: {
        token: invite.json().invitationToken,
        fullName: "Temp Emp",
        password: "SecurePass1",
      },
    });
    const empToken = accept.json().session.accessToken as string;
    const empMembershipId = accept.json().session.membership.id as string;

    const okMe = await ctx.app.inject({
      method: "GET",
      url: "/v1/me",
      headers: { authorization: `Bearer ${empToken}` },
    });
    expect(okMe.statusCode).toBe(200);

    const suspend = await ctx.app.inject({
      method: "PATCH",
      url: `/v1/team/members/${empMembershipId}/status`,
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: { status: "DISABLED" },
    });
    expect(suspend.statusCode).toBe(200);

    const deniedMe = await ctx.app.inject({
      method: "GET",
      url: "/v1/me",
      headers: { authorization: `Bearer ${empToken}` },
    });
    expect(deniedMe.statusCode).toBe(401);

    const denied = await ctx.app.inject({
      method: "POST",
      url: "/v1/sync/push",
      headers: { authorization: `Bearer ${empToken}` },
      payload: {
        operations: [
          {
            operationId: crypto.randomUUID(),
            entityType: "sync_probe",
            op: "upsert",
            entityId: crypto.randomUUID(),
            expectedVersion: 0,
            payload: { title: "x", body: "y" },
          },
        ],
      },
    });
    expect(denied.statusCode).toBe(401);

    const audit = await ctx.app.inject({
      method: "GET",
      url: "/v1/team/audit",
      headers: { authorization: `Bearer ${owner.accessToken}` },
    });
    expect(audit.statusCode).toBe(200);
    const actions = (audit.json().events as Array<{ action: string }>).map(
      (e) => e.action,
    );
    expect(actions).toContain("membership.suspended");
    expect(actions).toContain("invitation.accepted");
  });

  it("isolates team APIs across farms", async () => {
    const a = await registerOwner(ctx, "p9_iso_a");
    const b = await registerOwner(ctx, "p9_iso_b");
    const list = await ctx.app.inject({
      method: "GET",
      url: "/v1/team/members",
      headers: { authorization: `Bearer ${b.accessToken}` },
    });
    const ids = (list.json().members as Array<{ membershipId: string }>).map(
      (m) => m.membershipId,
    );
    expect(ids).not.toContain(a.membership.id);
  });
});
