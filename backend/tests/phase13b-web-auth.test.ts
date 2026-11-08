import { afterAll, beforeAll, describe, expect, it } from "vitest";
import * as jose from "jose";
import type { AppContext } from "../src/app.js";
import {
  JWT_AUDIENCE_ANDROID,
  JWT_AUDIENCE_WEB,
  JWT_ISSUER,
  JWT_TOKEN_USE_ACCESS,
  verifyAccessToken,
} from "../src/lib/jwt.js";
import { WEB_COOKIE } from "../src/lib/cookies.js";
import { createTestApp, uniqueSuffix } from "./helpers.js";

function parseSetCookies(header: string | string[] | undefined): string[] {
  if (!header) return [];
  return Array.isArray(header) ? header : [header];
}

function cookieHeaderFromSetCookie(setCookies: string[]): string {
  return setCookies
    .map((c) => c.split(";")[0])
    .filter(Boolean)
    .join("; ");
}

describe("Phase 13B web auth, CSRF, farm switch", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp({
      CORS_ORIGINS: "http://localhost:5173",
      EMAIL_PROVIDER: "none",
      COOKIE_SECURE: "false",
    });
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  async function registerOwner() {
    const suffix = uniqueSuffix();
    const res = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/register-farm",
      payload: {
        farmName: `Web Farm ${suffix}`,
        ownerFullName: "Web Owner",
        email: `web_owner_${suffix}@example.com`,
        password: "SecurePass1",
        client: "web",
        cookieSession: true,
      },
    });
    expect(res.statusCode).toBe(201);
    return {
      body: res.json() as {
        accessToken: string;
        refreshToken: string;
        csrfToken?: string;
        user: { id: string; email: string };
        farm: { id: string };
        membership: { id: string };
      },
      setCookies: parseSetCookies(res.headers["set-cookie"]),
      email: `web_owner_${suffix}@example.com`,
      suffix,
    };
  }

  it("issues web-audience access tokens with tokenUse=access", async () => {
    const { body } = await registerOwner();
    const claims = await verifyAccessToken(ctx.env, body.accessToken);
    expect(claims.aud).toBe(JWT_AUDIENCE_WEB);
    const secret = new TextEncoder().encode(ctx.env.JWT_ACCESS_SECRET);
    const { payload } = await jose.jwtVerify(body.accessToken, secret, {
      issuer: JWT_ISSUER,
      audience: JWT_AUDIENCE_WEB,
    });
    expect(payload.tokenUse).toBe(JWT_TOKEN_USE_ACCESS);
  });

  it("keeps android audience by default for mobile login", async () => {
    const suffix = uniqueSuffix();
    const reg = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/register-farm",
      payload: {
        farmName: `Android Farm ${suffix}`,
        ownerFullName: "Android Owner",
        email: `android_${suffix}@example.com`,
        password: "SecurePass1",
      },
    });
    expect(reg.statusCode).toBe(201);
    const token = (reg.json() as { accessToken: string }).accessToken;
    const claims = await verifyAccessToken(ctx.env, token);
    expect(claims.aud).toBe(JWT_AUDIENCE_ANDROID);
  });

  it("rejects wrong issuer and wrong tokenUse", async () => {
    const secret = new TextEncoder().encode(ctx.env.JWT_ACCESS_SECRET);
    const badIss = await new jose.SignJWT({
      farmId: "x",
      membershipId: "y",
      role: "OWNER",
      tokenUse: JWT_TOKEN_USE_ACCESS,
    })
      .setProtectedHeader({ alg: "HS256", typ: "JWT" })
      .setSubject("u")
      .setIssuer("evil-issuer")
      .setAudience(JWT_AUDIENCE_WEB)
      .setExpirationTime("5m")
      .sign(secret);

    await expect(verifyAccessToken(ctx.env, badIss)).rejects.toBeTruthy();

    const badUse = await new jose.SignJWT({
      farmId: "x",
      membershipId: "y",
      role: "OWNER",
      tokenUse: "refresh",
    })
      .setProtectedHeader({ alg: "HS256", typ: "JWT" })
      .setSubject("u")
      .setIssuer(JWT_ISSUER)
      .setAudience(JWT_AUDIENCE_WEB)
      .setExpirationTime("5m")
      .sign(secret);

    await expect(verifyAccessToken(ctx.env, badUse)).rejects.toBeTruthy();
  });

  it("sets HttpOnly cookies and requires CSRF for cookie mutations", async () => {
    const { body, setCookies } = await registerOwner();
    expect(setCookies.some((c) => c.startsWith(`${WEB_COOKIE.access}=`))).toBe(
      true,
    );
    expect(setCookies.some((c) => c.includes("HttpOnly"))).toBe(true);
    expect(body.csrfToken).toBeTruthy();

    const cookie = cookieHeaderFromSetCookie(setCookies);
    const denied = await ctx.app.inject({
      method: "POST",
      url: "/v1/customers",
      headers: { cookie },
      payload: {
        payload: {
          name: "No CSRF Customer",
          status: "ACTIVE",
          defaultRate: "100.00",
        },
      },
    });
    expect(denied.statusCode).toBe(403);
    expect(denied.json()).toMatchObject({ error: "csrf_required" });

    const ok = await ctx.app.inject({
      method: "POST",
      url: "/v1/customers",
      headers: {
        cookie,
        "x-csrf-token": body.csrfToken!,
      },
      payload: {
        payload: {
          name: "CSRF Customer",
          status: "ACTIVE",
          defaultRate: "100.00",
        },
      },
    });
    expect([200, 201]).toContain(ok.statusCode);
    expect(ok.json()).toMatchObject({ status: "applied" });
  });

  it("lists memberships and switches farm with server-side verification", async () => {
    const { body } = await registerOwner();
    const list = await ctx.app.inject({
      method: "GET",
      url: "/v1/me/memberships",
      headers: { authorization: `Bearer ${body.accessToken}` },
    });
    expect(list.statusCode).toBe(200);
    const memberships = (
      list.json() as { memberships: Array<{ id: string; farm: { id: string } }> }
    ).memberships;
    expect(memberships.length).toBeGreaterThanOrEqual(1);
    expect(memberships[0]?.id).toBe(body.membership.id);

    const switchBad = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/switch-farm",
      headers: { authorization: `Bearer ${body.accessToken}` },
      payload: { membershipId: crypto.randomUUID(), client: "web" },
    });
    expect(switchBad.statusCode).toBe(401);

    const switched = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/switch-farm",
      headers: { authorization: `Bearer ${body.accessToken}` },
      payload: { membershipId: body.membership.id, client: "web" },
    });
    expect(switched.statusCode).toBe(200);
    const next = switched.json() as { farm: { id: string }; accessToken: string };
    expect(next.farm.id).toBe(body.farm.id);
    const claims = await verifyAccessToken(ctx.env, next.accessToken);
    expect(claims.aud).toBe(JWT_AUDIENCE_WEB);
    expect(claims.farmId).toBe(body.farm.id);
  });

  it("refreshes and logs out using refresh cookie", async () => {
    const { setCookies } = await registerOwner();
    const cookie = cookieHeaderFromSetCookie(setCookies);
    const refreshed = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/refresh",
      headers: { cookie },
      payload: { client: "web", cookieSession: true },
    });
    expect(refreshed.statusCode).toBe(200);
    expect(refreshed.json()).toMatchObject({ tokenType: "Bearer" });

    const logout = await ctx.app.inject({
      method: "POST",
      url: "/v1/auth/logout",
      headers: { cookie },
      payload: { client: "web" },
    });
    expect(logout.statusCode).toBe(204);
  });

  it("does not expose reset tokens when DEV_EXPOSE_RESET_TOKEN=false", async () => {
    const locked = await createTestApp({
      DEV_EXPOSE_RESET_TOKEN: "false",
      EMAIL_PROVIDER: "none",
    });
    await locked.app.ready();
    try {
      const suffix = uniqueSuffix();
      const email = `reset_hide_${suffix}@example.com`;
      await locked.app.inject({
        method: "POST",
        url: "/v1/auth/register-farm",
        payload: {
          farmName: `Hide ${suffix}`,
          ownerFullName: "Hide Owner",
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
      expect(forgot.json()).not.toHaveProperty("devResetToken");
    } finally {
      await locked.app.close();
      await locked.client.end({ timeout: 5 });
    }
  });
});
