import { and, asc, desc, eq, gte, inArray, isNull, lte } from "drizzle-orm";
import type { Database } from "../db/client.js";
import {
  careActivities,
  careActivityLines,
} from "../db/schema/index.js";
import { notFound } from "../lib/http-error.js";
import { requireActiveMembership } from "./membership-guard.js";
import type { PermissionSubject } from "./permissions.js";
import { serializeCareActivity } from "./sync-serializers.js";

function canViewFeed(m: PermissionSubject): boolean {
  return (
    m.role === "OWNER" ||
    Boolean(m.permissions.feedEdit) ||
    Boolean(m.permissions.cattleView)
  );
}

function canViewHealth(m: PermissionSubject): boolean {
  return (
    m.role === "OWNER" ||
    Boolean(m.permissions.healthEdit) ||
    Boolean(m.permissions.cattleView)
  );
}

export class CareActivityService {
  constructor(private readonly db: Database) {}

  async listActivities(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    fromDate?: string;
    toDate?: string;
    cattleId?: string;
    activityType?: string;
    includeVoided?: boolean;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    const typeFilter = params.activityType?.toUpperCase();
    const allowedTypes: string[] = [];
    if (typeFilter === "FEED") {
      if (!canViewFeed(membership)) {
        throw notFound("Care activity not found");
      }
      allowedTypes.push("FEED");
    } else if (typeFilter === "MEDICATION") {
      if (!canViewHealth(membership)) {
        throw notFound("Care activity not found");
      }
      allowedTypes.push("MEDICATION");
    } else {
      if (canViewFeed(membership)) allowedTypes.push("FEED");
      if (canViewHealth(membership)) allowedTypes.push("MEDICATION");
      if (allowedTypes.length === 0) {
        throw notFound("Care activity not found");
      }
    }

    const conditions = [
      eq(careActivities.farmId, params.farmId),
      inArray(careActivities.activityType, allowedTypes),
    ];
    if (!params.includeVoided) {
      conditions.push(isNull(careActivities.voidedAt));
      conditions.push(isNull(careActivities.deletedAt));
    }
    if (params.fromDate) {
      conditions.push(gte(careActivities.businessDate, params.fromDate));
    }
    if (params.toDate) {
      conditions.push(lte(careActivities.businessDate, params.toDate));
    }
    if (params.cattleId) {
      const lineRows = await this.db
        .select({ activityId: careActivityLines.activityId })
        .from(careActivityLines)
        .where(
          and(
            eq(careActivityLines.farmId, params.farmId),
            eq(careActivityLines.cattleId, params.cattleId),
            isNull(careActivityLines.deletedAt),
          ),
        );
      const activityIds = [...new Set(lineRows.map((r) => r.activityId))];
      if (activityIds.length === 0) {
        return { activities: [] };
      }
      conditions.push(inArray(careActivities.id, activityIds));
    }

    const rows = await this.db
      .select()
      .from(careActivities)
      .where(and(...conditions))
      .orderBy(desc(careActivities.businessDate), desc(careActivities.createdAt));

    const activities = await Promise.all(
      rows.map(async (activity) => {
        const lines = await this.db
          .select()
          .from(careActivityLines)
          .where(eq(careActivityLines.activityId, activity.id))
          .orderBy(asc(careActivityLines.sortOrder), asc(careActivityLines.createdAt));
        return serializeCareActivity(activity, lines);
      }),
    );

    return { activities };
  }

  async getActivity(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    activityId: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    const [activity] = await this.db
      .select()
      .from(careActivities)
      .where(
        and(
          eq(careActivities.id, params.activityId),
          eq(careActivities.farmId, params.farmId),
        ),
      )
      .limit(1);
    if (!activity) {
      throw notFound("Care activity not found");
    }
    if (activity.activityType === "FEED" && !canViewFeed(membership)) {
      throw notFound("Care activity not found");
    }
    if (activity.activityType === "MEDICATION" && !canViewHealth(membership)) {
      throw notFound("Care activity not found");
    }
    const lines = await this.db
      .select()
      .from(careActivityLines)
      .where(eq(careActivityLines.activityId, activity.id))
      .orderBy(asc(careActivityLines.sortOrder), asc(careActivityLines.createdAt));
    return { activity: serializeCareActivity(activity, lines) };
  }
}
