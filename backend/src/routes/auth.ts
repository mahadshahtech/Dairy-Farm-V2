import type { FastifyInstance } from "fastify";
import { z } from "zod";
import { forbidden } from "../lib/http-error.js";
import {
  JWT_AUDIENCE_ANDROID,
  JWT_AUDIENCE_WEB,
} from "../lib/jwt.js";
import {
  clearWebAuthCookies,
  readWebCookies,
  resolveClientAudience,
  sessionResponseForClient,
  setWebAuthCookies,
  wantsCookieSession,
} from "../lib/web-session.js";

const registerSchema = z.object({
  farmName: z.string().min(2).max(200),
  address: z.string().max(500).optional(),
  farmType: z.string().max(64).optional(),
  herdSizeEstimate: z.number().int().min(0).max(1_000_000).optional(),
  currencyCode: z.string().length(3).optional(),
  volumeUnit: z.string().min(1).max(16).optional(),
  defaultMilkRate: z
    .string()
    .regex(/^\d+(\.\d{1,2})?$/)
    .optional(),
  ownerFullName: z.string().min(2).max(200),
  email: z.string().email().optional(),
  phone: z.string().min(5).max(32).optional(),
  password: z.string().min(8).max(128),
  client: z.enum(["android", "web"]).optional(),
  cookieSession: z.boolean().optional(),
});

const loginSchema = z.object({
  identifier: z.string().min(3).max(320),
  password: z.string().min(1).max(128),
  membershipId: z.string().uuid().optional(),
  client: z.enum(["android", "web"]).optional(),
  cookieSession: z.boolean().optional(),
});

const refreshSchema = z.object({
  refreshToken: z.string().min(20).optional(),
  client: z.enum(["android", "web"]).optional(),
  cookieSession: z.boolean().optional(),
});

const logoutSchema = z.object({
  refreshToken: z.string().min(20).optional(),
  client: z.enum(["android", "web"]).optional(),
});

const changePasswordSchema = z.object({
  currentPassword: z.string().min(1).max(128),
  newPassword: z.string().min(8).max(128),
});

const forgotSchema = z.object({
  identifier: z.string().min(3).max(320),
});

const resetSchema = z.object({
  token: z.string().min(20),
  newPassword: z.string().min(8).max(128),
});

const switchFarmSchema = z.object({
  membershipId: z.string().uuid(),
  client: z.enum(["android", "web"]).optional(),
  cookieSession: z.boolean().optional(),
});

const authRateLimit = {
  config: {
    rateLimit: {
      max: 30,
      timeWindow: "15 minutes",
    },
  },
};

export async function registerAuthRoutes(app: FastifyInstance) {
  app.post("/v1/auth/register-farm", authRateLimit, async (request, reply) => {
    if (!app.env.ALLOW_PUBLIC_REGISTRATION) {
      throw forbidden("Public farm registration is disabled");
    }
    const body = registerSchema.parse(request.body);
    if (!body.email && !body.phone) {
      return reply.status(400).send({
        error: "bad_request",
        message: "Email or phone is required",
      });
    }
    const audience = resolveClientAudience(body.client);
    const cookieSession = wantsCookieSession(body.client, body.cookieSession);
    const session = await app.authService.registerFarm({
      ...body,
      userAgent: request.headers["user-agent"],
      audience,
    });
    let csrfToken: string | undefined;
    if (cookieSession) {
      csrfToken = setWebAuthCookies(reply, app.env, session);
    }
    return reply
      .status(201)
      .send(sessionResponseForClient(session, { cookieSession, csrfToken }));
  });

  app.post("/v1/auth/login", authRateLimit, async (request, reply) => {
    const body = loginSchema.parse(request.body);
    const audience = resolveClientAudience(body.client);
    const cookieSession = wantsCookieSession(body.client, body.cookieSession);
    const session = await app.authService.login({
      identifier: body.identifier,
      password: body.password,
      membershipId: body.membershipId,
      userAgent: request.headers["user-agent"],
      audience,
    });
    let csrfToken: string | undefined;
    if (cookieSession) {
      csrfToken = setWebAuthCookies(reply, app.env, session);
    }
    return reply.send(
      sessionResponseForClient(session, { cookieSession, csrfToken }),
    );
  });

  app.post("/v1/auth/refresh", authRateLimit, async (request, reply) => {
    const body = refreshSchema.parse(request.body ?? {});
    const cookies = readWebCookies(request);
    const refreshToken = body.refreshToken ?? cookies.refresh;
    if (!refreshToken) {
      return reply.status(400).send({
        error: "bad_request",
        message: "refreshToken is required",
      });
    }
    const audience = resolveClientAudience(body.client);
    const cookieSession = wantsCookieSession(body.client, body.cookieSession);
    const session = await app.authService.refresh({
      refreshToken,
      userAgent: request.headers["user-agent"],
      audience,
    });
    let csrfToken: string | undefined;
    if (cookieSession) {
      csrfToken = setWebAuthCookies(reply, app.env, session);
    }
    return reply.send(
      sessionResponseForClient(session, { cookieSession, csrfToken }),
    );
  });

  app.post("/v1/auth/logout", authRateLimit, async (request, reply) => {
    const body = logoutSchema.parse(request.body ?? {});
    const cookies = readWebCookies(request);
    const refreshToken = body.refreshToken ?? cookies.refresh;
    if (refreshToken) {
      await app.authService.logout(refreshToken);
    }
    if (body.client === "web" || cookies.refresh || cookies.access) {
      clearWebAuthCookies(reply, app.env);
    }
    return reply.status(204).send();
  });

  app.post(
    "/v1/auth/change-password",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const body = changePasswordSchema.parse(request.body);
      await app.authService.changePassword({
        userId: request.authUser.userId,
        currentPassword: body.currentPassword,
        newPassword: body.newPassword,
      });
      clearWebAuthCookies(reply, app.env);
      return reply.status(204).send();
    },
  );

  app.post("/v1/auth/forgot-password", authRateLimit, async (request, reply) => {
    const body = forgotSchema.parse(request.body);
    const result = await app.authService.requestPasswordReset(body.identifier);
    return reply.send(result);
  });

  app.post("/v1/auth/reset-password", authRateLimit, async (request, reply) => {
    const body = resetSchema.parse(request.body);
    await app.authService.resetPassword({
      token: body.token,
      newPassword: body.newPassword,
    });
    return reply.status(204).send();
  });

  /**
   * Switch active farm for the authenticated user.
   * Verifies membership server-side; issues a new session bound to that farm.
   */
  app.post(
    "/v1/auth/switch-farm",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const body = switchFarmSchema.parse(request.body);
      const audience =
        body.client === "web"
          ? JWT_AUDIENCE_WEB
          : (request.authUser.aud ?? JWT_AUDIENCE_ANDROID);
      const cookieSession = wantsCookieSession(body.client, body.cookieSession);
      const session = await app.authService.issueSessionForMembership({
        userId: request.authUser.userId,
        membershipId: body.membershipId,
        userAgent: request.headers["user-agent"],
        audience,
      });
      let csrfToken: string | undefined;
      if (cookieSession) {
        csrfToken = setWebAuthCookies(reply, app.env, session);
      }
      return reply.send(
        sessionResponseForClient(session, { cookieSession, csrfToken }),
      );
    },
  );
}
