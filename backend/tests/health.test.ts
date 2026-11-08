import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { AppContext } from "../src/app.js";
import { createTestApp } from "./helpers.js";

describe("Phase 0/1 health", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp();
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  it("returns ok when database is reachable", async () => {
    const response = await ctx.app.inject({
      method: "GET",
      url: "/health",
    });

    expect(response.statusCode).toBe(200);
    const body = response.json() as {
      status: string;
      service: string;
      phase: number;
      checks: { database: string };
    };
    expect(body.status).toBe("ok");
    expect(body.service).toBe("dairyfarm-api");
    expect(body.phase).toBe(12);
    expect(body.checks.database).toBe("up");
  });

  it("exposes live and ready probes", async () => {
    const live = await ctx.app.inject({ method: "GET", url: "/live" });
    expect(live.statusCode).toBe(200);
    expect(live.json().status).toBe("ok");

    const ready = await ctx.app.inject({ method: "GET", url: "/ready" });
    expect(ready.statusCode).toBe(200);
    expect(ready.json().status).toBe("ready");
    expect(ready.json().checks.database).toBe("up");
  });

  it("exposes root metadata", async () => {
    const response = await ctx.app.inject({
      method: "GET",
      url: "/",
    });
    expect(response.statusCode).toBe(200);
    expect(response.json()).toMatchObject({
      name: "DairyFarm API",
      phase: 13,
      version: "0.14.0",
    });
  });
});

describe("env validation", () => {
  it("rejects missing DATABASE_URL", async () => {
    const { loadAppEnv: load } = await import("../src/config/env.js");
    expect(() =>
      load({
        NODE_ENV: "test",
        HOST: "127.0.0.1",
        PORT: "3010",
        LOG_LEVEL: "silent",
        JWT_ACCESS_SECRET: "x".repeat(32),
        JWT_REFRESH_SECRET: "y".repeat(32),
      } as NodeJS.ProcessEnv),
    ).toThrow(/DATABASE_URL/);
  });
});
