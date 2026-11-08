import type { FastifyInstance } from "fastify";
import { z } from "zod";
import type { Database } from "../db/client.js";
import { FarmActivityService } from "../services/farm-activity-service.js";

const kindEnum = z.enum([
  "CARE_FEED",
  "CARE_MEDICATION",
  "LEGACY_FEED",
  "HEALTH",
  "BREEDING",
  "MILK_PRODUCTION",
  "INVENTORY",
]);

const statusEnum = z.enum(["ACTIVE", "VOIDED", "ALL"]);

export async function registerFarmActivityRoutes(
  app: FastifyInstance,
  db: Database,
) {
  const service = new FarmActivityService(db);

  app.get(
    "/v1/activities",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          fromDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          toDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          cattleId: z.string().uuid().optional(),
          createdByUserId: z.string().uuid().optional(),
          kind: kindEnum.optional(),
          status: statusEnum.optional(),
          includeVoided: z
            .enum(["true", "false"])
            .optional()
            .transform((v) => v === "true"),
          limit: z
            .string()
            .regex(/^\d+$/)
            .optional()
            .transform((v) => (v ? Number(v) : undefined)),
        })
        .parse(request.query);

      const result = await service.listFarmActivities({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        ...query,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/activities/daily-summary",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          date: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
        })
        .parse(request.query);
      const result = await service.dailySummary({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        date: query.date,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/cattle/:cattleId/timeline",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z.object({ cattleId: z.string().uuid() }).parse(request.params);
      const query = z
        .object({
          fromDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          toDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          includeVoided: z
            .enum(["true", "false"])
            .optional()
            .transform((v) => v === "true"),
          limit: z
            .string()
            .regex(/^\d+$/)
            .optional()
            .transform((v) => (v ? Number(v) : undefined)),
        })
        .parse(request.query);

      const result = await service.getCattleTimeline({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        cattleId: params.cattleId,
        ...query,
      });
      return reply.send(result);
    },
  );
}
