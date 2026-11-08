import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { AppContext } from "../src/app.js";
import {
  stableCareConsumptionMovementId,
  stableInventoryCategoryId,
} from "../src/lib/stable-uuid.js";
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

describe("Phase 11C care ↔ inventory", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp();
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  async function seedStock(session: Session, itemName: string, baseUnit: string) {
    await ctx.app.inject({
      method: "GET",
      url: "/v1/inventory/categories",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    const categoryId = stableInventoryCategoryId(session.farm.id, "feed");
    const itemId = crypto.randomUUID();
    const seeded = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "inventory_item",
        op: "upsert",
        entityId: itemId,
        expectedVersion: 0,
        payload: {
          categoryId,
          name: `${itemName} ${uniqueSuffix()}`,
          baseUnit,
          reorderLevel: "100",
        },
      },
      {
        operationId: crypto.randomUUID(),
        entityType: "inventory_movement",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          itemId,
          movementType: "RECEIPT",
          businessDate: "2026-10-01",
          entryQty: "100",
          entryUnit: baseUnit,
        },
      },
    ]);
    expect(seeded.statusCode).toBe(200);
    for (const r of seeded.json().results) {
      expect(r.status, r.message ?? r.code).toBe("applied");
    }
    return { itemId, categoryId };
  }

  async function seedCattle(session: Session, tag: string) {
    const cattleId = crypto.randomUUID();
    const res = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "cattle",
        op: "upsert",
        entityId: cattleId,
        expectedVersion: 0,
        payload: {
          tag,
          name: tag,
          animalType: "COW",
          gender: "FEMALE",
          status: "ACTIVE",
          lactationStatus: "LACTATING",
        },
      },
    ]);
    expect(res.json().results[0].status).toBe("applied");
    return cattleId;
  }

  function feedActivityPayload(params: {
    activityId: string;
    cattleId: string;
    itemId: string;
    entryQty: string;
    entryUnit: string;
    lineId?: string;
  }) {
    const lineId = params.lineId ?? crypto.randomUUID();
    return {
      activityType: "FEED",
      businessDate: "2026-10-15",
      lines: [
        {
          id: lineId,
          cattleId: params.cattleId,
          itemId: params.itemId,
          entryQty: params.entryQty,
          entryUnit: params.entryUnit,
        },
      ],
    };
  }

  it("feed activity deducts stock for one cattle", async () => {
    const session = await registerOwner(ctx, "p11c_feed");
    const { itemId } = await seedStock(session, "Silage", "kg");
    const cattleId = await seedCattle(session, "F-1");
    const activityId = crypto.randomUUID();
    const lineId = crypto.randomUUID();

    const applied = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "care_activity",
        op: "upsert",
        entityId: activityId,
        expectedVersion: 0,
        payload: feedActivityPayload({
          activityId,
          cattleId,
          itemId,
          entryQty: "12",
          entryUnit: "kg",
          lineId,
        }),
      },
    ]);
    expect(applied.json().results[0].status).toBe("applied");

    const items = await ctx.app.inject({
      method: "GET",
      url: "/v1/inventory/items",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(items.json().items.find((i: { id: string }) => i.id === itemId).onHand).toBe(
      "88.000000",
    );

    const list = await ctx.app.inject({
      method: "GET",
      url: "/v1/care/activities?activityType=FEED",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(list.json().activities).toHaveLength(1);
    expect(list.json().activities[0].lines[0].qtyBase).toBe("12.000");
  });

  it("aggregates multi-cattle multi-item deductions per item on-hand", async () => {
    const session = await registerOwner(ctx, "p11c_multi");
    const { itemId: itemA } = await seedStock(session, "Hay A", "kg");
    const { itemId: itemB } = await seedStock(session, "Hay B", "kg");
    const cow1 = await seedCattle(session, "M-1");
    const cow2 = await seedCattle(session, "M-2");
    const activityId = crypto.randomUUID();

    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "inventory_movement",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          itemId: itemA,
          movementType: "RECEIPT",
          businessDate: "2026-10-02",
          entryQty: "50",
          entryUnit: "kg",
        },
      },
    ]);

    const res = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "care_activity",
        op: "upsert",
        entityId: activityId,
        expectedVersion: 0,
        payload: {
          activityType: "FEED",
          businessDate: "2026-10-16",
          lines: [
            {
              id: crypto.randomUUID(),
              cattleId: cow1,
              itemId: itemA,
              entryQty: "30",
              entryUnit: "kg",
            },
            {
              id: crypto.randomUUID(),
              cattleId: cow2,
              itemId: itemA,
              entryQty: "25",
              entryUnit: "kg",
            },
            {
              id: crypto.randomUUID(),
              cattleId: cow1,
              itemId: itemB,
              entryQty: "5",
              entryUnit: "kg",
            },
          ],
        },
      },
    ]);
    expect(res.json().results[0].status).toBe("applied");

    const items = await ctx.app.inject({
      method: "GET",
      url: "/v1/inventory/items",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    const a = items.json().items.find((i: { id: string }) => i.id === itemA);
    const b = items.json().items.find((i: { id: string }) => i.id === itemB);
    expect(a.onHand).toBe("95.000000");
    expect(b.onHand).toBe("95.000000");
  });

  it("rejects insufficient stock without partial apply", async () => {
    const session = await registerOwner(ctx, "p11c_stock");
    const { itemId } = await seedStock(session, "Limited", "kg");
    const cattleId = await seedCattle(session, "S-1");
    const activityId = crypto.randomUUID();

    const fail = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "care_activity",
        op: "upsert",
        entityId: activityId,
        expectedVersion: 0,
        payload: feedActivityPayload({
          activityId,
          cattleId,
          itemId,
          entryQty: "150",
          entryUnit: "kg",
        }),
      },
    ]);
    expect(fail.json().results[0].status).toBe("rejected");
    expect(fail.json().results[0].code).toBe("insufficient_stock");

    const detail = await ctx.app.inject({
      method: "GET",
      url: `/v1/care/activities/${activityId}`,
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(detail.statusCode).toBe(404);

    const items = await ctx.app.inject({
      method: "GET",
      url: "/v1/inventory/items",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(items.json().items.find((i: { id: string }) => i.id === itemId).onHand).toBe(
      "100.000000",
    );
  });

  it("duplicate operationId does not double deduct", async () => {
    const session = await registerOwner(ctx, "p11c_dup");
    const { itemId } = await seedStock(session, "Dup feed", "kg");
    const cattleId = await seedCattle(session, "D-1");
    const activityId = crypto.randomUUID();
    const lineId = crypto.randomUUID();
    const opId = crypto.randomUUID();

    const first = await push(ctx, session.accessToken, [
      {
        operationId: opId,
        entityType: "care_activity",
        op: "upsert",
        entityId: activityId,
        expectedVersion: 0,
        payload: feedActivityPayload({
          activityId,
          cattleId,
          itemId,
          entryQty: "10",
          entryUnit: "kg",
          lineId,
        }),
      },
    ]);
    expect(first.json().results[0].status).toBe("applied");

    const dup = await push(ctx, session.accessToken, [
      {
        operationId: opId,
        entityType: "care_activity",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: feedActivityPayload({
          activityId: crypto.randomUUID(),
          cattleId,
          itemId,
          entryQty: "10",
          entryUnit: "kg",
        }),
      },
    ]);
    expect(dup.json().results[0].status).toBe("duplicate");

    const items = await ctx.app.inject({
      method: "GET",
      url: "/v1/inventory/items",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(items.json().items.find((i: { id: string }) => i.id === itemId).onHand).toBe(
      "90.000000",
    );
  });

  it("void restores stock via voided consumption movements", async () => {
    const session = await registerOwner(ctx, "p11c_void");
    const { itemId } = await seedStock(session, "Void feed", "kg");
    const cattleId = await seedCattle(session, "V-1");
    const activityId = crypto.randomUUID();
    const lineId = crypto.randomUUID();

    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "care_activity",
        op: "upsert",
        entityId: activityId,
        expectedVersion: 0,
        payload: feedActivityPayload({
          activityId,
          cattleId,
          itemId,
          entryQty: "20",
          entryUnit: "kg",
          lineId,
        }),
      },
    ]);

    const voidRes = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "care_activity",
        op: "delete",
        entityId: activityId,
        expectedVersion: 1,
      },
    ]);
    expect(voidRes.json().results[0].status).toBe("applied");

    const items = await ctx.app.inject({
      method: "GET",
      url: "/v1/inventory/items",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(items.json().items.find((i: { id: string }) => i.id === itemId).onHand).toBe(
      "100.000000",
    );

    const movementId = stableCareConsumptionMovementId(activityId, lineId);
    const hist = await ctx.app.inject({
      method: "GET",
      url: `/v1/inventory/items/${itemId}/movements?includeVoided=true`,
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    const mov = hist.json().movements.find((m: { id: string }) => m.id === movementId);
    expect(mov.voidedAt).not.toBeNull();
  });

  it("medication converts ml to L base unit", async () => {
    const session = await registerOwner(ctx, "p11c_med");
    await ctx.app.inject({
      method: "GET",
      url: "/v1/inventory/categories",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    const categoryId = stableInventoryCategoryId(session.farm.id, "medication");
    const itemId = crypto.randomUUID();
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "inventory_item",
        op: "upsert",
        entityId: itemId,
        expectedVersion: 0,
        payload: {
          categoryId,
          name: "Antibiotic",
          baseUnit: "L",
          reorderLevel: "100",
        },
      },
      {
        operationId: crypto.randomUUID(),
        entityType: "inventory_movement",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          itemId,
          movementType: "RECEIPT",
          businessDate: "2026-10-01",
          entryQty: "2",
          entryUnit: "L",
        },
      },
    ]);
    const cattleId = await seedCattle(session, "Med-1");
    const activityId = crypto.randomUUID();
    const lineId = crypto.randomUUID();

    const res = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "care_activity",
        op: "upsert",
        entityId: activityId,
        expectedVersion: 0,
        payload: {
          activityType: "MEDICATION",
          businessDate: "2026-10-17",
          lines: [
            {
              id: lineId,
              cattleId,
              itemId,
              entryQty: "500",
              entryUnit: "ml",
              dosageNote: "500 ml IM",
            },
          ],
        },
      },
    ]);
    expect(res.json().results[0].status).toBe("applied");
    expect(res.json().results[0].record.lines[0].qtyBase).toBe("0.500");

    const items = await ctx.app.inject({
      method: "GET",
      url: "/v1/inventory/items",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(items.json().items.find((i: { id: string }) => i.id === itemId).onHand).toBe(
      "1.500000",
    );
  });

  it("does not change finance P&L after consumption", async () => {
    const session = await registerOwner(ctx, "p11c_pnl");
    const { itemId } = await seedStock(session, "Pnl feed", "kg");
    const cattleId = await seedCattle(session, "P-1");

    const pnlBefore = await ctx.app.inject({
      method: "GET",
      url: "/v1/finance/pnl?fromDate=2026-10-01&toDate=2026-10-31",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    const expenseBefore = pnlBefore.json().expenseTotal as string;

    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "care_activity",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: feedActivityPayload({
          activityId: crypto.randomUUID(),
          cattleId,
          itemId,
          entryQty: "40",
          entryUnit: "kg",
        }),
      },
    ]);

    const pnlAfter = await ctx.app.inject({
      method: "GET",
      url: "/v1/finance/pnl?fromDate=2026-10-01&toDate=2026-10-31",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(pnlAfter.json().expenseTotal).toBe(expenseBefore);
  });

  it("rejects standalone CONSUMPTION inventory movement", async () => {
    const session = await registerOwner(ctx, "p11c_cons");
    const { itemId } = await seedStock(session, "Block direct", "kg");

    const res = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "inventory_movement",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          itemId,
          movementType: "CONSUMPTION",
          businessDate: "2026-10-18",
          entryQty: "1",
          entryUnit: "kg",
        },
      },
    ]);
    expect(res.json().results[0].status).toBe("rejected");
    expect(res.json().results[0].code).toBe("consumption_via_care_only");
  });

  it("enforces farm isolation on care activity reads", async () => {
    const farmA = await registerOwner(ctx, "p11c_iso_a");
    const farmB = await registerOwner(ctx, "p11c_iso_b");
    const { itemId } = await seedStock(farmA, "Iso", "kg");
    const cattleId = await seedCattle(farmA, "I-1");
    const activityId = crypto.randomUUID();
    await push(ctx, farmA.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "care_activity",
        op: "upsert",
        entityId: activityId,
        expectedVersion: 0,
        payload: feedActivityPayload({
          activityId,
          cattleId,
          itemId,
          entryQty: "3",
          entryUnit: "kg",
        }),
      },
    ]);

    const cross = await ctx.app.inject({
      method: "GET",
      url: `/v1/care/activities/${activityId}`,
      headers: { authorization: `Bearer ${farmB.accessToken}` },
    });
    expect(cross.statusCode).toBe(404);
  });
});
