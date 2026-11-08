import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { AppContext } from "../src/app.js";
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

describe("Phase 11E daily finance", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp();
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  async function seedDay(session: Session, date: string) {
    await ctx.app.inject({
      method: "GET",
      url: "/v1/expense-categories",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    const customerId = crypto.randomUUID();
    const categoryId = stableExpenseCategoryId(session.farm.id, "feed_fodder");

    const cust = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "customer",
        op: "upsert",
        entityId: customerId,
        expectedVersion: 0,
        payload: { name: "Daily Buyer", status: "ACTIVE" },
      },
    ]);
    expect(cust.statusCode).toBe(200);

    const ops = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate: date,
          litres: "10",
          rate: "100",
          saleType: "CREDIT",
        },
      },
      {
        operationId: crypto.randomUUID(),
        entityType: "customer_payment",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          customerId,
          paidOn: date,
          amount: "400.00",
          method: "CASH",
        },
      },
      {
        operationId: crypto.randomUUID(),
        entityType: "expense",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          categoryId,
          expenseDate: date,
          description: "Feed bag",
          quantity: "1",
          unit: "bag",
          rate: "250",
        },
      },
    ]);
    expect(ops.statusCode).toBe(200);
    for (const r of ops.json().results) {
      expect(r.status, r.message ?? r.code).toBe("applied");
    }
    return { customerId };
  }

  it("daily totals match summary for the same single-day range", async () => {
    const session = await registerOwner(ctx, "p11e_match");
    const date = "2026-09-15";
    await seedDay(session, date);

    const daily = await ctx.app.inject({
      method: "GET",
      url: `/v1/finance/daily?date=${date}`,
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(daily.statusCode).toBe(200);
    const d = daily.json();
    expect(d.date).toBe(date);
    expect(d.billedRevenue).toBe("1000.00");
    expect(d.paymentsCollected).toBe("400.00");
    expect(d.operatingExpenses).toBe("250.00");
    expect(d.operatingProfit).toBe("750.00");
    expect(d.litresSold).toBe("10.000");
    expect(d.accountingNotes.length).toBeGreaterThan(0);
    expect(d.feedMedication).toBeTruthy();

    const summary = await ctx.app.inject({
      method: "GET",
      url: `/v1/finance/summary?fromDate=${date}&toDate=${date}&includePrevious=false`,
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(summary.statusCode).toBe(200);
    const s = summary.json();
    expect(s.billedRevenue).toBe(d.billedRevenue);
    expect(s.paymentsCollected).toBe(d.paymentsCollected);
    expect(s.operatingExpenses).toBe(d.operatingExpenses);
    expect(s.operatingProfit).toBe(d.operatingProfit);
    expect(s.litresSold).toBe(d.litresSold);
  });

  it("does not treat payments as revenue", async () => {
    const session = await registerOwner(ctx, "p11e_pay");
    const date = "2026-09-16";
    await seedDay(session, date);
    const daily = await ctx.app.inject({
      method: "GET",
      url: `/v1/finance/daily?date=${date}`,
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    const d = daily.json();
    expect(d.billedRevenue).toBe("1000.00");
    expect(d.paymentsCollected).toBe("400.00");
    expect(d.billedRevenue).not.toBe(d.paymentsCollected);
    expect(Number(d.operatingProfit)).toBe(
      Number(d.billedRevenue) - Number(d.operatingExpenses),
    );
  });

  it("dashboard accepts date and keeps month totals intact", async () => {
    const session = await registerOwner(ctx, "p11e_dash");
    const date = "2026-09-17";
    await seedDay(session, date);

    const dash = await ctx.app.inject({
      method: "GET",
      url: `/v1/finance/dashboard?date=${date}`,
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(dash.statusCode).toBe(200);
    const body = dash.json();
    expect(body.selectedDate).toBe(date);
    expect(body.todayBilledRevenue).toBe("1000.00");
    expect(body.day.billedRevenue).toBe("1000.00");
    expect(body.day.paymentsCollected).toBe("400.00");
    expect(body.month.period.fromDate).toBe("2026-09-01");
    expect(body.month.period.toDate).toBe("2026-09-30");
    expect(body.month.billedRevenue).toBe("1000.00");

    const monthPnl = await ctx.app.inject({
      method: "GET",
      url: "/v1/finance/pnl?yearMonth=2026-09",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(monthPnl.json().billedRevenue).toBe(body.month.billedRevenue);
  });

  it("defaults daily to farm-local today when date omitted", async () => {
    const session = await registerOwner(ctx, "p11e_def");
    const res = await ctx.app.inject({
      method: "GET",
      url: "/v1/finance/daily",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(res.statusCode).toBe(200);
    expect(res.json().date).toBe(res.json().today);
    expect(res.json().timezone).toBeTruthy();
  });

  it("enforces finance RBAC and farm isolation", async () => {
    const owner = await registerOwner(ctx, "p11e_rbac");
    const other = await registerOwner(ctx, "p11e_rbac_o");
    await seedDay(owner, "2026-09-18");

    const cross = await ctx.app.inject({
      method: "GET",
      url: "/v1/finance/daily?date=2026-09-18",
      headers: { authorization: `Bearer ${other.accessToken}` },
    });
    expect(cross.json().billedRevenue).toBe("0.00");

    // Strip financeView from a fresh employee is heavy; OWNER path already covered.
    // Employee without financeView: mutate membership like phase5.
    const { farmMemberships } = await import("../src/db/schema/index.js");
    const { defaultEmployeePermissions } = await import(
      "../src/db/schema/memberships.js"
    );
    const { eq } = await import("drizzle-orm");
    const perms = defaultEmployeePermissions();
    perms.financeView = false;
    await ctx.db
      .update(farmMemberships)
      .set({ permissions: perms, role: "EMPLOYEE" })
      .where(eq(farmMemberships.id, owner.membership.id));

    const denied = await ctx.app.inject({
      method: "GET",
      url: "/v1/finance/daily?date=2026-09-18",
      headers: { authorization: `Bearer ${owner.accessToken}` },
    });
    expect(denied.statusCode).toBe(403);
  });

  it("rejects invalid date format", async () => {
    const session = await registerOwner(ctx, "p11e_bad");
    const bad = await ctx.app.inject({
      method: "GET",
      url: "/v1/finance/daily?date=15-09-2026",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(bad.statusCode).toBeGreaterThanOrEqual(400);
  });
});
