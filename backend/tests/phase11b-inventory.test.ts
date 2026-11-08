import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { AppContext } from "../src/app.js";
import { stableExpenseCategoryId } from "../src/lib/stable-uuid.js";
import { stableInventoryCategoryId } from "../src/lib/stable-uuid.js";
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

describe("Phase 11B inventory", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp();
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  async function seedFeedItem(session: Session) {
    await ctx.app.inject({
      method: "GET",
      url: "/v1/inventory/categories",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    const categoryId = stableInventoryCategoryId(session.farm.id, "feed");
    const itemId = crypto.randomUUID();
    const itemPush = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "inventory_item",
        op: "upsert",
        entityId: itemId,
        expectedVersion: 0,
        payload: {
          categoryId,
          name: "Maize silage",
          baseUnit: "kg",
          reorderLevel: "100",
        },
      },
    ]);
    expect(itemPush.statusCode).toBe(200);
    expect(itemPush.json().results[0].status).toBe("applied");
    return { categoryId, itemId };
  }

  it("seeds default categories and records purchase receipt", async () => {
    const session = await registerOwner(ctx, "p11b_inv");
    const cats = await ctx.app.inject({
      method: "GET",
      url: "/v1/inventory/categories",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(cats.statusCode).toBe(200);
    const categories = cats.json().categories as Array<{ name: string; id: string }>;
    expect(categories.some((c) => c.name === "Feed")).toBe(true);
    expect(categories.find((c) => c.name === "Feed")!.id).toBe(
      stableInventoryCategoryId(session.farm.id, "feed"),
    );

    const { itemId } = await seedFeedItem(session);
    const movementId = crypto.randomUUID();
    const opId = crypto.randomUUID();
    const receipt = await push(ctx, session.accessToken, [
      {
        operationId: opId,
        entityType: "inventory_movement",
        op: "upsert",
        entityId: movementId,
        expectedVersion: 0,
        payload: {
          itemId,
          movementType: "RECEIPT",
          businessDate: "2026-10-20",
          entryQty: "500",
          entryUnit: "kg",
        },
      },
    ]);
    expect(receipt.json().results[0].status).toBe("applied");

    const items = await ctx.app.inject({
      method: "GET",
      url: "/v1/inventory/items",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    const row = items.json().items.find((i: { id: string }) => i.id === itemId);
    expect(row.onHand).toBe("500.000000");
    expect(row.lowStock).toBe(false);
  });

  it("rejects waste that would drive on-hand below zero", async () => {
    const session = await registerOwner(ctx, "p11b_stock");
    const { itemId } = await seedFeedItem(session);
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "inventory_movement",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          itemId,
          movementType: "RECEIPT",
          businessDate: "2026-10-21",
          entryQty: "10",
          entryUnit: "kg",
        },
      },
    ]);

    const waste = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "inventory_movement",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          itemId,
          movementType: "WASTE",
          businessDate: "2026-10-22",
          entryQty: "15",
          entryUnit: "kg",
        },
      },
    ]);
    expect(waste.json().results[0].status).toBe("rejected");
    expect(waste.json().results[0].code).toBe("insufficient_stock");
  });

  it("dedupes sync by operationId and links expense idempotently", async () => {
    const session = await registerOwner(ctx, "p11b_link");
    const { itemId } = await seedFeedItem(session);

    const expenseCategoryId = stableExpenseCategoryId(
      session.farm.id,
      "feed_fodder",
    );
    const expenseId = crypto.randomUUID();
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "expense",
        op: "upsert",
        entityId: expenseId,
        expectedVersion: 0,
        payload: {
          categoryId: expenseCategoryId,
          expenseDate: "2026-10-18",
          description: "Fodder bill",
          quantity: "1",
          unit: "lot",
          rate: "5000.00",
        },
      },
    ]);

    const movementId = crypto.randomUUID();
    const sharedOp = crypto.randomUUID();
    const linkPayload = {
      itemId,
      movementType: "RECEIPT",
      businessDate: "2026-10-18",
      entryQty: "100",
      entryUnit: "kg",
      linkedExpenseId: expenseId,
      unitCost: "50.00",
      lineCost: "5000.00",
    };

    const first = await push(ctx, session.accessToken, [
      {
        operationId: sharedOp,
        entityType: "inventory_movement",
        op: "upsert",
        entityId: movementId,
        expectedVersion: 0,
        payload: linkPayload,
      },
    ]);
    expect(first.json().results[0].status).toBe("applied");

    const dupOp = await push(ctx, session.accessToken, [
      {
        operationId: sharedOp,
        entityType: "inventory_movement",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: linkPayload,
      },
    ]);
    expect(dupOp.json().results[0].status).toBe("duplicate");

    const secondLink = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "inventory_movement",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: linkPayload,
      },
    ]);
    expect(secondLink.json().results[0].status).toBe("rejected");
    expect(secondLink.json().results[0].code).toBe("duplicate_expense_link");
  });

  it("does not change finance P&L when receipt carries lineCost metadata", async () => {
    const session = await registerOwner(ctx, "p11b_pnl");
    const { itemId } = await seedFeedItem(session);

    const expenseCategoryId = stableExpenseCategoryId(
      session.farm.id,
      "other_expenses",
    );
    const expenseId = crypto.randomUUID();
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "expense",
        op: "upsert",
        entityId: expenseId,
        expectedVersion: 0,
        payload: {
          categoryId: expenseCategoryId,
          expenseDate: "2026-10-05",
          description: "Misc",
          quantity: "1",
          unit: "lot",
          rate: "200.00",
        },
      },
    ]);

    const pnlBefore = await ctx.app.inject({
      method: "GET",
      url: "/v1/finance/pnl?fromDate=2026-10-01&toDate=2026-10-31",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    const expensesBefore = pnlBefore.json().expenseTotal as string;

    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "inventory_movement",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          itemId,
          movementType: "RECEIPT",
          businessDate: "2026-10-05",
          entryQty: "10",
          entryUnit: "kg",
          linkedExpenseId: expenseId,
          unitCost: "999.00",
          lineCost: "9990.00",
        },
      },
    ]);

    const pnlAfter = await ctx.app.inject({
      method: "GET",
      url: "/v1/finance/pnl?fromDate=2026-10-01&toDate=2026-10-31",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(pnlAfter.json().expenseTotal).toBe(expensesBefore);
    expect(expensesBefore).toBe("200.00");
  });
});
