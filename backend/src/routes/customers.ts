import type { FastifyInstance } from "fastify";
import { z } from "zod";
import type { Database } from "../db/client.js";
import { CustomerService } from "../services/customer-service.js";

export async function registerCustomerRoutes(
  app: FastifyInstance,
  db: Database,
) {
  const service = new CustomerService(db);

  app.get(
    "/v1/customers",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          q: z.string().max(200).optional(),
          status: z.enum(["ACTIVE", "INACTIVE", "ALL"]).optional(),
        })
        .parse(request.query);

      const result = await service.list({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        q: query.q,
        status: query.status,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/customers/:customerId",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z
        .object({ customerId: z.string().uuid() })
        .parse(request.params);

      const result = await service.get({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        customerId: params.customerId,
      });
      return reply.send(result);
    },
  );
}
