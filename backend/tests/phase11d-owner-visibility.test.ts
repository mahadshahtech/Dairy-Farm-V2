import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { AppContext } from "../src/app.js";
import { stableInventoryCategoryId } from "../src/lib/stable-uuid.js";
import { createTestApp, uniqueSuffix } from "./helpers.js";

type Session = {
  accessToken: string;
  farm: { id: string };
  membership: { id: string };
  user: { id: string; fullName: string };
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

describe("Phase 11D owner visibility", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp();
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  async function seedStock(session: Session, itemName: string) {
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
          baseUnit: "kg",
          reorderLevel: "10",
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
          entryQty: "200",
          entryUnit: "kg",
        },
      },
    ]);
    expect(seeded.statusCode).toBe(200);
    for (const r of seeded.json().results) {
      expect(r.status, r.message ?? r.code).toBe("applied");
    }
    return itemId;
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

  it("owner sees enriched care feed with employee name and dual timestamps", async () => {
    const session = await registerOwner(ctx, "p11d_owner");
    const itemId = await seedStock(session, "Silage");
    const cattleId = await seedCattle(session, "T-1");
    const activityId = crypto.randomUUID();
    const lineId = crypto.randomUUID();
    const businessAt = "2026-10-20T07:30:00.000Z";

    const applied = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "care_activity",
        op: "upsert",
        entityId: activityId,
        expectedVersion: 0,
        payload: {
          activityType: "FEED",
          businessDate: "2026-10-20",
          businessAt,
          lines: [
            {
              id: lineId,
              cattleId,
              itemId,
              entryQty: "15",
              entryUnit: "kg",
            },
          ],
        },
      },
    ]);
    expect(applied.json().results[0].status).toBe("applied");

    const feed = await ctx.app.inject({
      method: "GET",
      url: "/v1/activities?fromDate=2026-10-20&toDate=2026-10-20&kind=CARE_FEED",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(feed.statusCode).toBe(200);
    const body = feed.json();
    expect(body.timezone).toBeTruthy();
    expect(body.activities).toHaveLength(1);
    const row = body.activities[0];
    expect(row.kind).toBe("CARE_FEED");
    expect(row.cattleTag).toBe("T-1");
    expect(row.itemName).toContain("Silage");
    expect(Number(row.quantity)).toBe(15);
    expect(row.unit).toBe("kg");
    expect(row.occurredAt).toBe(businessAt);
    expect(row.createdAt).toBeTruthy();
    expect(row.createdAt).not.toBe(row.occurredAt);
    expect(row.createdByUserId).toBe(session.user.id);
    expect(row.createdByName).toContain("Owner");
    expect(row.occurredAtDisplay).toBeTruthy();
    expect(row.createdAtDisplay).toBeTruthy();
    expect(row.status).toBe("ACTIVE");
  });

  it("filters by cattle, employee, kind, and orders chronologically", async () => {
    const session = await registerOwner(ctx, "p11d_filter");
    const itemId = await seedStock(session, "Hay");
    const cowA = await seedCattle(session, "A-1");
    const cowB = await seedCattle(session, "B-1");

    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "care_activity",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          activityType: "FEED",
          businessDate: "2026-10-18",
          businessAt: "2026-10-18T06:00:00.000Z",
          lines: [
            {
              id: crypto.randomUUID(),
              cattleId: cowA,
              itemId,
              entryQty: "5",
              entryUnit: "kg",
            },
          ],
        },
      },
      {
        operationId: crypto.randomUUID(),
        entityType: "care_activity",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          activityType: "FEED",
          businessDate: "2026-10-19",
          businessAt: "2026-10-19T06:00:00.000Z",
          lines: [
            {
              id: crypto.randomUUID(),
              cattleId: cowB,
              itemId,
              entryQty: "8",
              entryUnit: "kg",
            },
          ],
        },
      },
    ]);

    const byCattle = await ctx.app.inject({
      method: "GET",
      url: `/v1/activities?cattleId=${cowA}`,
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(byCattle.json().activities.every((a: { cattleId: string }) => a.cattleId === cowA)).toBe(
      true,
    );

    const byEmployee = await ctx.app.inject({
      method: "GET",
      url: `/v1/activities?createdByUserId=${session.user.id}&kind=CARE_FEED`,
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(byEmployee.json().activities.length).toBeGreaterThanOrEqual(2);
    expect(
      byEmployee.json().activities.every(
        (a: { createdByUserId: string }) => a.createdByUserId === session.user.id,
      ),
    ).toBe(true);

    const ordered = byEmployee.json().activities as Array<{ occurredDate: string }>;
    for (let i = 1; i < ordered.length; i++) {
      expect(ordered[i - 1]!.occurredDate >= ordered[i]!.occurredDate).toBe(true);
    }
  });

  it("cattle timeline merges feed and excludes other animals", async () => {
    const session = await registerOwner(ctx, "p11d_tl");
    const itemId = await seedStock(session, "Vanda");
    const cow = await seedCattle(session, "TL-1");
    const other = await seedCattle(session, "TL-2");

    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "care_activity",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          activityType: "FEED",
          businessDate: "2026-10-21",
          lines: [
            {
              id: crypto.randomUUID(),
              cattleId: cow,
              itemId,
              entryQty: "10",
              entryUnit: "kg",
            },
            {
              id: crypto.randomUUID(),
              cattleId: other,
              itemId,
              entryQty: "10",
              entryUnit: "kg",
            },
          ],
        },
      },
      {
        operationId: crypto.randomUUID(),
        entityType: "health_event",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          cattleId: cow,
          eventType: "TREATMENT",
          eventDate: "2026-10-21",
          title: "Hoof check",
          medication: "Spray",
          dosage: "topical",
        },
      },
    ]);

    const tl = await ctx.app.inject({
      method: "GET",
      url: `/v1/cattle/${cow}/timeline?fromDate=2026-10-21&toDate=2026-10-21`,
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(tl.statusCode).toBe(200);
    const kinds = tl.json().activities.map((a: { kind: string; cattleId: string }) => a.kind);
    expect(kinds).toContain("CARE_FEED");
    expect(kinds).toContain("HEALTH");
    expect(tl.json().activities.every((a: { cattleId: string }) => a.cattleId === cow)).toBe(true);
    expect(tl.json().cattle.tag).toBe("TL-1");
  });

  it("daily summary aggregates feed consumption", async () => {
    const session = await registerOwner(ctx, "p11d_sum");
    const itemId = await seedStock(session, "Mix");
    const cow = await seedCattle(session, "S-1");
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "care_activity",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          activityType: "FEED",
          businessDate: "2026-10-22",
          lines: [
            {
              id: crypto.randomUUID(),
              cattleId: cow,
              itemId,
              entryQty: "12",
              entryUnit: "kg",
            },
            {
              id: crypto.randomUUID(),
              cattleId: cow,
              itemId,
              entryQty: "8",
              entryUnit: "kg",
            },
          ],
        },
      },
    ]);

    const sum = await ctx.app.inject({
      method: "GET",
      url: "/v1/activities/daily-summary?date=2026-10-22",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(sum.statusCode).toBe(200);
    expect(sum.json().date).toBe("2026-10-22");
    expect(sum.json().feedConsumption[0].qtyBase).toBe("20.000");
    expect(sum.json().counts.CARE_FEED).toBe(2);
  });

  it("voided activities appear only when requested", async () => {
    const session = await registerOwner(ctx, "p11d_void");
    const itemId = await seedStock(session, "VoidHay");
    const cow = await seedCattle(session, "V-1");
    const activityId = crypto.randomUUID();
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "care_activity",
        op: "upsert",
        entityId: activityId,
        expectedVersion: 0,
        payload: {
          activityType: "FEED",
          businessDate: "2026-10-23",
          lines: [
            {
              id: crypto.randomUUID(),
              cattleId: cow,
              itemId,
              entryQty: "4",
              entryUnit: "kg",
            },
          ],
        },
      },
    ]);
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "care_activity",
        op: "delete",
        entityId: activityId,
        expectedVersion: 1,
      },
    ]);

    const active = await ctx.app.inject({
      method: "GET",
      url: "/v1/activities?fromDate=2026-10-23&toDate=2026-10-23&kind=CARE_FEED",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(active.json().activities).toHaveLength(0);

    const withVoid = await ctx.app.inject({
      method: "GET",
      url: "/v1/activities?fromDate=2026-10-23&toDate=2026-10-23&status=VOIDED&includeVoided=true",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(withVoid.json().activities.length).toBeGreaterThanOrEqual(1);
    expect(withVoid.json().activities[0].status).toBe("VOIDED");
  });

  it("does not duplicate care consumption as inventory rows", async () => {
    const session = await registerOwner(ctx, "p11d_dup");
    const itemId = await seedStock(session, "NoDup");
    const cow = await seedCattle(session, "D-1");
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "care_activity",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          activityType: "FEED",
          businessDate: "2026-10-24",
          lines: [
            {
              id: crypto.randomUUID(),
              cattleId: cow,
              itemId,
              entryQty: "3",
              entryUnit: "kg",
            },
          ],
        },
      },
    ]);

    const all = await ctx.app.inject({
      method: "GET",
      url: "/v1/activities?fromDate=2026-10-24&toDate=2026-10-24",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    const kinds = all.json().activities.map((a: { kind: string }) => a.kind);
    expect(kinds.filter((k: string) => k === "CARE_FEED")).toHaveLength(1);
    expect(kinds.filter((k: string) => k === "INVENTORY")).toHaveLength(0);
  });

  it("enforces farm isolation on activities and timeline", async () => {
    const farmA = await registerOwner(ctx, "p11d_iso_a");
    const farmB = await registerOwner(ctx, "p11d_iso_b");
    const itemId = await seedStock(farmA, "Iso");
    const cow = await seedCattle(farmA, "ISO-1");
    await push(ctx, farmA.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "care_activity",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          activityType: "FEED",
          businessDate: "2026-10-25",
          lines: [
            {
              id: crypto.randomUUID(),
              cattleId: cow,
              itemId,
              entryQty: "2",
              entryUnit: "kg",
            },
          ],
        },
      },
    ]);

    const crossFeed = await ctx.app.inject({
      method: "GET",
      url: `/v1/activities?cattleId=${cow}`,
      headers: { authorization: `Bearer ${farmB.accessToken}` },
    });
    expect(crossFeed.json().activities).toHaveLength(0);

    const crossTl = await ctx.app.inject({
      method: "GET",
      url: `/v1/cattle/${cow}/timeline`,
      headers: { authorization: `Bearer ${farmB.accessToken}` },
    });
    expect(crossTl.statusCode).toBe(404);
  });

  it("inventory receipt appears in farm activity with employee attribution", async () => {
    const session = await registerOwner(ctx, "p11d_inv");
    const itemId = await seedStock(session, "ReceiptShow");
    const list = await ctx.app.inject({
      method: "GET",
      url: "/v1/activities?kind=INVENTORY&fromDate=2026-10-01&toDate=2026-10-01",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(list.statusCode).toBe(200);
    const rows = list.json().activities.filter(
      (a: { itemId: string; movementType: string }) =>
        a.itemId === itemId && a.movementType === "RECEIPT",
    );
    expect(rows.length).toBeGreaterThanOrEqual(1);
    expect(rows[0].createdByName).toContain("Owner");
  });
});
