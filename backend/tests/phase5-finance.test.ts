import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { AppContext } from "../src/app.js";
import { farmMemberships } from "../src/db/schema/index.js";
import { defaultEmployeePermissions } from "../src/db/schema/memberships.js";
import { eq } from "drizzle-orm";
import { stableExpenseCategoryId } from "../src/lib/stable-uuid.js";
import { createTestApp, uniqueSuffix } from "./helpers.js";

type Session = {
  accessToken: string;
  farm: { id: string };
  membership: { id: string };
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

async function push(ctx: AppContext, token: string, operations: unknown[]) {
  return ctx.app.inject({
    method: "POST",
    url: "/v1/sync/push",
    headers: { authorization: `Bearer ${token}` },
    payload: { operations },
  });
}

describe("Phase 5 finance + category identity", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp();
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  it("uses stable category IDs offline-compatible with server seed", async () => {
    const session = await registerOwner(ctx, "p5_cat");
    const expected = stableExpenseCategoryId(session.farm.id, "feed_fodder");
    const cats = await ctx.app.inject({
      method: "GET",
      url: "/v1/expense-categories",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    const feed = cats.json().categories.find(
      (c: { name: string }) => c.name === "Feed & Fodder",
    );
    expect(feed.id).toBe(expected);

    // Second ensure does not duplicate
    const again = await ctx.app.inject({
      method: "GET",
      url: "/v1/expense-categories",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    const feeds = again
      .json()
      .categories.filter((c: { name: string }) => c.name === "Feed & Fodder");
    expect(feeds).toHaveLength(1);
  });

  it("computes P&L, receivables, cost/L, and excludes voids", async () => {
    const session = await registerOwner(ctx, "p5_pnl");
    const customerId = crypto.randomUUID();
    const saleId = crypto.randomUUID();
    const voidSaleId = crypto.randomUUID();
    const categoryId = stableExpenseCategoryId(session.farm.id, "feed_fodder");

    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "customer",
        op: "upsert",
        entityId: customerId,
        expectedVersion: 0,
        payload: { name: "Buyer", status: "ACTIVE" },
      },
    ]);

    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "upsert",
        entityId: saleId,
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate: "2026-10-10",
          litres: "10",
          rate: "100",
          saleType: "CREDIT",
        },
      },
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "upsert",
        entityId: voidSaleId,
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate: "2026-10-10",
          litres: "5",
          rate: "100",
          saleType: "CREDIT",
        },
      },
    ]);
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "delete",
        entityId: voidSaleId,
        expectedVersion: 1,
      },
    ]);

    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "customer_payment",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          customerId,
          paidOn: "2026-10-11",
          amount: "400.00",
          method: "CASH",
        },
      },
    ]);

    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "expense",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          categoryId,
          expenseDate: "2026-10-12",
          description: "Feed",
          quantity: "2",
          unit: "bag",
          rate: "150",
        },
      },
    ]);

    const pnl = await ctx.app.inject({
      method: "GET",
      url: "/v1/finance/pnl?yearMonth=2026-10",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(pnl.statusCode).toBe(200);
    const body = pnl.json();
    expect(body.billedRevenue).toBe("1000.00");
    expect(body.litresSold).toBe("10.000");
    expect(body.paymentsCollected).toBe("400.00");
    expect(body.operatingExpenses).toBe("300.00");
    expect(body.operatingProfit).toBe("700.00");
    expect(body.outstandingReceivables).toBe("600.00");
    expect(body.costPerLitreSold).toBe("30.00");
    expect(body.profitMarginPercent).toBe("70.00");
    expect(body.netCashMovementEstimate).toBe("100.00");

    const zeroL = await ctx.app.inject({
      method: "GET",
      url: "/v1/finance/summary?fromDate=2026-01-01&toDate=2026-01-31",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(zeroL.json().costPerLitreSold).toBeNull();
    expect(zeroL.json().profitMarginPercent).toBeNull();
  });

  it("enforces financeView and farm isolation", async () => {
    const a = await registerOwner(ctx, "p5_iso_a");
    const b = await registerOwner(ctx, "p5_iso_b");

    await ctx.db
      .update(farmMemberships)
      .set({
        role: "EMPLOYEE",
        permissions: {
          ...defaultEmployeePermissions(),
          financeView: false,
        },
      })
      .where(eq(farmMemberships.id, a.membership.id));

    const denied = await ctx.app.inject({
      method: "GET",
      url: "/v1/finance/summary",
      headers: { authorization: `Bearer ${a.accessToken}` },
    });
    expect(denied.statusCode).toBe(403);

    const other = await ctx.app.inject({
      method: "GET",
      url: "/v1/finance/trends?months=3",
      headers: { authorization: `Bearer ${b.accessToken}` },
    });
    expect(other.statusCode).toBe(200);
    expect(other.json().points).toHaveLength(3);
  });
});
