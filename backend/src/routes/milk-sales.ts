import type { FastifyInstance } from "fastify";
import { z } from "zod";
import type { Database } from "../db/client.js";
import { MilkSaleService } from "../services/milk-sale-service.js";

export async function registerMilkSaleRoutes(
  app: FastifyInstance,
  db: Database,
) {
  const service = new MilkSaleService(db);

  app.get(
    "/v1/milk-sales",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          customerId: z.string().uuid().optional(),
          fromDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          toDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          includeVoided: z
            .enum(["true", "false"])
            .optional()
            .transform((v) => v === "true"),
        })
        .parse(request.query);

      const result = await service.list({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        customerId: query.customerId,
        fromDate: query.fromDate,
        toDate: query.toDate,
        includeVoided: query.includeVoided,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/milk-sales/monthly/:yearMonth",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z
        .object({ yearMonth: z.string().regex(/^\d{4}-\d{2}$/) })
        .parse(request.params);

      const result = await service.monthlyOverview({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        yearMonth: params.yearMonth,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/milk-sales/:saleId",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z
        .object({ saleId: z.string().uuid() })
        .parse(request.params);

      const result = await service.get({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        saleId: params.saleId,
      });
      return reply.send(result);
    },
  );
}
