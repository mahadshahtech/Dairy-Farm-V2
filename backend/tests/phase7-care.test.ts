import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { AppContext } from "../src/app.js";
import { farmMemberships } from "../src/db/schema/index.js";
import { defaultEmployeePermissions } from "../src/db/schema/memberships.js";
import { eq } from "drizzle-orm";
import {
  expectedCalvingDate,
  pregnancyCheckDueDate,
} from "../src/lib/breeding-dates.js";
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

describe("Phase 7 feed / health / breeding / alerts", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp();
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  it("uses documented breeding date assumptions", () => {
    expect(expectedCalvingDate("2026-01-01", 280)).toBe("2026-10-08");
    expect(pregnancyCheckDueDate("2026-01-01", 30)).toBe("2026-01-31");
  });

  it("syncs feed types and consumptions without creating expenses; isolates farms", async () => {
    const a = await registerOwner(ctx, "p7_feed_a");
    const b = await registerOwner(ctx, "p7_feed_b");
    const feedTypeId = crypto.randomUUID();
    const consumptionId = crypto.randomUUID();

    const created = await push(ctx, a.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "feed_type",
        op: "upsert",
        entityId: feedTypeId,
        expectedVersion: 0,
        payload: {
          name: "Green fodder",
          category: "FODDER",
          unit: "kg",
          unitCost: "12.50",
          status: "ACTIVE",
        },
      },
    ]);
    expect(created.statusCode, JSON.stringify(created.json())).toBe(200);
    expect(created.json().results[0].status).toBe("applied");

    const consumed = await push(ctx, a.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "feed_consumption",
        op: "upsert",
        entityId: consumptionId,
        expectedVersion: 0,
        payload: {
          feedTypeId,
          cattleId: null,
          groupLabel: "Shed A",
          consumedOn: "2026-10-01",
          quantity: "40.000",
          notes: "Morning",
        },
      },
    ]);
    expect(consumed.json().results[0].status).toBe("applied");

    const list = await ctx.app.inject({
      method: "GET",
      url: "/v1/feed-consumptions",
      headers: { authorization: `Bearer ${a.accessToken}` },
    });
    expect(list.statusCode).toBe(200);
    const body = list.json() as {
      consumptions: Array<{ id: string; estimatedCost?: string }>;
      note?: string;
    };
    expect(body.consumptions.some((c) => c.id === consumptionId)).toBe(true);
    expect(
      (body as { summary?: { note?: string } }).summary?.note ?? "",
    ).toMatch(/does not create expense/i);

    const other = await ctx.app.inject({
      method: "GET",
      url: "/v1/feed-types",
      headers: { authorization: `Bearer ${b.accessToken}` },
    });
    expect(other.statusCode).toBe(200);
    expect(
      (other.json() as { feedTypes: unknown[] }).feedTypes.length,
    ).toBe(0);

    const idempotent = await push(ctx, a.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "feed_consumption",
        op: "upsert",
        entityId: consumptionId,
        expectedVersion: 1,
        payload: {
          feedTypeId,
          groupLabel: "Shed A",
          consumedOn: "2026-10-01",
          quantity: "40.000",
        },
      },
    ]);
    expect(idempotent.json().results[0].status).toBe("applied");
  });

  it("stores health events with optional linkedExpenseId and breeding expected dates", async () => {
    const session = await registerOwner(ctx, "p7_health");
    const cattleId = crypto.randomUUID();
    const healthId = crypto.randomUUID();
    const breedId = crypto.randomUUID();

    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "cattle",
        op: "upsert",
        entityId: cattleId,
        expectedVersion: 0,
        payload: {
          tag: "H-1",
          gender: "FEMALE",
          status: "ACTIVE",
        },
      },
    ]);

    // Dates near "today" so alert lead windows fire (farm TZ Asia/Karachi).
    const today = new Date().toISOString().slice(0, 10);
    const dueSoon = today;
    const breedDate = "2026-01-15"; // expected calving ~2026-10-22 within calving lead

    const health = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "health_event",
        op: "upsert",
        entityId: healthId,
        expectedVersion: 0,
        payload: {
          cattleId,
          eventType: "VACCINATION",
          eventDate: "2026-09-01",
          title: "FMD booster",
          nextDueDate: dueSoon,
          followUpDate: dueSoon,
          treatmentCost: "500.00",
          linkedExpenseId: null,
        },
      },
    ]);
    expect(health.json().results[0].status).toBe("applied");

    const breed = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "breeding_event",
        op: "upsert",
        entityId: breedId,
        expectedVersion: 0,
        payload: {
          cattleId,
          eventType: "INSEMINATION",
          eventDate: breedDate,
          method: "AI",
        },
      },
    ]);
    expect(breed.json().results[0].status).toBe("applied");
    const entity = breed.json().results[0].record as {
      expectedCalvingDate: string;
      pregnancyCheckDueDate: string;
    };
    expect(entity.expectedCalvingDate).toBe(expectedCalvingDate(breedDate, 280));
    expect(entity.pregnancyCheckDueDate).toBe(pregnancyCheckDueDate(breedDate, 30));

    const alerts = await ctx.app.inject({
      method: "GET",
      url: "/v1/alerts",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(alerts.statusCode).toBe(200);
    const alertBody = alerts.json() as {
      alerts: Array<{ alertKey: string; type: string }>;
    };
    const keys = alertBody.alerts.map((a) => a.alertKey);
    expect(keys.some((k) => k.startsWith("vacc_or_due:"))).toBe(true);
    expect(
      keys.some(
        (k) =>
          k.startsWith("calving:") ||
          k.startsWith("pregcheck:") ||
          k.startsWith("followup:"),
      ),
    ).toBe(true);

    const dismissKey = keys.find((k) => k.startsWith("vacc_or_due:"))!;
    const dismissed = await ctx.app.inject({
      method: "POST",
      url: "/v1/alerts/status",
      headers: { authorization: `Bearer ${session.accessToken}` },
      payload: { alertKey: dismissKey, status: "DISMISSED" },
    });
    expect(dismissed.statusCode).toBe(200);

    const again = await ctx.app.inject({
      method: "GET",
      url: "/v1/alerts",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    const againKeys = (again.json() as { alerts: Array<{ alertKey: string }> })
      .alerts.map((a) => a.alertKey);
    expect(againKeys).not.toContain(dismissKey);

    const prefs = await ctx.app.inject({
      method: "PATCH",
      url: "/v1/alerts/preferences",
      headers: { authorization: `Bearer ${session.accessToken}` },
      payload: { gestationDays: 283, productionDropThreshold: "0.25" },
    });
    expect(prefs.statusCode).toBe(200);
    expect(prefs.json().preferences).toMatchObject({ gestationDays: 283 });
  });

  it("rejects care mutations without feedEdit for restricted employee", async () => {
    const owner = await registerOwner(ctx, "p7_perm");
    await ctx.db
      .update(farmMemberships)
      .set({
        role: "EMPLOYEE",
        permissions: {
          ...defaultEmployeePermissions(),
          feedEdit: false,
          healthEdit: false,
          breedingEdit: false,
        },
      })
      .where(eq(farmMemberships.id, owner.membership.id));

    const denied = await push(ctx, owner.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "feed_type",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: { name: "X", category: "GENERAL", unit: "kg", status: "ACTIVE" },
      },
    ]);
    expect(denied.json().results[0].status).toBe("rejected");
  });

  it("uploads cattle photo only after versioned row exists and serves protected GET", async () => {
    const session = await registerOwner(ctx, "p7_photo");
    const cattleId = crypto.randomUUID();
    const created = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "cattle",
        op: "upsert",
        entityId: cattleId,
        expectedVersion: 0,
        payload: { tag: "P-1", gender: "FEMALE", status: "ACTIVE" },
      },
    ]);
    expect(created.json().results[0].status).toBe("applied");
    const version = created.json().results[0].version as number;

    const tinyPng = Buffer.from(
      "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==",
      "base64",
    ).toString("base64");

    const upload = await ctx.app.inject({
      method: "POST",
      url: `/v1/cattle/${cattleId}/photo`,
      headers: { authorization: `Bearer ${session.accessToken}` },
      payload: {
        contentType: "image/png",
        dataBase64: tinyPng,
        expectedVersion: version,
      },
    });
    expect(upload.statusCode).toBe(200);
    expect(upload.json().cattle.photoObjectKey).toBeTruthy();

    const get = await ctx.app.inject({
      method: "GET",
      url: `/v1/cattle/${cattleId}/photo`,
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(get.statusCode).toBe(200);
    expect(get.headers["content-type"]).toMatch(/image\/png/);

    const other = await registerOwner(ctx, "p7_photo_other");
    const blocked = await ctx.app.inject({
      method: "GET",
      url: `/v1/cattle/${cattleId}/photo`,
      headers: { authorization: `Bearer ${other.accessToken}` },
    });
    expect(blocked.statusCode).toBeGreaterThanOrEqual(400);
  });
});
