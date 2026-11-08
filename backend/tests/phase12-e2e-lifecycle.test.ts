/**
 * Executable end-to-end lifecycle against real Postgres (no mocks).
 * Covers register → commerce → cattle → invite/RBAC → month close → closed write reject.
 */
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { AppContext } from "../src/app.js";
import { createTestApp, uniqueSuffix } from "./helpers.js";
import { money2 } from "../src/lib/money.js";
import { monthRange, shiftYearMonth } from "../src/lib/farm-dates.js";
import { stableExpenseCategoryId } from "../src/lib/stable-uuid.js";

type Session = {
  accessToken: string;
  farm: { id: string };
  membership: { id: string; role: string };
  user: { id: string };
};

async function push(
  ctx: AppContext,
  token: string,
  operations: Array<Record<string, unknown>>,
  deviceId?: string,
) {
  const headers: Record<string, string> = {
    authorization: `Bearer ${token}`,
  };
  if (deviceId) {
    headers["x-device-id"] = deviceId;
    headers["x-device-label"] = "e2e-device";
  }
  return ctx.app.inject({
    method: "POST",
    url: "/v1/sync/push",
    headers,
    payload: { operations },
  });
}

describe("Phase 12 end-to-end lifecycle", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp({ DEV_EXPOSE_RESET_TOKEN: "true" });
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  it(
    "runs farm lifecycle: sales, payments, cattle, invite RBAC, month close",
    async () => {
    const suffix = uniqueSuffix();
    const register = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/register-farm",
      payload: {
        farmName: `E2E Farm ${suffix}`,
        ownerFullName: "E2E Owner",
        email: `e2e_owner_${suffix}@example.com`,
        password: "SecurePass1",
      },
    });
    expect(register.statusCode).toBe(201);
    const owner = register.json() as Session;
    expect(owner.membership.role).toBe("OWNER");
    const deviceId = `device-owner-${owner.farm.id.slice(0, 8)}`;
    const ym = shiftYearMonth(new Date().toISOString().slice(0, 7), -1);
    const saleDate = monthRange(ym).fromDate;

    const customerId = crypto.randomUUID();
    const saleId = crypto.randomUUID();
    const paymentId = crypto.randomUUID();
    const cattleId = crypto.randomUUID();
    const categoryId = stableExpenseCategoryId(owner.farm.id, "feed_fodder");

    let res = await push(
      ctx,
      owner.accessToken,
      [
        {
          operationId: crypto.randomUUID(),
          entityType: "customer",
          op: "upsert",
          entityId: customerId,
          expectedVersion: 0,
          payload: {
            name: "E2E Customer",
            status: "ACTIVE",
            defaultMilkRate: "100.00",
          },
        },
      ],
      deviceId,
    );
    expect(res.statusCode).toBe(200);
    expect(res.json().results[0].status).toBe("applied");

    res = await push(ctx, owner.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "upsert",
        entityId: saleId,
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate,
          litres: "10.000",
          rate: "100.00",
          saleType: "CREDIT",
        },
      },
    ]);
    expect(res.json().results[0].status).toBe("applied");

    res = await push(ctx, owner.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "customer_payment",
        op: "upsert",
        entityId: paymentId,
        expectedVersion: 0,
        payload: {
          customerId,
          amount: "40.00",
          paidOn: saleDate,
          method: "CASH",
        },
      },
    ]);
    expect(res.json().results[0].status).toBe("applied");

    // Seed categories then assert finance reconciliation for the closed month window
    await ctx.app.inject({
      method: "GET",
      url: "/v1/expense-categories",
      headers: { authorization: `Bearer ${owner.accessToken}` },
    });

    const pnl = await ctx.app.inject({
      method: "GET",
      url: `/v1/finance/pnl?yearMonth=${ym}`,
      headers: { authorization: `Bearer ${owner.accessToken}` },
    });
    expect(pnl.statusCode).toBe(200);
    expect(pnl.json().billedRevenue).toBe(money2("1000.00"));
    expect(pnl.json().paymentsCollected).toBe(money2("40.00"));
    expect(pnl.json().outstandingReceivables).toBe(money2("960.00"));

    res = await push(ctx, owner.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "expense",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          categoryId,
          expenseDate: saleDate,
          description: "Feed bags",
          quantity: "1",
          rate: "500",
          unit: "bag",
        },
      },
    ]);
    expect(res.json().results[0].status).toBe("applied");

    res = await push(ctx, owner.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "cattle",
        op: "upsert",
        entityId: cattleId,
        expectedVersion: 0,
        payload: {
          tag: `E2E-${suffix.slice(-4)}`,
          name: "Daisy",
          animalType: "COW",
          gender: "FEMALE",
          status: "ACTIVE",
          lactationStatus: "LACTATING",
        },
      },
    ]);
    expect(res.json().results[0].status).toBe("applied");

    for (const session of ["MORNING", "AFTERNOON", "EVENING"] as const) {
      res = await push(ctx, owner.accessToken, [
        {
          operationId: crypto.randomUUID(),
          entityType: "milk_production",
          op: "upsert",
          entityId: crypto.randomUUID(),
          expectedVersion: 0,
          payload: {
            cattleId,
            productionDate: saleDate,
            session,
            litres: "5.000",
          },
        },
      ]);
      expect(res.json().results[0].status).toBe("applied");
    }

    const invite = await ctx.app.inject({
      method: "POST",
      url: "/v1/team/invitations",
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: { email: `e2e_emp_${suffix}@example.com`, role: "EMPLOYEE" },
    });
    expect(invite.statusCode).toBe(201);
    const accept = await ctx.app.inject({
      method: "POST",
      url: "/v1/invitations/accept",
      payload: {
        token: invite.json().invitationToken,
        fullName: "E2E Employee",
        password: "SecurePass1",
      },
    });
    expect(accept.statusCode).toBe(200);
    const empToken = accept.json().session.accessToken as string;

    const forbiddenFinance = await ctx.app.inject({
      method: "GET",
      url: "/v1/finance/summary",
      headers: { authorization: `Bearer ${empToken}` },
    });
    expect(forbiddenFinance.statusCode).toBe(403);

    const ack = await ctx.app.inject({
      method: "POST",
      url: "/v1/month-closing/device-ack",
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: {
        deviceId,
        yearMonth: ym,
        pendingOpsCount: 0,
        unresolvedConflicts: 0,
        label: "e2e-device",
      },
    });
    expect(ack.statusCode).toBe(200);

    const close = await ctx.app.inject({
      method: "POST",
      url: `/v1/month-closing/months/${ym}/close`,
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: {},
    });
    expect(close.statusCode).toBe(201);
    expect(close.json().snapshot.snapshotVersion).toBe(1);

    const closedWrite = await push(ctx, owner.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate,
          litres: "1.000",
          rate: "100.00",
          saleType: "CREDIT",
        },
      },
    ]);
    expect(closedWrite.json().results[0].status).toBe("rejected");
    expect(closedWrite.json().results[0].code).toBe("period_closed");

    const reopen = await ctx.app.inject({
      method: "POST",
      url: `/v1/month-closing/months/${ym}/reopen`,
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: { reason: "E2E correction after closed-period reject" },
    });
    expect(reopen.statusCode).toBe(200);

    await ctx.app.inject({
      method: "POST",
      url: "/v1/month-closing/device-ack",
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: { deviceId, yearMonth: ym, pendingOpsCount: 0 },
    });

    const reclose = await ctx.app.inject({
      method: "POST",
      url: `/v1/month-closing/months/${ym}/close`,
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: {},
    });
    expect(reclose.statusCode).toBe(201);
    expect(reclose.json().snapshot.snapshotVersion).toBe(2);

    const snaps = await ctx.app.inject({
      method: "GET",
      url: `/v1/month-closing/months/${ym}/snapshots`,
      headers: { authorization: `Bearer ${owner.accessToken}` },
    });
    expect(snaps.json().snapshots).toHaveLength(2);
  },
    30_000,
  );
});
