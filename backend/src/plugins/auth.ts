import type { FastifyInstance, FastifyReply, FastifyRequest } from "fastify";
import type { AppEnv } from "../config/env.js";
import type { Database } from "../db/client.js";
import { assertCsrfMatch } from "../lib/csrf.js";
import { unauthorized } from "../lib/http-error.js";
import {
  verifyAccessToken,
  type AccessTokenClaims,
  type JwtAudience,
} from "../lib/jwt.js";
import { readWebCookies } from "../lib/web-session.js";
import { AuthService } from "../services/auth-service.js";
import { createEmailProvider } from "../services/email-service.js";

export type AuthUser = AccessTokenClaims & {
  userId: string;
};

export type AuthSource = "bearer" | "cookie";

declare module "fastify" {
  interface FastifyInstance {
    env: AppEnv;
    authService: AuthService;
    authenticate: (
      request: FastifyRequest,
      reply: FastifyReply,
    ) => Promise<void>;
  }
  interface FastifyRequest {
    authUser: AuthUser;
    authSource?: AuthSource;
  }
}

const MUTATING = new Set(["POST", "PUT", "PATCH", "DELETE"]);

export async function registerAuthPlugin(
  app: FastifyInstance,
  db: Database,
  env: AppEnv,
) {
  const authService = new AuthService(db, env, createEmailProvider(env));
  app.decorate("authService", authService);

  app.decorate(
    "authenticate",
    async (request: FastifyRequest, _reply: FastifyReply) => {
      const header = request.headers.authorization;
      let token: string | undefined;
      let source: AuthSource = "bearer";

      if (header?.startsWith("Bearer ")) {
        token = header.slice("Bearer ".length).trim();
        source = "bearer";
      } else {
        const cookies = readWebCookies(request);
        if (cookies.access) {
          token = cookies.access;
          source = "cookie";
        }
      }

      if (!token) throw unauthorized("Missing bearer token");

      try {
        const claims = await verifyAccessToken(env, token);
        request.authUser = {
          ...claims,
          userId: claims.sub,
        };
        request.authSource = source;
      } catch {
        throw unauthorized("Invalid or expired access token");
      }

      // Cookie-authenticated mutations require double-submit CSRF.
      if (source === "cookie" && MUTATING.has(request.method)) {
        const headerToken =
          typeof request.headers["x-csrf-token"] === "string"
            ? request.headers["x-csrf-token"]
            : undefined;
        const cookies = readWebCookies(request);
        assertCsrfMatch(headerToken, cookies.csrf);
      }
    },
  );
}

export function audienceFromAuthUser(
  authUser: AuthUser | undefined,
  fallback: JwtAudience,
): JwtAudience {
  return authUser?.aud ?? fallback;
}
