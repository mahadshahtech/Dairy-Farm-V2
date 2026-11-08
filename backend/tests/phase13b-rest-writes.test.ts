import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { AppContext } from "../src/app.js";
import { createTestApp, uniqueSuffix } from "./helpers.js";

describe("Phase 13B REST write façades (sync-backed)", () => {
  let ctx: AppContext;
  let accessToken: string;
  let farmId: string;

  beforeAll(async () => {
    ctx = await createTestApp();
    await ctx.app.ready();
    const suffix = uniqueSuffix();
    const reg = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/register-farm",
      payload: {
        farmName: `Rest Farm ${suffix}`,
        ownerFullName: "Rest Owner",
        email: `rest_${suffix}@example.com`,
        password: "SecurePass1",
      },
    });
    expect(reg.statusCode).toBe(201);
    const body = reg.json() as {
      accessToken: string;
      farm: { id: string };
    };
    accessToken = body.accessToken;
    farmId = body.farm.id;
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  function auth() {
    return { authorization: `Bearer ${accessToken}` };
  }

  it("creates customer via REST and is idempotent on operationId", async () => {
    const operationId = crypto.randomUUID();
    const customerId = crypto.randomUUID();
    const payload = {
      id: customerId,
      operationId,
      payload: {
        name: "REST Customer",
        status: "ACTIVE",
        defaultRate: "150.00",
      },
    };
    const first = await ctx.app.inject({
      method: "POST",
      url: "/v1/customers",
      headers: auth(),
      payload,
    });
    expect(first.statusCode).toBe(200);
    expect(first.json()).toMatchObject({
      status: "applied",
      entityId: customerId,
    });

    const second = await ctx.app.inject({
      method: "POST",
      url: "/v1/customers",
      headers: auth(),
      payload,
    });
    expect(second.statusCode).toBe(200);
    expect(second.json()).toMatchObject({ status: "duplicate" });

    const listed = await ctx.app.inject({
      method: "GET",
      url: "/v1/customers",
      headers: auth(),
    });
    expect(listed.statusCode).toBe(200);
  });

  it("creates cattle via REST and rejects cross-farm reads", async () => {
    const cattleId = crypto.randomUUID();
    const tag = `R-${uniqueSuffix().slice(-6)}`;
    const create = await ctx.app.inject({
      method: "POST",
      url: "/v1/cattle",
      headers: auth(),
      payload: {
        id: cattleId,
        payload: {
          tag,
          name: "REST Cow",
          animalType: "COW",
          gender: "FEMALE",
          status: "ACTIVE",
          lactationStatus: "LACTATING",
        },
      },
    });
    expect(create.statusCode).toBe(200);
    expect(create.json()).toMatchObject({ status: "applied", entityId: cattleId });

    const other = await createTestApp();
    await other.app.ready();
    try {
      const suffix = uniqueSuffix();
      const reg = await other.app.inject({
        method: "POST",
        url: "/v1/auth/register-farm",
        payload: {
          farmName: `Other ${suffix}`,
          ownerFullName: "Other",
          email: `other_${suffix}@example.com`,
          password: "SecurePass1",
        },
      });
      const otherToken = (reg.json() as { accessToken: string }).accessToken;
      const peek = await other.app.inject({
        method: "GET",
        url: `/v1/cattle/${cattleId}`,
        headers: { authorization: `Bearer ${otherToken}` },
      });
      // Isolation: must not return the other farm's cattle record.
      expect([400, 403, 404]).toContain(peek.statusCode);
      if (peek.statusCode === 200) {
        expect(peek.json()).not.toMatchObject({ id: cattleId });
      }
      void farmId;
    } finally {
      await other.app.close();
      await other.client.end({ timeout: 5 });
    }
  });

  it("enforces version conflict on PATCH expense", async () => {
    const categoryId = crypto.randomUUID();
    const cat = await ctx.app.inject({
      method: "POST",
      url: "/v1/expense-categories",
      headers: auth(),
      payload: {
        id: categoryId,
        payload: { name: `Cat ${uniqueSuffix().slice(-4)}`, status: "ACTIVE" },
      },
    });
    expect(cat.statusCode).toBe(200);

    const expenseId = crypto.randomUUID();
    const created = await ctx.app.inject({
      method: "POST",
      url: "/v1/expenses",
      headers: auth(),
      payload: {
        id: expenseId,
        payload: {
          categoryId,
          expenseDate: "2026-01-15",
          description: "rest expense",
          quantity: "1",
          unit: "pcs",
          rate: "10.00",
        },
      },
    });
    expect(created.statusCode).toBe(200);
    const version = (created.json() as { version: number }).version;

    const conflict = await ctx.app.inject({
      method: "PATCH",
      url: `/v1/expenses/${expenseId}`,
      headers: auth(),
      payload: {
        expectedVersion: version + 99,
        payload: {
          categoryId,
          expenseDate: "2026-01-15",
          description: "bad version",
          quantity: "1",
          unit: "pcs",
          rate: "11.00",
        },
      },
    });
    expect(conflict.statusCode).toBe(409);
    expect(conflict.json()).toMatchObject({ status: "conflict" });
  });
});
