import type { FastifyInstance } from "fastify";
import { z } from "zod";
import type { AppEnv } from "../config/env.js";
import type { Database } from "../db/client.js";
import { MonthClosingService } from "../services/month-closing-service.js";

const ym = z.string().regex(/^\d{4}-\d{2}$/);

export async function registerMonthClosingRoutes(
  app: FastifyInstance,
  db: Database,
  env?: AppEnv,
) {
  const service = new MonthClosingService(db);

  app.get(
    "/v1/month-closing/months",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          months: z.coerce.number().int().min(1).max(36).optional(),
        })
        .parse(request.query);
      const result = await service.listMonths({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        months: query.months,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/month-closing/months/:yearMonth",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z.object({ yearMonth: ym }).parse(request.params);
      const result = await service.getMonth({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        yearMonth: params.yearMonth,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/month-closing/months/:yearMonth/preview",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z.object({ yearMonth: ym }).parse(request.params);
      const result = await service.previewClose({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        yearMonth: params.yearMonth,
      });
      return reply.send(result);
    },
  );

  app.post(
    "/v1/month-closing/months/:yearMonth/close",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z.object({ yearMonth: ym }).parse(request.params);
      const body = z
        .object({
          overrideMissingAcks: z.boolean().optional(),
          overrideReason: z.string().min(8).max(2000).optional(),
        })
        .parse(request.body ?? {});
      const result = await service.closeMonth({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        yearMonth: params.yearMonth,
        overrideMissingAcks: body.overrideMissingAcks,
        overrideReason: body.overrideReason,
        requestId: request.id,
        closureMode: "MANUAL",
      });
      return reply.status(201).send(result);
    },
  );

  app.post(
    "/v1/month-closing/months/:yearMonth/reopen",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z.object({ yearMonth: ym }).parse(request.params);
      const body = z
        .object({ reason: z.string().min(8).max(2000) })
        .parse(request.body);
      const result = await service.reopenMonth({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        yearMonth: params.yearMonth,
        reason: body.reason,
        requestId: request.id,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/month-closing/months/:yearMonth/snapshots",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z.object({ yearMonth: ym }).parse(request.params);
      const result = await service.listSnapshots({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        yearMonth: params.yearMonth,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/month-closing/months/:yearMonth/snapshots/:version",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z
        .object({
          yearMonth: ym,
          version: z.coerce.number().int().positive(),
        })
        .parse(request.params);
      const result = await service.getSnapshot({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        yearMonth: params.yearMonth,
        version: params.version,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/month-closing/events",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          yearMonth: ym.optional(),
          limit: z.coerce.number().int().min(1).max(200).optional(),
        })
        .parse(request.query);
      const result = await service.listEvents({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        yearMonth: query.yearMonth,
        limit: query.limit,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/month-closing/settings",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const result = await service.getSettings({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
      });
      return reply.send(result);
    },
  );

  app.patch(
    "/v1/month-closing/settings",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const body = z
        .object({
          autoCloseEnabled: z.boolean().optional(),
          graceDays: z.number().int().min(0).max(31).optional(),
          requireDeviceAcks: z.boolean().optional(),
          deviceStalenessHours: z.number().int().min(24).max(720).optional(),
        })
        .parse(request.body ?? {});
      const result = await service.updateSettings({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        ...body,
      });
      return reply.send(result);
    },
  );

  app.post(
    "/v1/month-closing/process-auto-close",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      if (env?.CRON_SECRET) {
        const provided = request.headers["x-dairyfarm-cron-secret"];
        if (provided !== env.CRON_SECRET) {
          return reply.code(401).send({
            error: "unauthorized",
            message: "Invalid or missing cron secret",
          });
        }
      } else if (env?.NODE_ENV === "production") {
        return reply.code(503).send({
          error: "misconfigured",
          message:
            "CRON_SECRET must be configured in production before process-auto-close is usable",
        });
      }
      const result = await service.processAutoClose({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        requestId: request.id,
      });
      return reply.send(result);
    },
  );

  app.post(
    "/v1/month-closing/device-ack",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const body = z
        .object({
          deviceId: z.string().min(8).max(64),
          yearMonth: ym,
          pendingOpsCount: z.number().int().min(0).max(100_000).optional(),
          unresolvedConflicts: z.number().int().min(0).max(100_000).optional(),
          label: z.string().max(120).nullable().optional(),
        })
        .parse(request.body);
      const result = await service.acknowledgeDevice({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        deviceId: body.deviceId,
        yearMonth: body.yearMonth,
        pendingOpsCount: body.pendingOpsCount,
        unresolvedConflicts: body.unresolvedConflicts,
        label: body.label,
      });
      return reply.send(result);
    },
  );
}
