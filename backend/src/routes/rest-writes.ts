import type { FastifyInstance } from "fastify";
import { z } from "zod";
import type { Database } from "../db/client.js";
import { pushRestMutation } from "../lib/rest-sync.js";
import type { SyncEntityType } from "../services/sync-types.js";

type WriteSpec = {
  collectionPath: string;
  itemPath: string;
  entityType: SyncEntityType;
  /** When false, only item-level PATCH/DELETE (no collection POST). */
  allowCreate?: boolean;
};

const SPECS: WriteSpec[] = [
  {
    collectionPath: "/v1/customers",
    itemPath: "/v1/customers/:id",
    entityType: "customer",
  },
  {
    collectionPath: "/v1/milk-sales",
    itemPath: "/v1/milk-sales/:id",
    entityType: "milk_sale",
  },
  {
    collectionPath: "/v1/payments",
    itemPath: "/v1/payments/:id",
    entityType: "customer_payment",
  },
  {
    collectionPath: "/v1/expense-categories",
    itemPath: "/v1/expense-categories/:id",
    entityType: "expense_category",
  },
  {
    collectionPath: "/v1/expenses",
    itemPath: "/v1/expenses/:id",
    entityType: "expense",
  },
  {
    collectionPath: "/v1/cattle",
    itemPath: "/v1/cattle/:id",
    entityType: "cattle",
  },
  {
    collectionPath: "/v1/milk-productions",
    itemPath: "/v1/milk-productions/:id",
    entityType: "milk_production",
  },
  {
    collectionPath: "/v1/inventory/categories",
    itemPath: "/v1/inventory/categories/:id",
    entityType: "inventory_category",
  },
  {
    collectionPath: "/v1/inventory/items",
    itemPath: "/v1/inventory/items/:id",
    entityType: "inventory_item",
  },
  {
    collectionPath: "/v1/inventory/movements",
    itemPath: "/v1/inventory/movements/:id",
    entityType: "inventory_movement",
  },
  {
    collectionPath: "/v1/feed-types",
    itemPath: "/v1/feed-types/:id",
    entityType: "feed_type",
  },
  {
    collectionPath: "/v1/feed-consumptions",
    itemPath: "/v1/feed-consumptions/:id",
    entityType: "feed_consumption",
  },
  {
    collectionPath: "/v1/health-events",
    itemPath: "/v1/health-events/:id",
    entityType: "health_event",
  },
  {
    collectionPath: "/v1/breeding-events",
    itemPath: "/v1/breeding-events/:id",
    entityType: "breeding_event",
  },
  {
    collectionPath: "/v1/care/activities",
    itemPath: "/v1/care/activities/:id",
    entityType: "care_activity",
  },
];

const createSchema = z.object({
  id: z.string().uuid().optional(),
  operationId: z.string().uuid().optional(),
  expectedVersion: z.number().int().nonnegative().nullable().optional(),
  payload: z.record(z.unknown()),
});

/**
 * Thin REST write façades over SyncService.push — preserves Android sync rules,
 * idempotency receipts, RBAC, and period locks without duplicating domain logic.
 */
export async function registerRestWriteRoutes(
  app: FastifyInstance,
  db: Database,
) {
  for (const spec of SPECS) {
    if (spec.allowCreate !== false) {
      app.post(
        spec.collectionPath,
        { preHandler: [app.authenticate] },
        async (request, reply) => {
          const body = createSchema.parse(request.body);
          const entityId = body.id ?? crypto.randomUUID();
          return pushRestMutation({
            db,
            request,
            reply,
            entityType: spec.entityType,
            op: "upsert",
            entityId,
            body: {
              operationId: body.operationId,
              expectedVersion: body.expectedVersion ?? 0,
              payload: { ...body.payload, id: entityId },
            },
          });
        },
      );
    }

    app.patch(
      spec.itemPath,
      { preHandler: [app.authenticate] },
      async (request, reply) => {
        const { id } = z.object({ id: z.string().uuid() }).parse(request.params);
        return pushRestMutation({
          db,
          request,
          reply,
          entityType: spec.entityType,
          op: "upsert",
          entityId: id,
          body: request.body,
        });
      },
    );

    app.delete(
      spec.itemPath,
      { preHandler: [app.authenticate] },
      async (request, reply) => {
        const { id } = z.object({ id: z.string().uuid() }).parse(request.params);
        return pushRestMutation({
          db,
          request,
          reply,
          entityType: spec.entityType,
          op: "delete",
          entityId: id,
          body: request.body ?? {},
        });
      },
    );
  }
}
