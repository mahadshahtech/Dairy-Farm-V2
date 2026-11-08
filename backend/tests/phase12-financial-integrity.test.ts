/**
 * Reproducible financial integrity fixtures (real Postgres).
 * Verifies: no double-count of voids, partial payments, cost/L denominator, period snapshots.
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

async function push(
  ctx: AppContext,
  token: string,
  operations: Array<Record<string, unknown>>,
) {
  return ctx.app.inject({
    method: "POST",
    url: "/v1/sync/push",
    headers: { authorization: `Bearer ${token}` },
    payload: { operations },
  });
}

describe("Phase 12 financial integrity", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp();
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  it("reconciles credit sale, partial payment, void exclusion, and cost per litre", async () => {
    const owner = await registerOwner(ctx, "p12_fin");
    const customerId = crypto.randomUUID();
    const liveSaleId = crypto.randomUUID();
    const voidSaleId = crypto.randomUUID();
    const ym = shiftYearMonth(new Date().toISOString().slice(0, 7), -1);
    const saleDate = monthRange(ym).fromDate;
    const categoryId = stableExpenseCategoryId(owner.farm.id, "feed_fodder");

    await push(ctx, owner.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "customer",
        op: "upsert",
        entityId: customerId,
        expectedVersion: 0,
        payload: { name: "Integrity Buyer", status: "ACTIVE" },
      },
    ]);

    await push(ctx, owner.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "upsert",
        entityId: liveSaleId,
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate,
          litres: "20.000",
          rate: "50.00",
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
          saleDate,
          litres: "5.000",
          rate: "50.00",
          saleType: "CREDIT",
        },
      },
    ]);

    // Soft-void the second sale — must not affect revenue or litresSold
    const voided = await push(ctx, owner.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "delete",
        entityId: voidSaleId,
        expectedVersion: 1,
      },
    ]);
    expect(voided.json().results[0].status).toBe("applied");

    await push(ctx, owner.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "customer_payment",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          customerId,
          paidOn: saleDate,
          amount: "300.00",
          method: "CASH",
        },
      },
    ]);

    await ctx.app.inject({
      method: "GET",
      url: "/v1/expense-categories",
      headers: { authorization: `Bearer ${owner.accessToken}` },
    });

    await push(ctx, owner.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "expense",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          categoryId,
          expenseDate: saleDate,
          description: "Fodder",
          quantity: "2",
          unit: "bag",
          rate: "100",
        },
      },
    ]);

    const pnl = await ctx.app.inject({
      method: "GET",
      url: `/v1/finance/pnl?yearMonth=${ym}`,
      headers: { authorization: `Bearer ${owner.accessToken}` },
    });
    expect(pnl.statusCode).toBe(200);
    const body = pnl.json();
    // 20L * 50 = 1000 billed; voided 5L excluded
    expect(body.billedRevenue).toBe(money2("1000.00"));
    expect(body.litresSold).toBe("20.000");
    expect(body.paymentsCollected).toBe(money2("300.00"));
    expect(body.outstandingReceivables).toBe(money2("700.00"));
    expect(body.operatingExpenses).toBe(money2("200.00"));
    // cost/L = 200 / 20 = 10.00
    expect(body.costPerLitreSold).toBe(money2("10.00"));
    expect(body.operatingProfit).toBe(money2("800.00"));
  });

  it("rejects duplicate operationId (idempotent push)", async () => {
    const owner = await registerOwner(ctx, "p12_idem");
    const customerId = crypto.randomUUID();
    const opId = crypto.randomUUID();
    await push(ctx, owner.accessToken, [
      {
        operationId: opId,
        entityType: "customer",
        op: "upsert",
        entityId: customerId,
        expectedVersion: 0,
        payload: { name: "Idem Customer", status: "ACTIVE" },
      },
    ]);
    const again = await push(ctx, owner.accessToken, [
      {
        operationId: opId,
        entityType: "customer",
        op: "upsert",
        entityId: customerId,
        expectedVersion: 0,
        payload: { name: "Idem Customer CHANGED", status: "ACTIVE" },
      },
    ]);
    expect(again.statusCode).toBe(200);
    expect(again.json().results[0].status).toBe("duplicate");
    const list = await ctx.app.inject({
      method: "GET",
      url: "/v1/customers",
      headers: { authorization: `Bearer ${owner.accessToken}` },
    });
    expect(list.statusCode).toBe(200);
    const customers = list.json().customers as Array<{ id: string; name: string }>;
    const row = customers.find((c) => c.id === customerId);
    expect(row?.name).toBe("Idem Customer");
  });
});
