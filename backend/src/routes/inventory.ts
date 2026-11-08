import type { FastifyInstance } from "fastify";
import { z } from "zod";
import type { Database } from "../db/client.js";
import { InventoryService } from "../services/inventory-service.js";

export async function registerInventoryRoutes(
  app: FastifyInstance,
  db: Database,
) {
  const service = new InventoryService(db);

  app.get(
    "/v1/inventory/categories",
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
    "/v1/inventory/items",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          categoryId: z.string().uuid().optional(),
          includeInactive: z
            .enum(["true", "false"])
            .optional()
            .transform((v) => v === "true"),
        })
        .parse(request.query);
      const result = await service.listItems({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        categoryId: query.categoryId,
        includeInactive: query.includeInactive,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/inventory/items/:itemId/movements",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z
        .object({ itemId: z.string().uuid() })
        .parse(request.params);
      const query = z
        .object({
          includeVoided: z
            .enum(["true", "false"])
            .optional()
            .transform((v) => v === "true"),
        })
        .parse(request.query);
      const result = await service.listItemMovements({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        itemId: params.itemId,
        includeVoided: query.includeVoided,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/inventory/alerts/low-stock",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const result = await service.listLowStockAlerts({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
      });
      return reply.send(result);
    },
  );
}
