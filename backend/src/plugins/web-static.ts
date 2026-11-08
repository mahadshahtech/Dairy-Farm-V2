import { existsSync } from "node:fs";
import path from "node:path";
import fastifyStatic from "@fastify/static";
import type { FastifyInstance } from "fastify";

const API_PREFIXES = ["/v1", "/live", "/ready", "/health"];

function isApiPath(urlPath: string): boolean {
  const pathname = urlPath.split("?")[0] ?? urlPath;
  return API_PREFIXES.some(
    (prefix) => pathname === prefix || pathname.startsWith(`${prefix}/`),
  );
}

/**
 * Serve Vite `web/dist` from the same origin as `/v1` (cookie/CSRF safe).
 * Only enabled when WEB_STATIC_ROOT points at an existing directory.
 */
export async function registerWebStatic(
  app: FastifyInstance,
  webStaticRoot: string | undefined,
): Promise<boolean> {
  if (!webStaticRoot) return false;
  const root = path.resolve(webStaticRoot);
  if (!existsSync(root)) {
    app.log.warn({ root }, "WEB_STATIC_ROOT does not exist; skipping static UI");
    return false;
  }

  await app.register(fastifyStatic, {
    root,
    wildcard: false,
    // Prefer index.html for directory requests; SPA fallback handled below.
    index: ["index.html"],
  });

  app.setNotFoundHandler(async (request, reply) => {
    if (request.method === "GET" && !isApiPath(request.url)) {
      return reply.sendFile("index.html");
    }
    return reply.status(404).send({
      error: "not_found",
      message: "Not found",
    });
  });

  app.log.info({ root }, "Serving web UI from WEB_STATIC_ROOT");
  return true;
}
