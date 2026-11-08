import type { FastifyReply, FastifyRequest } from "fastify";
import { z } from "zod";
import type { Database } from "../db/client.js";
import { SyncService } from "../services/sync-service.js";
import type { SyncEntityType, SyncOpResult } from "../services/sync-types.js";

const mutateBodySchema = z.object({
  /** Client-supplied idempotency key; generated when omitted. */
  operationId: z.string().uuid().optional(),
  expectedVersion: z.number().int().nonnegative().nullable().optional(),
  payload: z.record(z.unknown()).optional(),
});

export function mapSyncResultToHttp(
  reply: FastifyReply,
  result: SyncOpResult,
): FastifyReply {
  if (result.status === "applied" || result.status === "duplicate") {
    return reply.status(200).send(result);
  }
  if (result.status === "conflict") {
    return reply.status(409).send(result);
  }
  // rejected — SyncOpResult uses a shared conflict|rejected variant, so narrow via `in`.
  const code = "code" in result ? String(result.code) : "rejected";
  const status =
    code === "forbidden" || code === "permission_denied"
      ? 403
      : code === "not_found"
        ? 404
        : code === "period_closed"
          ? 409
          : 400;
  return reply.status(status).send(result);
}

export async function pushRestMutation(params: {
  db: Database;
  request: FastifyRequest;
  reply: FastifyReply;
  entityType: SyncEntityType;
  op: "upsert" | "delete";
  entityId: string;
  body?: unknown;
}): Promise<FastifyReply> {
  const parsed = mutateBodySchema.parse(params.body ?? {});
  if (params.op === "upsert" && !parsed.payload) {
    return params.reply.status(400).send({
      error: "bad_request",
      message: "payload is required for upsert",
    });
  }

  const sync = new SyncService(params.db);
  const operationId = parsed.operationId ?? crypto.randomUUID();
  const { results } = await sync.push({
    userId: params.request.authUser.userId,
    farmId: params.request.authUser.farmId,
    membershipId: params.request.authUser.membershipId,
    operations: [
      {
        operationId,
        entityType: params.entityType,
        op: params.op,
        entityId: params.entityId,
        expectedVersion: parsed.expectedVersion,
        payload: parsed.payload,
      },
    ],
  });

  const result = results[0];
  if (!result) {
    return params.reply.status(500).send({
      error: "internal_error",
      message: "No sync result returned",
    });
  }
  return mapSyncResultToHttp(params.reply, result);
}
