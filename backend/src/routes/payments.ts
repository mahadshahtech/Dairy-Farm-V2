import type { FastifyInstance } from "fastify";
import { z } from "zod";
import type { Database } from "../db/client.js";
import { PaymentService } from "../services/payment-service.js";

export async function registerPaymentRoutes(
  app: FastifyInstance,
  db: Database,
) {
  const service = new PaymentService(db);

  app.get(
    "/v1/payments",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          customerId: z.string().uuid(),
          includeVoided: z
            .enum(["true", "false"])
            .optional()
            .transform((v) => v === "true"),
        })
        .parse(request.query);

      const result = await service.listForCustomer({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        customerId: query.customerId,
        includeVoided: query.includeVoided,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/payments/:paymentId",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z
        .object({ paymentId: z.string().uuid() })
        .parse(request.params);

      const result = await service.get({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        paymentId: params.paymentId,
      });
      return reply.send(result);
    },
  );
}
