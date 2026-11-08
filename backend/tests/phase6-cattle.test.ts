import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { AppContext } from "../src/app.js";
import { farmMemberships } from "../src/db/schema/index.js";
import { defaultEmployeePermissions } from "../src/db/schema/memberships.js";
import { eq } from "drizzle-orm";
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

describe("Phase 6 cattle + production", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp();
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  it("registers cattle, records sessions, rejects duplicates, and computes analytics", async () => {
    const session = await registerOwner(ctx, "p6_cow");
    const cattleId = crypto.randomUUID();
    const prodMorning = crypto.randomUUID();
    const prodDup = crypto.randomUUID();
    const customerId = crypto.randomUUID();

    const cow = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "cattle",
        op: "upsert",
        entityId: cattleId,
        expectedVersion: 0,
        payload: {
          tag: "C-101",
          name: "Ganga",
          animalType: "COW",
          breed: "Sahiwal",
          gender: "FEMALE",
          status: "ACTIVE",
          lactationStatus: "LACTATING",
        },
      },
    ]);
    expect(cow.statusCode).toBe(200);
    expect(cow.json().results[0].status).toBe("applied");

    const dupTag = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "cattle",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          tag: "C-101",
          gender: "FEMALE",
          status: "ACTIVE",
        },
      },
    ]);
    expect(dupTag.json().results[0].status).toBe("rejected");
    expect(dupTag.json().results[0].code).toBe("duplicate_tag");

    const morning = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_production",
        op: "upsert",
        entityId: prodMorning,
        expectedVersion: 0,
        payload: {
          cattleId,
          productionDate: "2026-10-20",
          session: "MORNING",
          litres: "12.5",
        },
      },
    ]);
    expect(morning.json().results[0].status).toBe("applied");

    const conflict = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_production",
        op: "upsert",
        entityId: prodDup,
        expectedVersion: 0,
        payload: {
          cattleId,
          productionDate: "2026-10-20",
          session: "MORNING",
          litres: "8",
        },
      },
    ]);
    expect(conflict.json().results[0].status).toBe("conflict");
    expect(conflict.json().results[0].code).toBe("duplicate_session");

    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_production",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          cattleId,
          productionDate: "2026-10-20",
          session: "EVENING",
          litres: "7.500",
        },
      },
    ]);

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
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate: "2026-10-20",
          litres: "15",
          rate: "100",
          saleType: "CASH",
        },
      },
    ]);

    const daily = await ctx.app.inject({
      method: "GET",
      url: "/v1/production/daily?date=2026-10-20",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(daily.statusCode).toBe(200);
    expect(daily.json().totalLitres).toBe("20.000");
    expect(daily.json().bySession.MORNING).toBe("12.500");
    expect(daily.json().bySession.EVENING).toBe("7.500");

    const analytics = await ctx.app.inject({
      method: "GET",
      url: "/v1/production/analytics?fromDate=2026-10-01&toDate=2026-10-31",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(analytics.statusCode).toBe(200);
    expect(analytics.json().totalLitresProduced).toBe("20.000");
    expect(analytics.json().litresSold).toBe("15.000");
    expect(analytics.json().unreconciledVolume).toBe("5.000");
    expect(analytics.json().highestProducers[0].tag).toBe("C-101");

    const finance = await ctx.app.inject({
      method: "GET",
      url: "/v1/finance/summary?fromDate=2026-10-01&toDate=2026-10-31",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(finance.statusCode).toBe(200);
    expect(finance.json().litresProduced).toBe("20.000");
    // No expenses in period → operational ratio is 0.00 (distinct from null when production is zero).
    expect(finance.json().costPerLitreProduced).toBe("0.00");

    const zeroProd = await ctx.app.inject({
      method: "GET",
      url: "/v1/finance/summary?fromDate=2026-01-01&toDate=2026-01-31",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(zeroProd.json().costPerLitreProduced).toBeNull();
  });

  it("enforces cattle permissions and farm isolation", async () => {
    const a = await registerOwner(ctx, "p6_iso_a");
    const b = await registerOwner(ctx, "p6_iso_b");

    await ctx.db
      .update(farmMemberships)
      .set({
        role: "EMPLOYEE",
        permissions: {
          ...defaultEmployeePermissions(),
          cattleView: false,
          cattleEdit: false,
          productionEdit: false,
        },
      })
      .where(eq(farmMemberships.id, a.membership.id));

    const denied = await ctx.app.inject({
      method: "GET",
      url: "/v1/cattle",
      headers: { authorization: `Bearer ${a.accessToken}` },
    });
    expect(denied.statusCode).toBe(403);

    const other = await ctx.app.inject({
      method: "GET",
      url: "/v1/cattle",
      headers: { authorization: `Bearer ${b.accessToken}` },
    });
    expect(other.statusCode).toBe(200);
    expect(other.json().cattle).toEqual([]);
  });

  it("preserves production history when cattle is archived", async () => {
    const session = await registerOwner(ctx, "p6_arch");
    const cattleId = crypto.randomUUID();
    const prodId = crypto.randomUUID();

    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "cattle",
        op: "upsert",
        entityId: cattleId,
        expectedVersion: 0,
        payload: { tag: "ARCH-1", gender: "FEMALE", status: "ACTIVE" },
      },
    ]);
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_production",
        op: "upsert",
        entityId: prodId,
        expectedVersion: 0,
        payload: {
          cattleId,
          productionDate: "2026-09-01",
          session: "AFTERNOON",
          litres: "9",
        },
      },
    ]);
    const archived = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "cattle",
        op: "delete",
        entityId: cattleId,
        expectedVersion: 1,
      },
    ]);
    expect(archived.json().results[0].status).toBe("applied");

    const hist = await ctx.app.inject({
      method: "GET",
      url: `/v1/cattle/${cattleId}/production`,
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    // cattle soft-deleted — production view still authorized at farm level
    expect(hist.statusCode).toBe(200);
    expect(hist.json().productions).toHaveLength(1);
    expect(hist.json().productions[0].litres).toBe("9.000");
  });
});
