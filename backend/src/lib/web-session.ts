import type { FastifyReply, FastifyRequest } from "fastify";
import type { AppEnv } from "../config/env.js";
import type { AuthSession } from "../services/auth-service.js";
import {
  parseCookieHeader,
  serializeCookie,
  WEB_COOKIE,
} from "./cookies.js";
import { generateCsrfToken } from "./csrf.js";
import {
  JWT_AUDIENCE_ANDROID,
  JWT_AUDIENCE_WEB,
  type JwtAudience,
} from "./jwt.js";

export function resolveClientAudience(
  client: string | undefined,
): JwtAudience {
  return client === "web" ? JWT_AUDIENCE_WEB : JWT_AUDIENCE_ANDROID;
}

export function wantsCookieSession(
  client: string | undefined,
  cookieSession: boolean | undefined,
): boolean {
  if (cookieSession === false) return false;
  if (cookieSession === true) return true;
  return client === "web";
}

export function appendSetCookie(reply: FastifyReply, cookie: string): void {
  const existing = reply.getHeader("Set-Cookie");
  if (!existing) {
    reply.header("Set-Cookie", cookie);
    return;
  }
  if (Array.isArray(existing)) {
    reply.header("Set-Cookie", [...existing, cookie]);
    return;
  }
  reply.header("Set-Cookie", [String(existing), cookie]);
}

export function clearWebAuthCookies(reply: FastifyReply, env: AppEnv): void {
  const base = {
    path: "/",
    secure: env.COOKIE_SECURE,
    sameSite: "Lax" as const,
    maxAge: 0,
  };
  appendSetCookie(
    reply,
    serializeCookie(WEB_COOKIE.access, "", { ...base, httpOnly: true }),
  );
  appendSetCookie(
    reply,
    serializeCookie(WEB_COOKIE.refresh, "", { ...base, httpOnly: true }),
  );
  appendSetCookie(
    reply,
    serializeCookie(WEB_COOKIE.csrf, "", { ...base, httpOnly: false }),
  );
}

export function setWebAuthCookies(
  reply: FastifyReply,
  env: AppEnv,
  session: AuthSession,
): string {
  const csrf = generateCsrfToken();
  const secure = env.COOKIE_SECURE;
  appendSetCookie(
    reply,
    serializeCookie(WEB_COOKIE.access, session.accessToken, {
      httpOnly: true,
      secure,
      sameSite: "Lax",
      path: "/",
      maxAge: session.expiresIn,
    }),
  );
  appendSetCookie(
    reply,
    serializeCookie(WEB_COOKIE.refresh, session.refreshToken, {
      httpOnly: true,
      secure,
      sameSite: "Lax",
      path: "/",
      maxAge: env.REFRESH_TOKEN_TTL_SECONDS,
    }),
  );
  appendSetCookie(
    reply,
    serializeCookie(WEB_COOKIE.csrf, csrf, {
      httpOnly: false,
      secure,
      sameSite: "Lax",
      path: "/",
      maxAge: env.REFRESH_TOKEN_TTL_SECONDS,
    }),
  );
  return csrf;
}

export function readWebCookies(request: FastifyRequest): {
  access?: string;
  refresh?: string;
  csrf?: string;
} {
  const cookies = parseCookieHeader(request.headers.cookie);
  return {
    access: cookies[WEB_COOKIE.access],
    refresh: cookies[WEB_COOKIE.refresh],
    csrf: cookies[WEB_COOKIE.csrf],
  };
}

export function sessionResponseForClient(
  session: AuthSession,
  opts: { cookieSession: boolean; csrfToken?: string },
): AuthSession & { csrfToken?: string } {
  if (!opts.cookieSession) return session;
  // Cookie session: still return access token for SPA memory option, but refresh
  // remains primarily in HttpOnly cookie. Include csrfToken for the first paint.
  return {
    ...session,
    ...(opts.csrfToken ? { csrfToken: opts.csrfToken } : {}),
  };
}
