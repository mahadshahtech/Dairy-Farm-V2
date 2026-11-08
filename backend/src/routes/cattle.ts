import type { FastifyInstance } from "fastify";
import { z } from "zod";
import type { Database } from "../db/client.js";
import { CattleService } from "../services/cattle-service.js";

export async function registerCattleRoutes(
  app: FastifyInstance,
  db: Database,
) {
  const service = new CattleService(db);

  app.get(
    "/v1/cattle",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          status: z.string().optional(),
          q: z.string().optional(),
          includeArchived: z
            .enum(["true", "false"])
            .optional()
            .transform((v) => v === "true"),
        })
        .parse(request.query);
      const result = await service.listCattle({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        status: query.status,
        q: query.q,
        includeArchived: query.includeArchived,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/cattle/:id",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z.object({ id: z.string().uuid() }).parse(request.params);
      const result = await service.getCattle({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        cattleId: params.id,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/cattle/:id/production",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z.object({ id: z.string().uuid() }).parse(request.params);
      const query = z
        .object({
          fromDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          toDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
        })
        .parse(request.query);
      const result = await service.listProductionForCattle({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        cattleId: params.id,
        fromDate: query.fromDate,
        toDate: query.toDate,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/production/daily",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          date: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
        })
        .parse(request.query);
      const result = await service.dailyProduction({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        date: query.date,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/production/monthly",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          yearMonth: z.string().regex(/^\d{4}-\d{2}$/).optional(),
        })
        .parse(request.query);
      const result = await service.monthlyProduction({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        yearMonth: query.yearMonth,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/production/analytics",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          fromDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          toDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          yearMonth: z.string().regex(/^\d{4}-\d{2}$/).optional(),
        })
        .parse(request.query);
      const result = await service.analytics({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        fromDate: query.fromDate,
        toDate: query.toDate,
        yearMonth: query.yearMonth,
      });
      return reply.send(result);
    },
  );

  app.post(
    "/v1/cattle/:id/photo",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z.object({ id: z.string().uuid() }).parse(request.params);
      const body = z
        .object({
          contentType: z.string().min(3).max(128),
          dataBase64: z.string().min(1),
          expectedVersion: z.number().int().nonnegative(),
        })
        .parse(request.body);
      const result = await service.uploadPhoto({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        cattleId: params.id,
        contentType: body.contentType,
        dataBase64: body.dataBase64,
        expectedVersion: body.expectedVersion,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/cattle/:id/photo",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z.object({ id: z.string().uuid() }).parse(request.params);
      const result = await service.getPhoto({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        cattleId: params.id,
      });
      return reply
        .header("Content-Type", result.contentType)
        .header("Cache-Control", "private, max-age=3600")
        .send(result.buffer);
    },
  );
}
