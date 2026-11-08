import { and, eq } from "drizzle-orm";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { AppContext } from "../src/app.js";
import { expenses, farmMemberships } from "../src/db/schema/index.js";
import { defaultEmployeePermissions } from "../src/db/schema/memberships.js";
import { computeLineAmount } from "../src/lib/money.js";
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

describe("Phase 4 expenses", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp();
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  it("computes quantity × rate exactly", () => {
    expect(computeLineAmount("12.5", "40.00")).toBe("500.00");
    expect(computeLineAmount("0.333", "100")).toBe("33.30");
  });

  it("seeds categories, records expense, voids, and monthly totals", async () => {
    const session = await registerOwner(ctx, "p4_exp");
    const cats = await ctx.app.inject({
      method: "GET",
      url: "/v1/expense-categories",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(cats.statusCode).toBe(200);
    const categories = cats.json().categories as Array<{ id: string; name: string }>;
    expect(categories.length).toBeGreaterThanOrEqual(9);
    expect(categories.some((c) => c.name === "Feed & Fodder")).toBe(true);

    const categoryId = categories.find((c) => c.name === "Feed & Fodder")!.id;
    const expenseId = crypto.randomUUID();
    const created = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "expense",
        op: "upsert",
        entityId: expenseId,
        expectedVersion: 0,
        payload: {
          categoryId,
          expenseDate: "2026-10-15",
          description: "Green fodder",
          quantity: "50",
          unit: "kg",
          rate: "20.00",
        },
      },
    ]);
    expect(created.statusCode).toBe(200);
    expect(created.json().results[0].status).toBe("applied");
    expect(created.json().results[0].record.amount).toBe("1000.00");

    const month = await ctx.app.inject({
      method: "GET",
      url: "/v1/expenses/monthly/2026-10",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(month.statusCode).toBe(200);
    expect(month.json().totals.totalAmount).toBe("1000.00");
    expect(month.json().byCategory[0].totalAmount).toBe("1000.00");

    const voided = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "expense",
        op: "delete",
        entityId: expenseId,
        expectedVersion: 1,
      },
    ]);
    expect(voided.json().results[0].status).toBe("applied");
    const [row] = await ctx.db
      .select()
      .from(expenses)
      .where(and(eq(expenses.id, expenseId), eq(expenses.farmId, session.farm.id)));
    expect(row?.voidedAt).not.toBeNull();
  });

  it("preserves category history on rename and blocks inactive category sales", async () => {
    const session = await registerOwner(ctx, "p4_cat");
    const cats = await ctx.app.inject({
      method: "GET",
      url: "/v1/expense-categories",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    const category = cats.json().categories[0] as {
      id: string;
      name: string;
      version: number;
    };

    const expenseId = crypto.randomUUID();
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "expense",
        op: "upsert",
        entityId: expenseId,
        expectedVersion: 0,
        payload: {
          categoryId: category.id,
          expenseDate: "2026-10-01",
          description: "Historic",
          quantity: "1",
          unit: "day",
          rate: "100",
        },
      },
    ]);

    const renamed = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "expense_category",
        op: "upsert",
        entityId: category.id,
        expectedVersion: category.version,
        payload: {
          name: "Renamed Category",
          status: "ACTIVE",
          sortOrder: 0,
        },
      },
    ]);
    expect(renamed.json().results[0].status).toBe("applied");

    const detail = await ctx.app.inject({
      method: "GET",
      url: `/v1/expenses/${expenseId}`,
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(detail.json().expense.categoryId).toBe(category.id);

    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "expense_category",
        op: "upsert",
        entityId: category.id,
        expectedVersion: renamed.json().results[0].version,
        payload: {
          name: "Renamed Category",
          status: "INACTIVE",
          sortOrder: 0,
        },
      },
    ]);

    const blocked = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "expense",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          categoryId: category.id,
          expenseDate: "2026-10-02",
          description: "Should fail",
          quantity: "1",
          unit: "day",
          rate: "10",
        },
      },
    ]);
    expect(blocked.json().results[0].status).toBe("rejected");
    expect(blocked.json().results[0].code).toBe("inactive_category");
  });

  it("enforces expenseCategoriesEdit and farm isolation", async () => {
    const a = await registerOwner(ctx, "p4_iso_a");
    const b = await registerOwner(ctx, "p4_iso_b");

    const catsA = await ctx.app.inject({
      method: "GET",
      url: "/v1/expense-categories",
      headers: { authorization: `Bearer ${a.accessToken}` },
    });
    const catId = catsA.json().categories[0].id as string;

    const leak = await ctx.app.inject({
      method: "GET",
      url: `/v1/expenses/monthly/2026-10`,
      headers: { authorization: `Bearer ${b.accessToken}` },
    });
    expect(leak.statusCode).toBe(200);
    expect(leak.json().totals.count).toBe(0);

    await ctx.db
      .update(farmMemberships)
      .set({
        role: "EMPLOYEE",
        permissions: {
          ...defaultEmployeePermissions(),
          expensesEdit: true,
          expenseCategoriesEdit: false,
        },
      })
      .where(eq(farmMemberships.id, a.membership.id));

    const denied = await push(ctx, a.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "expense_category",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: { name: "Custom", status: "ACTIVE", sortOrder: 99 },
      },
    ]);
    expect(denied.json().results[0].status).toBe("rejected");
    expect(denied.json().results[0].code).toBe("forbidden");

    const expenseOk = await push(ctx, a.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "expense",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          categoryId: catId,
          expenseDate: "2026-10-10",
          description: "Allowed expense",
          quantity: "2",
          unit: "L",
          rate: "15",
        },
      },
    ]);
    expect(expenseOk.json().results[0].status).toBe("applied");
  });

  it("uploads receipt and is idempotent on expense push", async () => {
    const session = await registerOwner(ctx, "p4_rcpt");
    const cats = await ctx.app.inject({
      method: "GET",
      url: "/v1/expense-categories",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    const categoryId = cats.json().categories[0].id as string;
    const expenseId = crypto.randomUUID();
    const opId = crypto.randomUUID();

    const first = await push(ctx, session.accessToken, [
      {
        operationId: opId,
        entityType: "expense",
        op: "upsert",
        entityId: expenseId,
        expectedVersion: 0,
        payload: {
          categoryId,
          expenseDate: "2026-10-12",
          description: "With receipt",
          quantity: "1",
          unit: "pcs",
          rate: "250",
        },
      },
    ]);
    expect(first.json().results[0].status).toBe("applied");

    const dup = await push(ctx, session.accessToken, [
      {
        operationId: opId,
        entityType: "expense",
        op: "upsert",
        entityId: expenseId,
        expectedVersion: 0,
        payload: {
          categoryId,
          expenseDate: "2026-10-12",
          description: "With receipt",
          quantity: "1",
          unit: "pcs",
          rate: "250",
        },
      },
    ]);
    expect(dup.json().results[0].status).toBe("duplicate");

    // 1x1 PNG
    const pngBase64 =
      "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";
    const upload = await ctx.app.inject({
      method: "POST",
      url: `/v1/expenses/${expenseId}/receipt`,
      headers: { authorization: `Bearer ${session.accessToken}` },
      payload: {
        contentType: "image/png",
        dataBase64: pngBase64,
        expectedVersion: 1,
      },
    });
    expect(upload.statusCode).toBe(200);
    expect(upload.json().expense.receiptObjectKey).toContain(expenseId);
    expect(upload.json().expense.version).toBe(2);
  });
});
