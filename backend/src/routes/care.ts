import type { FastifyInstance } from "fastify";
import { z } from "zod";
import type { Database } from "../db/client.js";
import { AlertService } from "../services/alert-service.js";
import { CareActivityService } from "../services/care-activity-service.js";
import { CareService } from "../services/care-service.js";

export async function registerCareRoutes(app: FastifyInstance, db: Database) {
  const care = new CareService(db);
  const careActivities = new CareActivityService(db);
  const alerts = new AlertService(db);

  app.get(
    "/v1/care/activities",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          fromDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          toDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          cattleId: z.string().uuid().optional(),
          activityType: z.enum(["FEED", "MEDICATION"]).optional(),
          includeVoided: z
            .enum(["true", "false"])
            .optional()
            .transform((v) => v === "true"),
        })
        .parse(request.query);
      const result = await careActivities.listActivities({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        ...query,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/care/activities/:id",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z.object({ id: z.string().uuid() }).parse(request.params);
      const result = await careActivities.getActivity({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        activityId: params.id,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/feed-types",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const result = await care.listFeedTypes({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/feed-consumptions",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          cattleId: z.string().uuid().optional(),
          fromDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          toDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
        })
        .parse(request.query);
      const result = await care.listFeedConsumptions({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        ...query,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/feed-consumptions/monthly/:yearMonth",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z
        .object({ yearMonth: z.string().regex(/^\d{4}-\d{2}$/) })
        .parse(request.params);
      const result = await care.feedMonthlySummary({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        yearMonth: params.yearMonth,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/health-events",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({ cattleId: z.string().uuid().optional() })
        .parse(request.query);
      const result = await care.listHealthEvents({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        cattleId: query.cattleId,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/breeding-events",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({ cattleId: z.string().uuid().optional() })
        .parse(request.query);
      const result = await care.listBreedingEvents({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        cattleId: query.cattleId,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/alerts",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          includeDismissed: z
            .enum(["true", "false"])
            .optional()
            .transform((v) => v === "true"),
        })
        .parse(request.query);
      const result = await alerts.listAlerts({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        includeDismissed: query.includeDismissed,
      });
      return reply.send(result);
    },
  );

  app.post(
    "/v1/alerts/status",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const body = z
        .object({
          alertKey: z.string().min(1),
          status: z.enum(["UNREAD", "READ", "DISMISSED"]),
        })
        .parse(request.body);
      const result = await alerts.setAlertStatus({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        alertKey: body.alertKey,
        status: body.status,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/alerts/preferences",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const result = await alerts.getPreferences({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
      });
      return reply.send({ preferences: result });
    },
  );

  app.patch(
    "/v1/alerts/preferences",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const body = z
        .object({
          gestationDays: z.number().int().min(200).max(320).optional(),
          pregnancyCheckDaysAfterBreeding: z
            .number()
            .int()
            .min(14)
            .max(90)
            .optional(),
          heatCycleDays: z.number().int().min(14).max(35).optional(),
          vaccinationLeadDays: z.number().int().min(0).max(60).optional(),
          followUpLeadDays: z.number().int().min(0).max(30).optional(),
          calvingLeadDays: z.number().int().min(0).max(45).optional(),
          productionDropThreshold: z
            .string()
            .regex(/^\d+(\.\d+)?$/)
            .optional(),
          missingProductionLookbackDays: z
            .number()
            .int()
            .min(1)
            .max(14)
            .optional(),
          alertsEnabled: z.boolean().optional(),
        })
        .parse(request.body);
      const result = await alerts.updatePreferences({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        patch: body,
      });
      return reply.send({ preferences: result });
    },
  );
}
