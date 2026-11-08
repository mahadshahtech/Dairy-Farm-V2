import type { FastifyInstance } from "fastify";
import { z } from "zod";
import type { Database } from "../db/client.js";
import { FinanceService } from "../services/finance-service.js";

export async function registerFinanceRoutes(
  app: FastifyInstance,
  db: Database,
) {
  const service = new FinanceService(db);

  app.get(
    "/v1/finance/summary",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          fromDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          toDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          yearMonth: z.string().regex(/^\d{4}-\d{2}$/).optional(),
          includePrevious: z
            .enum(["true", "false"])
            .optional()
            .transform((v) => v !== "false"),
        })
        .parse(request.query);
      const result = await service.summary({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        fromDate: query.fromDate,
        toDate: query.toDate,
        yearMonth: query.yearMonth,
        includePrevious: query.includePrevious,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/finance/pnl",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          fromDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          toDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          yearMonth: z.string().regex(/^\d{4}-\d{2}$/).optional(),
        })
        .parse(request.query);
      const result = await service.pnl({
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

  app.get(
    "/v1/finance/expenses-breakdown",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          fromDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
          toDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/),
        })
        .parse(request.query);
      const result = await service.expensesBreakdown({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        fromDate: query.fromDate,
        toDate: query.toDate,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/finance/trends",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          months: z.coerce.number().int().min(1).max(24).optional(),
        })
        .parse(request.query);
      const result = await service.trends({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        months: query.months,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/finance/dashboard",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          date: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
        })
        .parse(request.query);
      const result = await service.dashboardBundle({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        date: query.date,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/finance/daily",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          date: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
        })
        .parse(request.query);
      const result = await service.daily({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        date: query.date,
      });
      return reply.send(result);
    },
  );
}
