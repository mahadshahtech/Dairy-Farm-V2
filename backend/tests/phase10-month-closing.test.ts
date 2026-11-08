import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { AppContext } from "../src/app.js";
import { createTestApp, uniqueSuffix } from "./helpers.js";
import { money2 } from "../src/lib/money.js";
import { monthRange, shiftYearMonth } from "../src/lib/farm-dates.js";

type Session = {
  accessToken: string;
  farm: { id: string };
  membership: { id: string; role: string };
  user: { id: string };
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

async function seedCustomer(ctx: AppContext, session: Session) {
  const customerId = crypto.randomUUID();
  const push = await ctx.app.inject({
    method: "POST",
    url: "/v1/sync/push",
    headers: {
      authorization: `Bearer ${session.accessToken}`,
      "x-device-id": `device-owner-${session.farm.id.slice(0, 8)}`,
      "x-device-label": "Owner phone",
    },
    payload: {
      operations: [
        {
          operationId: crypto.randomUUID(),
          entityType: "customer",
          op: "upsert",
          entityId: customerId,
          expectedVersion: 0,
          payload: {
            name: "Close Test Customer",
            status: "ACTIVE",
            defaultMilkRate: "100.00",
          },
        },
      ],
    },
  });
  expect(push.statusCode).toBe(200);
  expect(push.json().results[0].status).toBe("applied");
  return customerId;
}

async function pushSale(
  ctx: AppContext,
  session: Session,
  customerId: string,
  saleDate: string,
  litres = "10.000",
  rate = "100.00",
) {
  const saleId = crypto.randomUUID();
  const push = await ctx.app.inject({
    method: "POST",
    url: "/v1/sync/push",
    headers: { authorization: `Bearer ${session.accessToken}` },
    payload: {
      operations: [
        {
          operationId: crypto.randomUUID(),
          entityType: "milk_sale",
          op: "upsert",
          entityId: saleId,
          expectedVersion: 0,
          payload: {
            customerId,
            saleDate,
            litres,
            rate,
            saleType: "CREDIT",
          },
        },
      ],
    },
  });
  return { push, saleId };
}

describe("Phase 10 month closing", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp();
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  it("closes with snapshot, rejects closed writes, reopens and recloses immutably", async () => {
    const owner = await registerOwner(ctx, "p10_close");
    const customerId = await seedCustomer(ctx, owner);
    const ym = shiftYearMonth(new Date().toISOString().slice(0, 7), -1);
    const range = monthRange(ym);
    const saleDate = range.fromDate;

    const seeded = await pushSale(ctx, owner, customerId, saleDate, "12.500", "80.00");
    expect(seeded.push.statusCode).toBe(200);
    expect(seeded.push.json().results[0].status).toBe("applied");

    const deviceId = `device-owner-${owner.farm.id.slice(0, 8)}`;
    const ack = await ctx.app.inject({
      method: "POST",
      url: "/v1/month-closing/device-ack",
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: {
        deviceId,
        yearMonth: ym,
        pendingOpsCount: 0,
        unresolvedConflicts: 0,
        label: "Owner phone",
      },
    });
    expect(ack.statusCode).toBe(200);
    expect(ack.json().ready).toBe(true);

    const preview = await ctx.app.inject({
      method: "GET",
      url: `/v1/month-closing/months/${ym}/preview`,
      headers: { authorization: `Bearer ${owner.accessToken}` },
    });
    expect(preview.statusCode).toBe(200);
    expect(preview.json().totals.billedRevenue).toBe(money2("1000.00"));
    expect(preview.json().canCloseWithoutOverride).toBe(true);

    const close = await ctx.app.inject({
      method: "POST",
      url: `/v1/month-closing/months/${ym}/close`,
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: {},
    });
    expect(close.statusCode).toBe(201);
    expect(close.json().snapshot.snapshotVersion).toBe(1);
    expect(close.json().snapshot.billedRevenue).toBe("1000.00");
    expect(close.json().snapshot.litresSold).toBe("12.500");

    const blocked = await pushSale(
      ctx,
      owner,
      customerId,
      saleDate,
      "1.000",
      "50.00",
    );
    expect(blocked.push.statusCode).toBe(200);
    expect(blocked.push.json().results[0].status).toBe("rejected");
    expect(blocked.push.json().results[0].code).toBe("period_closed");

    const reopen = await ctx.app.inject({
      method: "POST",
      url: `/v1/month-closing/months/${ym}/reopen`,
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: { reason: "Correct missed credit sale" },
    });
    expect(reopen.statusCode).toBe(200);
    expect(reopen.json().status).toBe("OPEN");

    const extra = await pushSale(
      ctx,
      owner,
      customerId,
      saleDate,
      "2.000",
      "100.00",
    );
    expect(extra.push.json().results[0].status).toBe("applied");

    const ack2 = await ctx.app.inject({
      method: "POST",
      url: "/v1/month-closing/device-ack",
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: { deviceId, yearMonth: ym, pendingOpsCount: 0 },
    });
    expect(ack2.statusCode).toBe(200);

    const reclose = await ctx.app.inject({
      method: "POST",
      url: `/v1/month-closing/months/${ym}/close`,
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: {},
    });
    expect(reclose.statusCode).toBe(201);
    expect(reclose.json().snapshot.snapshotVersion).toBe(2);
    expect(reclose.json().snapshot.billedRevenue).toBe("1200.00");
    expect(reclose.json().snapshot.reconciliation.previousSnapshotVersion).toBe(
      1,
    );

    const snaps = await ctx.app.inject({
      method: "GET",
      url: `/v1/month-closing/months/${ym}/snapshots`,
      headers: { authorization: `Bearer ${owner.accessToken}` },
    });
    expect(snaps.statusCode).toBe(200);
    expect(snaps.json().snapshots).toHaveLength(2);
    expect(snaps.json().snapshots[0].billedRevenue).toBe("1000.00");
    expect(snaps.json().snapshots[1].billedRevenue).toBe("1200.00");
  });

  it("enforces Owner-only close and blocks managers; requires ack override", async () => {
    const owner = await registerOwner(ctx, "p10_rbac");
    const ym = shiftYearMonth(new Date().toISOString().slice(0, 7), -2);

    const inviteEmail = `mgr_${uniqueSuffix()}@example.com`;
    const invite = await ctx.app.inject({
      method: "POST",
      url: "/v1/team/invitations",
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: { email: inviteEmail, role: "MANAGER" },
    });
    expect(invite.statusCode).toBe(201);
    const token = invite.json().invitationToken as string;
    const accept = await ctx.app.inject({
      method: "POST",
      url: "/v1/invitations/accept",
      payload: {
        token,
        fullName: "Month Mgr",
        password: "SecurePass1",
      },
    });
    expect(accept.statusCode).toBe(200);
    const mgrToken = accept.json().session.accessToken as string;

    const forbiddenClose = await ctx.app.inject({
      method: "POST",
      url: `/v1/month-closing/months/${ym}/close`,
      headers: { authorization: `Bearer ${mgrToken}` },
      payload: {},
    });
    expect(forbiddenClose.statusCode).toBe(403);

    // Heartbeat a device without ack → close blocked unless override
    await ctx.app.inject({
      method: "POST",
      url: "/v1/sync/push",
      headers: {
        authorization: `Bearer ${owner.accessToken}`,
        "x-device-id": `pending-device-${uniqueSuffix()}`,
        "x-device-label": "Stale tablet",
      },
      payload: {
        operations: [
          {
            operationId: crypto.randomUUID(),
            entityType: "sync_probe",
            op: "upsert",
            entityId: crypto.randomUUID(),
            payload: { title: "heartbeat" },
          },
        ],
      },
    });

    const blocked = await ctx.app.inject({
      method: "POST",
      url: `/v1/month-closing/months/${ym}/close`,
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: {},
    });
    expect(blocked.statusCode).toBe(409);

    const override = await ctx.app.inject({
      method: "POST",
      url: `/v1/month-closing/months/${ym}/close`,
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: {
        overrideMissingAcks: true,
        overrideReason: "Tablet offline permanently; Owner accepts risk",
      },
    });
    expect(override.statusCode).toBe(201);
    expect(override.json().snapshot.closureMode).toBe("MANUAL");
  });

  it("isolates month closing across farms and suspended members cannot sync", async () => {
    const a = await registerOwner(ctx, "p10_farm_a");
    const b = await registerOwner(ctx, "p10_farm_b");
    const ym = shiftYearMonth(new Date().toISOString().slice(0, 7), -1);

    await ctx.app.inject({
      method: "POST",
      url: `/v1/month-closing/months/${ym}/close`,
      headers: { authorization: `Bearer ${a.accessToken}` },
      payload: {
        overrideMissingAcks: true,
        overrideReason: "No other devices registered for farm A",
      },
    });

    const bDetail = await ctx.app.inject({
      method: "GET",
      url: `/v1/month-closing/months/${ym}`,
      headers: { authorization: `Bearer ${b.accessToken}` },
    });
    expect(bDetail.statusCode).toBe(200);
    expect(bDetail.json().status).toBe("OPEN");

    // Suspend regression: disable a membership and ensure /v1/me fails
    const inviteEmail = `sus_${uniqueSuffix()}@example.com`;
    const invite = await ctx.app.inject({
      method: "POST",
      url: "/v1/team/invitations",
      headers: { authorization: `Bearer ${a.accessToken}` },
      payload: { email: inviteEmail, role: "EMPLOYEE" },
    });
    const accept = await ctx.app.inject({
      method: "POST",
      url: "/v1/invitations/accept",
      payload: {
        token: invite.json().invitationToken,
        fullName: "Soon Suspended",
        password: "SecurePass1",
      },
    });
    const empSession = accept.json().session as Session;
    const members = await ctx.app.inject({
      method: "GET",
      url: "/v1/team/members",
      headers: { authorization: `Bearer ${a.accessToken}` },
    });
    const emp = (
      members.json().members as Array<{ membershipId: string; email: string | null }>
    ).find((m) => m.email === inviteEmail)!;

    await ctx.app.inject({
      method: "PATCH",
      url: `/v1/team/members/${emp.membershipId}/status`,
      headers: { authorization: `Bearer ${a.accessToken}` },
      payload: { status: "DISABLED" },
    });

    const me = await ctx.app.inject({
      method: "GET",
      url: "/v1/me",
      headers: { authorization: `Bearer ${empSession.accessToken}` },
    });
    expect(me.statusCode).toBe(401);

    const sync = await ctx.app.inject({
      method: "POST",
      url: "/v1/sync/push",
      headers: { authorization: `Bearer ${empSession.accessToken}` },
      payload: {
        operations: [
          {
            operationId: crypto.randomUUID(),
            entityType: "sync_probe",
            op: "upsert",
            entityId: crypto.randomUUID(),
            payload: { title: "should fail" },
          },
        ],
      },
    });
    expect(sync.statusCode).toBe(401);
  });
});
