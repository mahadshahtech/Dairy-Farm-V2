import { and, eq } from "drizzle-orm";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { AppContext } from "../src/app.js";
import { farmMemberships } from "../src/db/schema/index.js";
import { createTestApp, uniqueSuffix } from "./helpers.js";

type Session = {
  accessToken: string;
  refreshToken: string;
  user: { id: string };
  farm: { id: string };
  membership: { id: string; role: string };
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

describe("Phase 2 sync", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp();
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  it("pushes sync_probe once and dedupes duplicate operationId", async () => {
    const session = await registerOwner(ctx, "sync_push");
    const operationId = crypto.randomUUID();
    const entityId = crypto.randomUUID();

    const first = await ctx.app.inject({
      method: "POST",
      url: "/v1/sync/push",
      headers: { authorization: `Bearer ${session.accessToken}` },
      payload: {
        operations: [
          {
            operationId,
            entityType: "sync_probe",
            op: "upsert",
            entityId,
            expectedVersion: 0,
            payload: { title: "Offline note", body: "saved locally" },
          },
        ],
      },
    });
    expect(first.statusCode).toBe(200);
    const firstBody = first.json() as {
      results: Array<{ status: string; version: number }>;
    };
    expect(firstBody.results[0]?.status).toBe("applied");
    expect(firstBody.results[0]?.version).toBe(1);

    const dup = await ctx.app.inject({
      method: "POST",
      url: "/v1/sync/push",
      headers: { authorization: `Bearer ${session.accessToken}` },
      payload: {
        operations: [
          {
            operationId,
            entityType: "sync_probe",
            op: "upsert",
            entityId,
            expectedVersion: 0,
            payload: { title: "Offline note", body: "saved locally" },
          },
        ],
      },
    });
    expect(dup.statusCode).toBe(200);
    expect(dup.json().results[0].status).toBe("duplicate");
    expect(dup.json().results[0].version).toBe(1);
  });

  it("pull returns only the authenticated farm changes and advances cursor", async () => {
    const a = await registerOwner(ctx, "pull_a");
    const b = await registerOwner(ctx, "pull_b");

    await ctx.app.inject({
      method: "POST",
      url: "/v1/sync/push",
      headers: { authorization: `Bearer ${a.accessToken}` },
      payload: {
        operations: [
          {
            operationId: crypto.randomUUID(),
            entityType: "sync_probe",
            op: "upsert",
            entityId: crypto.randomUUID(),
            expectedVersion: 0,
            payload: { title: "Farm A note" },
          },
        ],
      },
    });
    await ctx.app.inject({
      method: "POST",
      url: "/v1/sync/push",
      headers: { authorization: `Bearer ${b.accessToken}` },
      payload: {
        operations: [
          {
            operationId: crypto.randomUUID(),
            entityType: "sync_probe",
            op: "upsert",
            entityId: crypto.randomUUID(),
            expectedVersion: 0,
            payload: { title: "Farm B note" },
          },
        ],
      },
    });

    const pullA = await ctx.app.inject({
      method: "GET",
      url: "/v1/sync/pull?cursor=0&limit=50",
      headers: { authorization: `Bearer ${a.accessToken}` },
    });
    expect(pullA.statusCode).toBe(200);
    const bodyA = pullA.json() as {
      changes: Array<{ payload: { title?: string } }>;
      nextCursor: number;
    };
    expect(bodyA.changes.length).toBeGreaterThanOrEqual(1);
    expect(bodyA.changes.every((c) => c.payload?.title !== "Farm B note")).toBe(
      true,
    );
    expect(bodyA.nextCursor).toBeGreaterThan(0);

    const pullAgain = await ctx.app.inject({
      method: "GET",
      url: `/v1/sync/pull?cursor=${bodyA.nextCursor}&limit=50`,
      headers: { authorization: `Bearer ${a.accessToken}` },
    });
    expect(pullAgain.json().changes).toEqual([]);
    expect(pullAgain.json().nextCursor).toBe(bodyA.nextCursor);
  });

  it("detects optimistic concurrency conflicts without overwriting", async () => {
    const session = await registerOwner(ctx, "conflict");
    const entityId = crypto.randomUUID();

    await ctx.app.inject({
      method: "POST",
      url: "/v1/sync/push",
      headers: { authorization: `Bearer ${session.accessToken}` },
      payload: {
        operations: [
          {
            operationId: crypto.randomUUID(),
            entityType: "sync_probe",
            op: "upsert",
            entityId,
            expectedVersion: 0,
            payload: { title: "v1" },
          },
        ],
      },
    });

    const conflicted = await ctx.app.inject({
      method: "POST",
      url: "/v1/sync/push",
      headers: { authorization: `Bearer ${session.accessToken}` },
      payload: {
        operations: [
          {
            operationId: crypto.randomUUID(),
            entityType: "sync_probe",
            op: "upsert",
            entityId,
            expectedVersion: 0,
            payload: { title: "stale client" },
          },
        ],
      },
    });
    expect(conflicted.statusCode).toBe(200);
    const result = conflicted.json().results[0];
    expect(result.status).toBe("conflict");
    expect(result.code).toBe("version_conflict");
    expect(result.serverVersion).toBe(1);
  });

  it("rejects unsupported entity types and unauthorized push", async () => {
    const session = await registerOwner(ctx, "reject");
    const badEntity = await ctx.app.inject({
      method: "POST",
      url: "/v1/sync/push",
      headers: { authorization: `Bearer ${session.accessToken}` },
      payload: {
        operations: [
          {
            operationId: crypto.randomUUID(),
            entityType: "not_a_real_entity",
            op: "upsert",
            entityId: crypto.randomUUID(),
            payload: { title: "nope" },
          },
        ],
      },
    });
    expect(badEntity.statusCode).toBe(200);
    expect(badEntity.json().results[0].status).toBe("rejected");
    expect(badEntity.json().results[0].code).toBe("unsupported_entity");

    const unauth = await ctx.app.inject({
      method: "POST",
      url: "/v1/sync/push",
      payload: {
        operations: [
          {
            operationId: crypto.randomUUID(),
            entityType: "sync_probe",
            op: "upsert",
            entityId: crypto.randomUUID(),
            expectedVersion: 0,
            payload: { title: "x" },
          },
        ],
      },
    });
    expect(unauth.statusCode).toBe(401);
  });

  it("rejects push after membership revocation", async () => {
    const session = await registerOwner(ctx, "revoked");
    await ctx.db
      .update(farmMemberships)
      .set({ status: "DISABLED", disabledAt: new Date() })
      .where(
        and(
          eq(farmMemberships.id, session.membership.id),
          eq(farmMemberships.farmId, session.farm.id),
        ),
      );

    const response = await ctx.app.inject({
      method: "POST",
      url: "/v1/sync/push",
      headers: { authorization: `Bearer ${session.accessToken}` },
      payload: {
        operations: [
          {
            operationId: crypto.randomUUID(),
            entityType: "sync_probe",
            op: "upsert",
            entityId: crypto.randomUUID(),
            expectedVersion: 0,
            payload: { title: "should fail" },
          },
        ],
      },
    });
    expect(response.statusCode).toBe(401);
  });
});
