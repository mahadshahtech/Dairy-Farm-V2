import type { FastifyInstance } from "fastify";
import { and, eq, isNull } from "drizzle-orm";
import { z } from "zod";
import type { Database } from "../db/client.js";
import { farms } from "../db/schema/index.js";
import { badRequest, forbidden } from "../lib/http-error.js";
import { requireActiveMembership } from "../services/membership-guard.js";
import { assertCanEditFarmSettings } from "../services/permissions.js";
import { AuditService } from "../services/audit-service.js";

function serializeFarm(farm: typeof farms.$inferSelect) {
  return {
    id: farm.id,
    name: farm.name,
    address: farm.address,
    currencyCode: farm.currencyCode,
    volumeUnit: farm.volumeUnit,
    defaultMilkRate: farm.defaultMilkRate,
    herdSizeEstimate: farm.herdSizeEstimate,
    farmType: farm.farmType,
    timezone: farm.timezone,
    contactPhone: (farm.settings as Record<string, unknown> | null)?.contactPhone ?? null,
    contactEmail: (farm.settings as Record<string, unknown> | null)?.contactEmail ?? null,
  };
}

export async function registerMeRoutes(app: FastifyInstance, db: Database) {
  const audit = new AuditService(db);

  app.get(
    "/v1/me",
    { preHandler: [app.authenticate] },
    async (request) => {
      return app.authService.getMe(
        request.authUser.userId,
        request.authUser.membershipId,
      );
    },
  );

  /** ACTIVE farm memberships for the current user (farm switcher). */
  app.get(
    "/v1/me/memberships",
    { preHandler: [app.authenticate] },
    async (request) => {
      return app.authService.listMemberships(request.authUser.userId);
    },
  );

  /** Farm profile for the authenticated membership — enforces farm isolation. */
  app.get(
    "/v1/farm",
    { preHandler: [app.authenticate] },
    async (request) => {
      await requireActiveMembership(db, {
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
      });
      const farmId = request.authUser.farmId;
      const [farm] = await db
        .select()
        .from(farms)
        .where(and(eq(farms.id, farmId), isNull(farms.deletedAt)))
        .limit(1);

      if (!farm) throw forbidden("Farm not found");

      // Defense in depth: JWT farmId is the only farm this token may see
      if (farm.id !== request.authUser.farmId) {
        throw forbidden("Farm isolation violation");
      }

      return serializeFarm(farm);
    },
  );

  app.patch(
    "/v1/farm",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const membership = await requireActiveMembership(db, {
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
      });
      assertCanEditFarmSettings(membership);

      const body = z
        .object({
          name: z.string().trim().min(2).max(200).optional(),
          address: z.string().trim().max(2000).nullable().optional(),
          timezone: z.string().trim().min(3).max(64).optional(),
          currencyCode: z
            .string()
            .trim()
            .regex(/^[A-Z]{3}$/)
            .optional(),
          volumeUnit: z.string().trim().min(1).max(16).optional(),
          defaultMilkRate: z
            .string()
            .regex(/^\d+(\.\d{1,2})?$/)
            .nullable()
            .optional(),
          herdSizeEstimate: z.number().int().min(0).max(1_000_000).nullable().optional(),
          farmType: z.string().trim().max(64).nullable().optional(),
          contactPhone: z.string().trim().max(32).nullable().optional(),
          contactEmail: z.string().trim().email().max(320).nullable().optional(),
        })
        .parse(request.body ?? {});

      if (Object.keys(body).length === 0) {
        throw badRequest("No farm settings to update");
      }

      const [existing] = await db
        .select()
        .from(farms)
        .where(
          and(eq(farms.id, membership.farmId), isNull(farms.deletedAt)),
        )
        .limit(1);
      if (!existing) throw forbidden("Farm not found");

      const nextSettings: Record<string, unknown> = {
        ...(existing.settings as Record<string, unknown>),
      };
      if (body.contactPhone !== undefined) {
        nextSettings.contactPhone = body.contactPhone;
      }
      if (body.contactEmail !== undefined) {
        nextSettings.contactEmail = body.contactEmail;
      }

      const [updated] = await db
        .update(farms)
        .set({
          name: body.name ?? existing.name,
          address: body.address !== undefined ? body.address : existing.address,
          timezone: body.timezone ?? existing.timezone,
          currencyCode: body.currencyCode ?? existing.currencyCode,
          volumeUnit: body.volumeUnit ?? existing.volumeUnit,
          defaultMilkRate:
            body.defaultMilkRate !== undefined
              ? body.defaultMilkRate
              : existing.defaultMilkRate,
          herdSizeEstimate:
            body.herdSizeEstimate !== undefined
              ? body.herdSizeEstimate
              : existing.herdSizeEstimate,
          farmType: body.farmType !== undefined ? body.farmType : existing.farmType,
          settings: nextSettings,
          updatedAt: new Date(),
        })
        .where(eq(farms.id, membership.farmId))
        .returning();

      await audit.append({
        farmId: membership.farmId,
        actorUserId: membership.userId,
        actorMembershipId: membership.id,
        action: "farm.settings_updated",
        entityType: "farm",
        entityId: membership.farmId,
        before: {
          name: existing.name,
          timezone: existing.timezone,
          currencyCode: existing.currencyCode,
        },
        after: {
          name: updated.name,
          timezone: updated.timezone,
          currencyCode: updated.currencyCode,
        },
        requestId: request.id,
      });

      return reply.send({ farm: serializeFarm(updated) });
    },
  );

  /** Explicit isolation probe used by tests — rejects mismatched farmId query. */
  app.get(
    "/v1/farms/:farmId",
    { preHandler: [app.authenticate] },
    async (request) => {
      const { farmId } = request.params as { farmId: string };
      if (farmId !== request.authUser.farmId) {
        throw forbidden("Access to this farm is not allowed");
      }
      const [farm] = await db
        .select()
        .from(farms)
        .where(and(eq(farms.id, farmId), isNull(farms.deletedAt)))
        .limit(1);
      if (!farm) throw forbidden("Farm not found");
      return { id: farm.id, name: farm.name };
    },
  );
}
