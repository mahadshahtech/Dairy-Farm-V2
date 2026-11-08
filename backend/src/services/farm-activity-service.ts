import { and, desc, eq, gte, inArray, isNull, lte, ne } from "drizzle-orm";
import type { Database } from "../db/client.js";
import {
  breedingEvents,
  careActivities,
  careActivityLines,
  cattle,
  farmMemberships,
  farms,
  feedConsumptions,
  feedTypes,
  healthEvents,
  inventoryItems,
  inventoryMovements,
  milkProductions,
  users,
} from "../db/schema/index.js";
import { farmLocalDate } from "../lib/farm-dates.js";
import { notFound } from "../lib/http-error.js";
import { requireActiveMembership } from "./membership-guard.js";
import type { PermissionSubject } from "./permissions.js";
import { assertCanViewCattle } from "./permissions.js";

export type FarmActivityKind =
  | "CARE_FEED"
  | "CARE_MEDICATION"
  | "LEGACY_FEED"
  | "HEALTH"
  | "BREEDING"
  | "MILK_PRODUCTION"
  | "INVENTORY";

export type FarmActivityStatus = "ACTIVE" | "VOIDED";

export type FarmActivityItem = {
  id: string;
  kind: FarmActivityKind;
  sourceId: string;
  lineId: string | null;
  title: string;
  summary: string;
  cattleId: string | null;
  cattleTag: string | null;
  cattleName: string | null;
  itemId: string | null;
  itemName: string | null;
  quantity: string | null;
  unit: string | null;
  qtyBase: string | null;
  dosageNote: string | null;
  movementType: string | null;
  notes: string | null;
  /** When the farm activity happened (ISO), if known. */
  occurredAt: string | null;
  /** Business/calendar date in farm terms (YYYY-MM-DD). */
  occurredDate: string;
  /** Farm-timezone display of occurredAt (or date-only). */
  occurredAtDisplay: string;
  createdAt: string;
  createdAtDisplay: string;
  updatedAt: string;
  updatedAtDisplay: string;
  createdByUserId: string | null;
  createdByName: string | null;
  status: FarmActivityStatus;
  voidedAt: string | null;
  timezone: string;
};

function canViewFeedAct(m: PermissionSubject): boolean {
  return m.role === "OWNER" || Boolean(m.permissions.feedEdit) || Boolean(m.permissions.cattleView);
}

function canViewHealthAct(m: PermissionSubject): boolean {
  return m.role === "OWNER" || Boolean(m.permissions.healthEdit) || Boolean(m.permissions.cattleView);
}

function canViewBreedingAct(m: PermissionSubject): boolean {
  return (
    m.role === "OWNER" ||
    Boolean(m.permissions.breedingEdit) ||
    Boolean(m.permissions.cattleView)
  );
}

function canViewProductionAct(m: PermissionSubject): boolean {
  return (
    m.role === "OWNER" ||
    Boolean(m.permissions.cattleView) ||
    Boolean(m.permissions.cattleEdit) ||
    Boolean(m.permissions.productionEdit)
  );
}

function canViewInventoryAct(m: PermissionSubject): boolean {
  return (
    m.role === "OWNER" ||
    Boolean(m.permissions.inventoryView) ||
    Boolean(m.permissions.inventoryEdit) ||
    Boolean(m.permissions.inventoryAdjust)
  );
}

/** Who may open the farm activity feed at all. */
export function canViewFarmActivity(m: PermissionSubject): boolean {
  return (
    canViewFeedAct(m) ||
    canViewHealthAct(m) ||
    canViewBreedingAct(m) ||
    canViewProductionAct(m) ||
    canViewInventoryAct(m)
  );
}

function formatInFarmTz(instant: Date, timeZone: string): string {
  try {
    return new Intl.DateTimeFormat("en-GB", {
      timeZone,
      year: "numeric",
      month: "short",
      day: "2-digit",
      hour: "2-digit",
      minute: "2-digit",
      hour12: false,
    }).format(instant);
  } catch {
    return instant.toISOString();
  }
}

function dateOnlyDisplay(ymd: string, timeZone: string): string {
  // Keep YYYY-MM-DD readable; append TZ label for clarity.
  return `${ymd} (${timeZone})`;
}

function sortKey(item: FarmActivityItem): string {
  const occurred = item.occurredAt ?? `${item.occurredDate}T00:00:00.000Z`;
  return `${occurred}|${item.createdAt}|${item.id}`;
}

export class FarmActivityService {
  constructor(private readonly db: Database) {}

  async listFarmActivities(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    fromDate?: string;
    toDate?: string;
    cattleId?: string;
    createdByUserId?: string;
    kind?: FarmActivityKind;
    status?: FarmActivityStatus | "ALL";
    includeVoided?: boolean;
    limit?: number;
  }): Promise<{ timezone: string; activities: FarmActivityItem[] }> {
    const membership = await requireActiveMembership(this.db, params);
    if (!canViewFarmActivity(membership)) {
      throw notFound("Farm activity not found");
    }

    const [farm] = await this.db
      .select({ timezone: farms.timezone })
      .from(farms)
      .where(eq(farms.id, params.farmId))
      .limit(1);
    const timezone = farm?.timezone ?? "Asia/Karachi";

    const includeVoided =
      params.includeVoided === true || params.status === "VOIDED" || params.status === "ALL";
    const statusFilter = params.status === "ALL" ? undefined : params.status;

    const items = await this.collectActivities({
      farmId: params.farmId,
      timezone,
      membership,
      fromDate: params.fromDate,
      toDate: params.toDate,
      cattleId: params.cattleId,
      includeVoided,
      kinds: params.kind ? [params.kind] : undefined,
    });

    let filtered = items;
    if (params.createdByUserId) {
      filtered = filtered.filter((a) => a.createdByUserId === params.createdByUserId);
    }
    if (statusFilter === "ACTIVE") {
      filtered = filtered.filter((a) => a.status === "ACTIVE");
    } else if (statusFilter === "VOIDED") {
      filtered = filtered.filter((a) => a.status === "VOIDED");
    }

    filtered.sort((a, b) => (sortKey(a) < sortKey(b) ? 1 : sortKey(a) > sortKey(b) ? -1 : 0));
    const limit = Math.min(Math.max(params.limit ?? 200, 1), 500);
    return { timezone, activities: filtered.slice(0, limit) };
  }

  async getCattleTimeline(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    cattleId: string;
    fromDate?: string;
    toDate?: string;
    includeVoided?: boolean;
    limit?: number;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewCattle(membership);

    const [cow] = await this.db
      .select()
      .from(cattle)
      .where(and(eq(cattle.id, params.cattleId), eq(cattle.farmId, params.farmId)))
      .limit(1);
    if (!cow || cow.deletedAt) {
      throw notFound("Cattle not found");
    }

    const result = await this.listFarmActivities({
      ...params,
      cattleId: params.cattleId,
      status: params.includeVoided ? "ALL" : "ACTIVE",
      includeVoided: params.includeVoided,
    });

    return {
      cattle: {
        id: cow.id,
        tag: cow.tag,
        name: cow.name,
      },
      timezone: result.timezone,
      activities: result.activities,
    };
  }

  async dailySummary(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    date?: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    if (!canViewFarmActivity(membership)) {
      throw notFound("Farm activity not found");
    }

    const [farm] = await this.db
      .select({ timezone: farms.timezone })
      .from(farms)
      .where(eq(farms.id, params.farmId))
      .limit(1);
    const timezone = farm?.timezone ?? "Asia/Karachi";
    const date = params.date ?? farmLocalDate(timezone);

    const { activities } = await this.listFarmActivities({
      ...params,
      fromDate: date,
      toDate: date,
      status: "ACTIVE",
      limit: 500,
    });

    type Agg = { itemId: string; itemName: string; qtyBase: string; unit: string; lines: number };
    const feedMap = new Map<string, Agg>();
    const medMap = new Map<string, Agg>();
    const counts: Record<string, number> = {};

    for (const a of activities) {
      counts[a.kind] = (counts[a.kind] ?? 0) + 1;
      if (
        (a.kind === "CARE_FEED" || a.kind === "CARE_MEDICATION") &&
        a.itemId &&
        a.qtyBase
      ) {
        const map = a.kind === "CARE_FEED" ? feedMap : medMap;
        const prev = map.get(a.itemId);
        const add = Number(a.qtyBase);
        if (prev) {
          prev.qtyBase = (Number(prev.qtyBase) + add).toFixed(3);
          prev.lines += 1;
        } else {
          map.set(a.itemId, {
            itemId: a.itemId,
            itemName: a.itemName ?? "Item",
            qtyBase: Number(a.qtyBase).toFixed(3),
            unit: a.unit ?? "",
            lines: 1,
          });
        }
      }
    }

    const employeeIds = [
      ...new Set(activities.map((a) => a.createdByUserId).filter(Boolean)),
    ] as string[];

    return {
      date,
      timezone,
      counts,
      feedConsumption: [...feedMap.values()],
      medicationConsumption: [...medMap.values()],
      employeeCount: employeeIds.length,
      activityCount: activities.length,
    };
  }

  private async collectActivities(params: {
    farmId: string;
    timezone: string;
    membership: PermissionSubject;
    fromDate?: string;
    toDate?: string;
    cattleId?: string;
    includeVoided: boolean;
    kinds?: FarmActivityKind[];
  }): Promise<FarmActivityItem[]> {
    const { farmId, timezone, membership } = params;
    const want = (k: FarmActivityKind) => !params.kinds || params.kinds.includes(k);
    const out: FarmActivityItem[] = [];

    const nameByUser = await this.loadUserNames(farmId);
    const cattleById = await this.loadCattleMap(farmId);
    const itemById = await this.loadItemMap(farmId);

    if (want("CARE_FEED") || want("CARE_MEDICATION")) {
      if (
        (want("CARE_FEED") && canViewFeedAct(membership)) ||
        (want("CARE_MEDICATION") && canViewHealthAct(membership))
      ) {
        out.push(
          ...(await this.loadCareLines({
            farmId,
            timezone,
            nameByUser,
            cattleById,
            itemById,
            fromDate: params.fromDate,
            toDate: params.toDate,
            cattleId: params.cattleId,
            includeVoided: params.includeVoided,
            allowFeed: canViewFeedAct(membership),
            allowMed: canViewHealthAct(membership),
            kinds: params.kinds,
          })),
        );
      }
    }

    if (want("LEGACY_FEED") && canViewFeedAct(membership)) {
      out.push(
        ...(await this.loadLegacyFeed({
          farmId,
          timezone,
          nameByUser,
          cattleById,
          fromDate: params.fromDate,
          toDate: params.toDate,
          cattleId: params.cattleId,
          includeVoided: params.includeVoided,
        })),
      );
    }

    if (want("HEALTH") && canViewHealthAct(membership)) {
      out.push(
        ...(await this.loadHealth({
          farmId,
          timezone,
          nameByUser,
          cattleById,
          fromDate: params.fromDate,
          toDate: params.toDate,
          cattleId: params.cattleId,
          includeVoided: params.includeVoided,
        })),
      );
    }

    if (want("BREEDING") && canViewBreedingAct(membership)) {
      out.push(
        ...(await this.loadBreeding({
          farmId,
          timezone,
          nameByUser,
          cattleById,
          fromDate: params.fromDate,
          toDate: params.toDate,
          cattleId: params.cattleId,
          includeVoided: params.includeVoided,
        })),
      );
    }

    if (want("MILK_PRODUCTION") && canViewProductionAct(membership)) {
      out.push(
        ...(await this.loadMilk({
          farmId,
          timezone,
          nameByUser,
          cattleById,
          fromDate: params.fromDate,
          toDate: params.toDate,
          cattleId: params.cattleId,
          includeVoided: params.includeVoided,
        })),
      );
    }

    if (want("INVENTORY") && canViewInventoryAct(membership) && !params.cattleId) {
      out.push(
        ...(await this.loadInventoryMoves({
          farmId,
          timezone,
          nameByUser,
          itemById,
          fromDate: params.fromDate,
          toDate: params.toDate,
          includeVoided: params.includeVoided,
        })),
      );
    }

    return out;
  }

  private async loadUserNames(farmId: string): Promise<Map<string, string>> {
    const rows = await this.db
      .select({ id: users.id, fullName: users.fullName })
      .from(farmMemberships)
      .innerJoin(users, eq(users.id, farmMemberships.userId))
      .where(eq(farmMemberships.farmId, farmId));
    return new Map(rows.map((r) => [r.id, r.fullName]));
  }

  private async loadCattleMap(farmId: string) {
    const rows = await this.db
      .select({ id: cattle.id, tag: cattle.tag, name: cattle.name })
      .from(cattle)
      .where(and(eq(cattle.farmId, farmId), isNull(cattle.deletedAt)));
    return new Map(rows.map((r) => [r.id, r]));
  }

  private async loadItemMap(farmId: string) {
    const rows = await this.db
      .select({ id: inventoryItems.id, name: inventoryItems.name, baseUnit: inventoryItems.baseUnit })
      .from(inventoryItems)
      .where(and(eq(inventoryItems.farmId, farmId), isNull(inventoryItems.deletedAt)));
    return new Map(rows.map((r) => [r.id, r]));
  }

  private baseItem(
    timezone: string,
    partial: Omit<
      FarmActivityItem,
      | "occurredAtDisplay"
      | "createdAtDisplay"
      | "updatedAtDisplay"
      | "timezone"
    > & { occurredAtDate?: Date | null; createdAtDate: Date; updatedAtDate: Date },
  ): FarmActivityItem {
    const occurredDisplay = partial.occurredAtDate
      ? formatInFarmTz(partial.occurredAtDate, timezone)
      : dateOnlyDisplay(partial.occurredDate, timezone);
    return {
      id: partial.id,
      kind: partial.kind,
      sourceId: partial.sourceId,
      lineId: partial.lineId,
      title: partial.title,
      summary: partial.summary,
      cattleId: partial.cattleId,
      cattleTag: partial.cattleTag,
      cattleName: partial.cattleName,
      itemId: partial.itemId,
      itemName: partial.itemName,
      quantity: partial.quantity,
      unit: partial.unit,
      qtyBase: partial.qtyBase,
      dosageNote: partial.dosageNote,
      movementType: partial.movementType,
      notes: partial.notes,
      occurredAt: partial.occurredAt,
      occurredDate: partial.occurredDate,
      occurredAtDisplay: occurredDisplay,
      createdAt: partial.createdAt,
      createdAtDisplay: formatInFarmTz(partial.createdAtDate, timezone),
      updatedAt: partial.updatedAt,
      updatedAtDisplay: formatInFarmTz(partial.updatedAtDate, timezone),
      createdByUserId: partial.createdByUserId,
      createdByName: partial.createdByName,
      status: partial.status,
      voidedAt: partial.voidedAt,
      timezone,
    };
  }

  private async loadCareLines(params: {
    farmId: string;
    timezone: string;
    nameByUser: Map<string, string>;
    cattleById: Map<string, { id: string; tag: string; name: string | null }>;
    itemById: Map<string, { id: string; name: string; baseUnit: string }>;
    fromDate?: string;
    toDate?: string;
    cattleId?: string;
    includeVoided: boolean;
    allowFeed: boolean;
    allowMed: boolean;
    kinds?: FarmActivityKind[];
  }): Promise<FarmActivityItem[]> {
    const typeList: string[] = [];
    if (params.allowFeed && (!params.kinds || params.kinds.includes("CARE_FEED"))) {
      typeList.push("FEED");
    }
    if (params.allowMed && (!params.kinds || params.kinds.includes("CARE_MEDICATION"))) {
      typeList.push("MEDICATION");
    }
    if (typeList.length === 0) return [];

    const conditions = [
      eq(careActivities.farmId, params.farmId),
      inArray(careActivities.activityType, typeList),
    ];
    if (!params.includeVoided) {
      conditions.push(isNull(careActivities.voidedAt));
      conditions.push(isNull(careActivities.deletedAt));
    }
    if (params.fromDate) conditions.push(gte(careActivities.businessDate, params.fromDate));
    if (params.toDate) conditions.push(lte(careActivities.businessDate, params.toDate));

    const headers = await this.db
      .select()
      .from(careActivities)
      .where(and(...conditions))
      .orderBy(desc(careActivities.businessDate), desc(careActivities.createdAt));

    if (headers.length === 0) return [];

    const headerIds = headers.map((h) => h.id);
    const lineConditions = [
      eq(careActivityLines.farmId, params.farmId),
      inArray(careActivityLines.activityId, headerIds),
    ];
    if (params.cattleId) {
      lineConditions.push(eq(careActivityLines.cattleId, params.cattleId));
    }
    if (!params.includeVoided) {
      lineConditions.push(isNull(careActivityLines.voidedAt));
      lineConditions.push(isNull(careActivityLines.deletedAt));
    }

    const lines = await this.db
      .select()
      .from(careActivityLines)
      .where(and(...lineConditions));

    const headerById = new Map(headers.map((h) => [h.id, h]));
    const items: FarmActivityItem[] = [];

    for (const line of lines) {
      const header = headerById.get(line.activityId);
      if (!header) continue;
      const kind: FarmActivityKind =
        header.activityType === "MEDICATION" ? "CARE_MEDICATION" : "CARE_FEED";
      const cow = params.cattleById.get(line.cattleId);
      const item = params.itemById.get(line.itemId);
      const status: FarmActivityStatus =
        header.voidedAt || line.voidedAt ? "VOIDED" : "ACTIVE";
      const qtyLabel = `${line.entryQty} ${line.entryUnit}`;
      const title =
        kind === "CARE_FEED"
          ? `Feed · ${item?.name ?? "Item"}`
          : `Medication · ${item?.name ?? "Item"}`;
      const summary = [
        cow ? `Tag ${cow.tag}` : null,
        qtyLabel,
        line.dosageNote ? `Dose note: ${line.dosageNote}` : null,
      ]
        .filter(Boolean)
        .join(" · ");

      items.push(
        this.baseItem(params.timezone, {
          id: `care_line:${line.id}`,
          kind,
          sourceId: header.id,
          lineId: line.id,
          title,
          summary,
          cattleId: line.cattleId,
          cattleTag: cow?.tag ?? null,
          cattleName: cow?.name ?? null,
          itemId: line.itemId,
          itemName: item?.name ?? null,
          quantity: String(line.entryQty),
          unit: line.entryUnit,
          qtyBase: String(line.qtyBase),
          dosageNote: line.dosageNote,
          movementType: "CONSUMPTION",
          notes: header.notes,
          occurredAt: header.businessAt?.toISOString() ?? null,
          occurredDate: header.businessDate,
          occurredAtDate: header.businessAt,
          createdAt: header.createdAt.toISOString(),
          createdAtDate: header.createdAt,
          updatedAt: header.updatedAt.toISOString(),
          updatedAtDate: header.updatedAt,
          createdByUserId: header.createdBy,
          createdByName: header.createdBy
            ? params.nameByUser.get(header.createdBy) ?? null
            : null,
          status,
          voidedAt: (header.voidedAt ?? line.voidedAt)?.toISOString() ?? null,
        }),
      );
    }
    return items;
  }

  private async loadLegacyFeed(params: {
    farmId: string;
    timezone: string;
    nameByUser: Map<string, string>;
    cattleById: Map<string, { id: string; tag: string; name: string | null }>;
    fromDate?: string;
    toDate?: string;
    cattleId?: string;
    includeVoided: boolean;
  }): Promise<FarmActivityItem[]> {
    const conditions = [eq(feedConsumptions.farmId, params.farmId)];
    if (!params.includeVoided) {
      conditions.push(isNull(feedConsumptions.voidedAt));
      conditions.push(isNull(feedConsumptions.deletedAt));
    }
    if (params.fromDate) conditions.push(gte(feedConsumptions.consumedOn, params.fromDate));
    if (params.toDate) conditions.push(lte(feedConsumptions.consumedOn, params.toDate));
    if (params.cattleId) conditions.push(eq(feedConsumptions.cattleId, params.cattleId));

    const rows = await this.db
      .select({
        consumption: feedConsumptions,
        feedName: feedTypes.name,
        feedUnit: feedTypes.unit,
      })
      .from(feedConsumptions)
      .innerJoin(feedTypes, eq(feedTypes.id, feedConsumptions.feedTypeId))
      .where(and(...conditions));

    return rows.map(({ consumption: row, feedName, feedUnit }) => {
      const cow = row.cattleId ? params.cattleById.get(row.cattleId) : undefined;
      return this.baseItem(params.timezone, {
        id: `legacy_feed:${row.id}`,
        kind: "LEGACY_FEED",
        sourceId: row.id,
        lineId: null,
        title: `Feed (catalog) · ${feedName}`,
        summary: [
          cow ? `Tag ${cow.tag}` : row.groupLabel,
          `${row.quantity} ${feedUnit}`,
        ]
          .filter(Boolean)
          .join(" · "),
        cattleId: row.cattleId,
        cattleTag: cow?.tag ?? null,
        cattleName: cow?.name ?? null,
        itemId: row.feedTypeId,
        itemName: feedName,
        quantity: String(row.quantity),
        unit: feedUnit,
        qtyBase: null,
        dosageNote: null,
        movementType: null,
        notes: row.notes,
        occurredAt: null,
        occurredDate: row.consumedOn,
        occurredAtDate: null,
        createdAt: row.createdAt.toISOString(),
        createdAtDate: row.createdAt,
        updatedAt: row.updatedAt.toISOString(),
        updatedAtDate: row.updatedAt,
        createdByUserId: row.createdBy,
        createdByName: row.createdBy ? params.nameByUser.get(row.createdBy) ?? null : null,
        status: row.voidedAt ? "VOIDED" : "ACTIVE",
        voidedAt: row.voidedAt?.toISOString() ?? null,
      });
    });
  }

  private async loadHealth(params: {
    farmId: string;
    timezone: string;
    nameByUser: Map<string, string>;
    cattleById: Map<string, { id: string; tag: string; name: string | null }>;
    fromDate?: string;
    toDate?: string;
    cattleId?: string;
    includeVoided: boolean;
  }): Promise<FarmActivityItem[]> {
    const conditions = [eq(healthEvents.farmId, params.farmId)];
    if (!params.includeVoided) {
      conditions.push(isNull(healthEvents.voidedAt));
      conditions.push(isNull(healthEvents.deletedAt));
    }
    if (params.fromDate) conditions.push(gte(healthEvents.eventDate, params.fromDate));
    if (params.toDate) conditions.push(lte(healthEvents.eventDate, params.toDate));
    if (params.cattleId) conditions.push(eq(healthEvents.cattleId, params.cattleId));

    const rows = await this.db.select().from(healthEvents).where(and(...conditions));
    return rows.map((row) => {
      const cow = params.cattleById.get(row.cattleId);
      return this.baseItem(params.timezone, {
        id: `health:${row.id}`,
        kind: "HEALTH",
        sourceId: row.id,
        lineId: null,
        title: `Health · ${row.eventType}`,
        summary: [row.title, cow ? `Tag ${cow.tag}` : null, row.medication, row.dosage]
          .filter(Boolean)
          .join(" · "),
        cattleId: row.cattleId,
        cattleTag: cow?.tag ?? null,
        cattleName: cow?.name ?? null,
        itemId: null,
        itemName: row.medication,
        quantity: null,
        unit: null,
        qtyBase: null,
        dosageNote: row.dosage,
        movementType: null,
        notes: row.notes,
        occurredAt: null,
        occurredDate: row.eventDate,
        occurredAtDate: null,
        createdAt: row.createdAt.toISOString(),
        createdAtDate: row.createdAt,
        updatedAt: row.updatedAt.toISOString(),
        updatedAtDate: row.updatedAt,
        createdByUserId: row.createdBy,
        createdByName: row.createdBy ? params.nameByUser.get(row.createdBy) ?? null : null,
        status: row.voidedAt ? "VOIDED" : "ACTIVE",
        voidedAt: row.voidedAt?.toISOString() ?? null,
      });
    });
  }

  private async loadBreeding(params: {
    farmId: string;
    timezone: string;
    nameByUser: Map<string, string>;
    cattleById: Map<string, { id: string; tag: string; name: string | null }>;
    fromDate?: string;
    toDate?: string;
    cattleId?: string;
    includeVoided: boolean;
  }): Promise<FarmActivityItem[]> {
    const conditions = [eq(breedingEvents.farmId, params.farmId)];
    if (!params.includeVoided) {
      conditions.push(isNull(breedingEvents.voidedAt));
      conditions.push(isNull(breedingEvents.deletedAt));
    }
    if (params.fromDate) conditions.push(gte(breedingEvents.eventDate, params.fromDate));
    if (params.toDate) conditions.push(lte(breedingEvents.eventDate, params.toDate));
    if (params.cattleId) conditions.push(eq(breedingEvents.cattleId, params.cattleId));

    const rows = await this.db.select().from(breedingEvents).where(and(...conditions));
    return rows.map((row) => {
      const cow = params.cattleById.get(row.cattleId);
      return this.baseItem(params.timezone, {
        id: `breeding:${row.id}`,
        kind: "BREEDING",
        sourceId: row.id,
        lineId: null,
        title: `Breeding · ${row.eventType}`,
        summary: [cow ? `Tag ${cow.tag}` : null, row.method, row.result].filter(Boolean).join(" · "),
        cattleId: row.cattleId,
        cattleTag: cow?.tag ?? null,
        cattleName: cow?.name ?? null,
        itemId: null,
        itemName: null,
        quantity: null,
        unit: null,
        qtyBase: null,
        dosageNote: null,
        movementType: null,
        notes: row.notes,
        occurredAt: null,
        occurredDate: row.eventDate,
        occurredAtDate: null,
        createdAt: row.createdAt.toISOString(),
        createdAtDate: row.createdAt,
        updatedAt: row.updatedAt.toISOString(),
        updatedAtDate: row.updatedAt,
        createdByUserId: row.createdBy,
        createdByName: row.createdBy ? params.nameByUser.get(row.createdBy) ?? null : null,
        status: row.voidedAt ? "VOIDED" : "ACTIVE",
        voidedAt: row.voidedAt?.toISOString() ?? null,
      });
    });
  }

  private async loadMilk(params: {
    farmId: string;
    timezone: string;
    nameByUser: Map<string, string>;
    cattleById: Map<string, { id: string; tag: string; name: string | null }>;
    fromDate?: string;
    toDate?: string;
    cattleId?: string;
    includeVoided: boolean;
  }): Promise<FarmActivityItem[]> {
    const conditions = [eq(milkProductions.farmId, params.farmId)];
    if (!params.includeVoided) {
      conditions.push(isNull(milkProductions.voidedAt));
      conditions.push(isNull(milkProductions.deletedAt));
    }
    if (params.fromDate) conditions.push(gte(milkProductions.productionDate, params.fromDate));
    if (params.toDate) conditions.push(lte(milkProductions.productionDate, params.toDate));
    if (params.cattleId) conditions.push(eq(milkProductions.cattleId, params.cattleId));

    const rows = await this.db.select().from(milkProductions).where(and(...conditions));
    return rows.map((row) => {
      const cow = params.cattleById.get(row.cattleId);
      return this.baseItem(params.timezone, {
        id: `milk:${row.id}`,
        kind: "MILK_PRODUCTION",
        sourceId: row.id,
        lineId: null,
        title: `Milk · ${row.session}`,
        summary: [cow ? `Tag ${cow.tag}` : null, `${row.litres} L`].filter(Boolean).join(" · "),
        cattleId: row.cattleId,
        cattleTag: cow?.tag ?? null,
        cattleName: cow?.name ?? null,
        itemId: null,
        itemName: null,
        quantity: String(row.litres),
        unit: "L",
        qtyBase: String(row.litres),
        dosageNote: null,
        movementType: null,
        notes: row.notes,
        occurredAt: null,
        occurredDate: row.productionDate,
        occurredAtDate: null,
        createdAt: row.createdAt.toISOString(),
        createdAtDate: row.createdAt,
        updatedAt: row.updatedAt.toISOString(),
        updatedAtDate: row.updatedAt,
        createdByUserId: row.createdBy,
        createdByName: row.createdBy ? params.nameByUser.get(row.createdBy) ?? null : null,
        status: row.voidedAt ? "VOIDED" : "ACTIVE",
        voidedAt: row.voidedAt?.toISOString() ?? null,
      });
    });
  }

  private async loadInventoryMoves(params: {
    farmId: string;
    timezone: string;
    nameByUser: Map<string, string>;
    itemById: Map<string, { id: string; name: string; baseUnit: string }>;
    fromDate?: string;
    toDate?: string;
    includeVoided: boolean;
  }): Promise<FarmActivityItem[]> {
    const conditions = [
      eq(inventoryMovements.farmId, params.farmId),
      // Care consumptions appear as CARE_* lines; avoid duplicates in the feed.
      ne(inventoryMovements.movementType, "CONSUMPTION"),
    ];
    if (!params.includeVoided) {
      conditions.push(isNull(inventoryMovements.voidedAt));
      conditions.push(isNull(inventoryMovements.deletedAt));
    }
    if (params.fromDate) conditions.push(gte(inventoryMovements.businessDate, params.fromDate));
    if (params.toDate) conditions.push(lte(inventoryMovements.businessDate, params.toDate));

    const rows = await this.db.select().from(inventoryMovements).where(and(...conditions));
    return rows.map((row) => {
      const item = params.itemById.get(row.itemId);
      return this.baseItem(params.timezone, {
        id: `inventory:${row.id}`,
        kind: "INVENTORY",
        sourceId: row.id,
        lineId: null,
        title: `Stock · ${row.movementType}`,
        summary: [item?.name, `${row.entryQty} ${row.entryUnit}`].filter(Boolean).join(" · "),
        cattleId: null,
        cattleTag: null,
        cattleName: null,
        itemId: row.itemId,
        itemName: item?.name ?? null,
        quantity: String(row.entryQty),
        unit: row.entryUnit,
        qtyBase: String(row.qtyDeltaBase),
        dosageNote: null,
        movementType: row.movementType,
        notes: row.notes,
        occurredAt: null,
        occurredDate: row.businessDate,
        occurredAtDate: null,
        createdAt: row.createdAt.toISOString(),
        createdAtDate: row.createdAt,
        updatedAt: row.updatedAt.toISOString(),
        updatedAtDate: row.updatedAt,
        createdByUserId: row.createdBy,
        createdByName: row.createdBy ? params.nameByUser.get(row.createdBy) ?? null : null,
        status: row.voidedAt ? "VOIDED" : "ACTIVE",
        voidedAt: row.voidedAt?.toISOString() ?? null,
      });
    });
  }
}
