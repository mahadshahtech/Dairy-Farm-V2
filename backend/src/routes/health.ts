import type { FastifyInstance } from "fastify";
import { sql } from "drizzle-orm";
import type { Database } from "../db/client.js";

const SERVICE_VERSION = "0.13.0";
const SERVICE_PHASE = 12;

export async function registerHealthRoutes(
  app: FastifyInstance,
  db: Database,
) {
  /** Liveness — process is up (no DB required). */
  app.get("/live", async (_request, reply) => {
    return reply.send({
      status: "ok",
      service: "dairyfarm-api",
      version: SERVICE_VERSION,
      phase: SERVICE_PHASE,
      timestamp: new Date().toISOString(),
    });
  });

  /** Readiness — database must accept queries. */
  app.get("/ready", async (_request, reply) => {
    try {
      await db.execute(sql`select 1`);
      return reply.send({
        status: "ready",
        service: "dairyfarm-api",
        version: SERVICE_VERSION,
        phase: SERVICE_PHASE,
        checks: { database: "up" },
        timestamp: new Date().toISOString(),
      });
    } catch (error) {
      app.log.error({ err: error }, "Readiness database probe failed");
      return reply.status(503).send({
        status: "not_ready",
        service: "dairyfarm-api",
        version: SERVICE_VERSION,
        phase: SERVICE_PHASE,
        checks: { database: "down" },
        timestamp: new Date().toISOString(),
      });
    }
  });

  app.get("/health", async (_request, reply) => {
    let database: "up" | "down" = "down";
    try {
      await db.execute(sql`select 1`);
      database = "up";
    } catch (error) {
      app.log.error({ err: error }, "Health check database probe failed");
    }

    const payload = {
      status: database === "up" ? "ok" : "degraded",
      service: "dairyfarm-api",
      version: SERVICE_VERSION,
      phase: SERVICE_PHASE,
      timestamp: new Date().toISOString(),
      checks: {
        database,
      },
    };

    return reply.status(database === "up" ? 200 : 503).send(payload);
  });

  app.get("/v1/health", async (_request, reply) => {
    return reply.redirect("/health", 307);
  });
}
