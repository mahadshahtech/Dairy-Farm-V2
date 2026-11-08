import type { FastifyInstance } from "fastify";
import { z } from "zod";
import type { Database } from "../db/client.js";
import { MonthClosingService } from "../services/month-closing-service.js";
import { SyncService } from "../services/sync-service.js";

const pushSchema = z.object({
  operations: z
    .array(
      z.object({
        operationId: z.string().uuid(),
        entityType: z.string().min(1).max(64),
        op: z.enum(["upsert", "delete"]),
        entityId: z.string().uuid(),
        expectedVersion: z.number().int().nonnegative().nullable().optional(),
        payload: z.record(z.unknown()).optional(),
      }),
    )
    .min(1)
    .max(100),
});

async function touchHeartbeat(
  db: Database,
  request: {
    authUser: { userId: string; farmId: string; membershipId: string };
    headers: Record<string, unknown>;
  },
) {
  const deviceIdHeader = request.headers["x-device-id"];
  const deviceId =
    typeof deviceIdHeader === "string" ? deviceIdHeader.trim() : "";
  if (!deviceId) return;
  const labelHeader = request.headers["x-device-label"];
  const label = typeof labelHeader === "string" ? labelHeader : null;
  await new MonthClosingService(db).touchDeviceHeartbeat({
    farmId: request.authUser.farmId,
    membershipId: request.authUser.membershipId,
    userId: request.authUser.userId,
    deviceId,
    label,
  });
}

export async function registerSyncRoutes(app: FastifyInstance, db: Database) {
  const syncService = new SyncService(db);

  app.post(
    "/v1/sync/push",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      await touchHeartbeat(db, request);
      const body = pushSchema.parse(request.body);
      const result = await syncService.push({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        operations: body.operations,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/sync/pull",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      await touchHeartbeat(db, request);
      const query = z
        .object({
          cursor: z.coerce.number().int().nonnegative().default(0),
          limit: z.coerce.number().int().min(1).max(200).default(100),
        })
        .parse(request.query);

      const result = await syncService.pull({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        cursor: query.cursor,
        limit: query.limit,
      });
      return reply.send(result);
    },
  );
}
