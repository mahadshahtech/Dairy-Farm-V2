import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { AppContext } from "../src/app.js";
import { createTestApp, uniqueSuffix } from "./helpers.js";

type Session = {
  accessToken: string;
  refreshToken: string;
  user: { id: string; email: string | null; phone: string | null };
  farm: { id: string; name: string };
  membership: { id: string; role: string };
};

describe("Phase 1 authentication", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp();
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  it("registers owner + farm atomically and returns session", async () => {
    const suffix = uniqueSuffix();
    const response = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/register-farm",
      payload: {
        farmName: `Test Farm ${suffix}`,
        ownerFullName: "Ahmed Owner",
        email: `owner_${suffix}@example.com`,
        phone: `0300${String(Date.now()).slice(-7)}`,
        password: "SecurePass1",
        currencyCode: "PKR",
        defaultMilkRate: "170.00",
        herdSizeEstimate: 25,
      },
    });

    expect(response.statusCode).toBe(201);
    const body = response.json() as Session;
    expect(body.membership.role).toBe("OWNER");
    expect(body.farm.name).toContain("Test Farm");
    expect(body.accessToken).toBeTruthy();
    expect(body.refreshToken).toBeTruthy();

    const me = await ctx.app.inject({
      method: "GET",
      url: "/v1/me",
      headers: { authorization: `Bearer ${body.accessToken}` },
    });
    expect(me.statusCode).toBe(200);
    expect(me.json()).toMatchObject({
      membership: { role: "OWNER" },
      farm: { id: body.farm.id },
    });
  });

  it("rejects duplicate email registration", async () => {
    const suffix = uniqueSuffix();
    const email = `dup_${suffix}@example.com`;
    const payload = {
      farmName: `Dup Farm ${suffix}`,
      ownerFullName: "Dup Owner",
      email,
      password: "SecurePass1",
    };
    const first = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/register-farm",
      payload,
    });
    expect(first.statusCode).toBe(201);

    const second = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/register-farm",
      payload: { ...payload, farmName: `Other ${suffix}` },
    });
    expect(second.statusCode).toBe(409);
  });

  it("rejects invalid login credentials", async () => {
    const suffix = uniqueSuffix();
    const email = `login_${suffix}@example.com`;
    await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/register-farm",
      payload: {
        farmName: `Login Farm ${suffix}`,
        ownerFullName: "Login Owner",
        email,
        password: "SecurePass1",
      },
    });

    const bad = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/login",
      payload: { identifier: email, password: "WrongPass1" },
    });
    expect(bad.statusCode).toBe(401);
  });

  it("logs in with phone and rotates refresh tokens; detects reuse", async () => {
    const suffix = uniqueSuffix();
    const phoneLocal = `0312${String(Date.now()).slice(-7)}`;
    const reg = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/register-farm",
      payload: {
        farmName: `Phone Farm ${suffix}`,
        ownerFullName: "Phone Owner",
        phone: phoneLocal,
        password: "SecurePass1",
      },
    });
    expect(reg.statusCode).toBe(201);
    const session = reg.json() as Session;

    const login = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/login",
      payload: { identifier: phoneLocal, password: "SecurePass1" },
    });
    expect(login.statusCode).toBe(200);

    const firstRefresh = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/refresh",
      payload: { refreshToken: session.refreshToken },
    });
    expect(firstRefresh.statusCode).toBe(200);
    const rotated = firstRefresh.json() as Session;
    expect(rotated.refreshToken).not.toBe(session.refreshToken);

    const reuse = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/refresh",
      payload: { refreshToken: session.refreshToken },
    });
    expect(reuse.statusCode).toBe(401);

    const afterReuse = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/refresh",
      payload: { refreshToken: rotated.refreshToken },
    });
    expect(afterReuse.statusCode).toBe(401);
  });

  it("logout revokes refresh token", async () => {
    const suffix = uniqueSuffix();
    const reg = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/register-farm",
      payload: {
        farmName: `Logout Farm ${suffix}`,
        ownerFullName: "Logout Owner",
        email: `logout_${suffix}@example.com`,
        password: "SecurePass1",
      },
    });
    const session = reg.json() as Session;

    const logout = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/logout",
      payload: { refreshToken: session.refreshToken },
    });
    expect(logout.statusCode).toBe(204);

    const refresh = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/refresh",
      payload: { refreshToken: session.refreshToken },
    });
    expect(refresh.statusCode).toBe(401);
  });

  it("password reset token is single-use", async () => {
    const suffix = uniqueSuffix();
    const email = `reset_${suffix}@example.com`;
    await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/register-farm",
      payload: {
        farmName: `Reset Farm ${suffix}`,
        ownerFullName: "Reset Owner",
        email,
        password: "SecurePass1",
      },
    });

    const forgot = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/forgot-password",
      payload: { identifier: email },
    });
    expect(forgot.statusCode).toBe(200);
    const { devResetToken } = forgot.json() as { devResetToken?: string };
    expect(devResetToken).toBeTruthy();

    const reset = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/reset-password",
      payload: { token: devResetToken, newPassword: "NewSecure2" },
    });
    expect(reset.statusCode).toBe(204);

    const reuse = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/reset-password",
      payload: { token: devResetToken, newPassword: "AnotherPass3" },
    });
    expect(reuse.statusCode).toBe(400);

    const loginOld = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/login",
      payload: { identifier: email, password: "SecurePass1" },
    });
    expect(loginOld.statusCode).toBe(401);

    const loginNew = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/login",
      payload: { identifier: email, password: "NewSecure2" },
    });
    expect(loginNew.statusCode).toBe(200);
  });

  it("rejects public farm registration when ALLOW_PUBLIC_REGISTRATION=false", async () => {
    const gated = await createTestApp({ ALLOW_PUBLIC_REGISTRATION: "false" });
    await gated.app.ready();
    try {
      const suffix = uniqueSuffix();
      const response = await gated.app.inject({
        method: "POST",
        url: "/v1/auth/register-farm",
        payload: {
          farmName: `Blocked Farm ${suffix}`,
          ownerFullName: "Blocked Owner",
          email: `blocked_${suffix}@example.com`,
          password: "SecurePass1",
        },
      });
      expect(response.statusCode).toBe(403);
      expect(response.json()).toMatchObject({ error: "forbidden" });
    } finally {
      await gated.app.close();
      await gated.client.end({ timeout: 5 });
    }
  });

  it("omits reset tokens when DEV_EXPOSE_RESET_TOKEN=false", async () => {
    const locked = await createTestApp({
      DEV_EXPOSE_RESET_TOKEN: "false",
      ALLOW_PUBLIC_REGISTRATION: "true",
    });
    await locked.app.ready();
    try {
      const suffix = uniqueSuffix();
      const email = `noexpose_${suffix}@example.com`;
      await locked.app.inject({
        method: "POST",
        url: "/v1/auth/register-farm",
        payload: {
          farmName: `No Expose Farm ${suffix}`,
          ownerFullName: "No Expose Owner",
          email,
          password: "SecurePass1",
        },
      });

      const forgot = await locked.app.inject({
        method: "POST",
        url: "/v1/auth/forgot-password",
        payload: { identifier: email },
      });
      expect(forgot.statusCode).toBe(200);
      const body = forgot.json() as Record<string, unknown>;
      expect(body.devResetToken).toBeUndefined();
      expect(body.message).toBeTruthy();
    } finally {
      await locked.app.close();
      await locked.client.end({ timeout: 5 });
    }
  });

  it("rejects unauthorized access and enforces farm isolation", async () => {
    const a = uniqueSuffix();
    const b = uniqueSuffix();
    const farmA = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/register-farm",
      payload: {
        farmName: `Farm A ${a}`,
        ownerFullName: "Owner A",
        email: `a_${a}@example.com`,
        password: "SecurePass1",
      },
    });
    const farmB = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/register-farm",
      payload: {
        farmName: `Farm B ${b}`,
        ownerFullName: "Owner B",
        email: `b_${b}@example.com`,
        password: "SecurePass1",
      },
    });
    const sessionA = farmA.json() as Session;
    const sessionB = farmB.json() as Session;

    const unauth = await ctx.app.inject({ method: "GET", url: "/v1/me" });
    expect(unauth.statusCode).toBe(401);

    const cross = await ctx.app.inject({
      method: "GET",
      url: `/v1/farms/${sessionB.farm.id}`,
      headers: { authorization: `Bearer ${sessionA.accessToken}` },
    });
    expect(cross.statusCode).toBe(403);

    const own = await ctx.app.inject({
      method: "GET",
      url: `/v1/farms/${sessionA.farm.id}`,
      headers: { authorization: `Bearer ${sessionA.accessToken}` },
    });
    expect(own.statusCode).toBe(200);
  });
});
