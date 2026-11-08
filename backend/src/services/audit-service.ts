import { and, desc, eq, gte, lte } from "drizzle-orm";
import type { Database } from "../db/client.js";
import { farmAuditEvents } from "../db/schema/index.js";
import { requireActiveMembership } from "./membership-guard.js";
import { assertCanManageTeam } from "./permissions.js";

export type AuditWrite = {
  farmId: string;
  actorUserId: string | null;
  actorMembershipId: string | null;
  action: string;
  entityType: string;
  entityId?: string | null;
  before?: Record<string, unknown> | null;
  after?: Record<string, unknown> | null;
  operationId?: string | null;
  requestId?: string | null;
};

/** Strip secrets from audit payloads. */
export function sanitizeAuditPayload(
  value: Record<string, unknown> | null | undefined,
): Record<string, unknown> | null {
  if (!value) return null;
  const blocked = new Set([
    "password",
    "passwordHash",
    "token",
    "accessToken",
    "refreshToken",
    "tokenHash",
    "authorization",
  ]);
  const out: Record<string, unknown> = {};
  for (const [k, v] of Object.entries(value)) {
    if (blocked.has(k)) continue;
    out[k] = v;
  }
  return out;
}

export class AuditService {
  constructor(private readonly db: Database) {}

  async append(event: AuditWrite): Promise<void> {
    await this.db.insert(farmAuditEvents).values({
      id: crypto.randomUUID(),
      farmId: event.farmId,
      actorUserId: event.actorUserId,
      actorMembershipId: event.actorMembershipId,
      action: event.action,
      entityType: event.entityType,
      entityId: event.entityId ?? null,
      before: sanitizeAuditPayload(event.before ?? null),
      after: sanitizeAuditPayload(event.after ?? null),
      operationId: event.operationId ?? null,
      requestId: event.requestId ?? null,
    });
  }

  async list(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    fromDate?: string;
    toDate?: string;
    limit?: number;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanManageTeam(membership);

    const limit = Math.min(Math.max(params.limit ?? 50, 1), 200);
    const conditions = [eq(farmAuditEvents.farmId, membership.farmId)];
    if (params.fromDate) {
      conditions.push(
        gte(farmAuditEvents.createdAt, new Date(`${params.fromDate}T00:00:00.000Z`)),
      );
    }
    if (params.toDate) {
      conditions.push(
        lte(farmAuditEvents.createdAt, new Date(`${params.toDate}T23:59:59.999Z`)),
      );
    }

    const rows = await this.db
      .select()
      .from(farmAuditEvents)
      .where(and(...conditions))
      .orderBy(desc(farmAuditEvents.createdAt))
      .limit(limit);

    return {
      events: rows.map((r) => ({
        id: r.id,
        action: r.action,
        entityType: r.entityType,
        entityId: r.entityId,
        actorUserId: r.actorUserId,
        actorMembershipId: r.actorMembershipId,
        before: r.before,
        after: r.after,
        operationId: r.operationId,
        requestId: r.requestId,
        createdAt: r.createdAt.toISOString(),
      })),
    };
  }
}
