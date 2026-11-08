import type { FastifyInstance } from "fastify";
import { z } from "zod";
import type { Database } from "../db/client.js";
import { ExpenseService } from "../services/expense-service.js";

export async function registerExpenseRoutes(
  app: FastifyInstance,
  db: Database,
) {
  const service = new ExpenseService(db);

  app.get(
    "/v1/expense-categories",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          includeInactive: z
            .enum(["true", "false"])
            .optional()
            .transform((v) => v === "true"),
        })
        .parse(request.query);
      const result = await service.listCategories({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        includeInactive: query.includeInactive,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/expenses",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          categoryId: z.string().uuid().optional(),
          fromDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          toDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          includeVoided: z
            .enum(["true", "false"])
            .optional()
            .transform((v) => v === "true"),
        })
        .parse(request.query);
      const result = await service.listExpenses({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        categoryId: query.categoryId,
        fromDate: query.fromDate,
        toDate: query.toDate,
        includeVoided: query.includeVoided,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/expenses/monthly/:yearMonth",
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
    "/v1/expenses/:expenseId",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z
        .object({ expenseId: z.string().uuid() })
        .parse(request.params);
      const result = await service.getExpense({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        expenseId: params.expenseId,
      });
      return reply.send(result);
    },
  );

  app.post(
    "/v1/expenses/:expenseId/receipt",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z
        .object({ expenseId: z.string().uuid() })
        .parse(request.params);
      const body = z
        .object({
          contentType: z.string().min(3).max(128),
          dataBase64: z.string().min(1),
          expectedVersion: z.number().int().nonnegative(),
        })
        .parse(request.body);
      const result = await service.uploadReceipt({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        expenseId: params.expenseId,
        contentType: body.contentType,
        dataBase64: body.dataBase64,
        expectedVersion: body.expectedVersion,
      });
      return reply.send(result);
    },
  );
}
