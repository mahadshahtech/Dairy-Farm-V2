import type { FastifyInstance } from "fastify";
import type { AppEnv } from "../config/env.js";

/** Lightweight secure headers without an extra dependency. */
export async function registerSecurityHeaders(
  app: FastifyInstance,
  env: AppEnv,
) {
  app.addHook("onSend", async (_request, reply, payload) => {
    reply.header("X-Content-Type-Options", "nosniff");
    reply.header("X-Frame-Options", "DENY");
    reply.header("Referrer-Policy", "no-referrer");
    reply.header(
      "Permissions-Policy",
      "camera=(), microphone=(), geolocation=()",
    );
    if (env.NODE_ENV === "production") {
      reply.header(
        "Strict-Transport-Security",
        "max-age=31536000; includeSubDomains",
      );
    }
    return payload;
  });
}
