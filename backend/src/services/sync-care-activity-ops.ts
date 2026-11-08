import { and, asc, eq, inArray, isNull, sql } from "drizzle-orm";
import type { Database } from "../db/client.js";
import {
  careActivities,
  careActivityLines,
  cattle,
  inventoryItems,
  inventoryMovements,
  syncChangeLog,
} from "../db/schema/index.js";
import { badRequest } from "../lib/http-error.js";
import { isInventoryUnit, toBaseQuantity } from "../lib/inventory-units.js";
import { d, parseVolumeString } from "../lib/money.js";
import {
  stableCareConsumptionMovementId,
  stableCareConsumptionOperationId,
} from "../lib/stable-uuid.js";
import type { ActiveMembership } from "./membership-guard.js";
import {
  assertCanEditFeed,
  assertCanEditHealth,
} from "./membership-guard.js";
import {
  closedYearMonthsForDates,
  PERIOD_CLOSED_CODE,
} from "./period-lock-service.js";
import {
  serializeCareActivity,
  serializeInventoryMovement,
} from "./sync-serializers.js";
import {
  SyncOpError,
  type SyncOpResult,
  type SyncPushOperation,
} from "./sync-types.js";

const ACTIVITY_TYPES = ["FEED", "MEDICATION"] as const;
type ActivityType = (typeof ACTIVITY_TYPES)[number];

type ParsedLine = {
  id: string;
  cattleId: string;
  itemId: string;
  entryQty: string;
  entryUnit: string;
  qtyBase: string;
  dosageNote: string | null;
  sortOrder: number;
};

function asOptionalString(value: unknown): string | null {
  if (value == null) return null;
  if (typeof value !== "string") return null;
  const t = value.trim();
  return t.length === 0 ? null : t;
}

function asRequiredString(value: unknown, field: string): string {
  if (typeof value !== "string" || !value.trim()) {
    throw badRequest(`${field} is required`);
  }
  return value.trim();
}

function asDateString(value: unknown, field: string): string {
  const raw = asRequiredString(value, field);
  if (!/^\d{4}-\d{2}-\d{2}$/.test(raw)) {
    throw badRequest(`${field} must be YYYY-MM-DD`);
  }
  return raw;
}

function asOptionalIsoTimestamp(value: unknown, field: string): Date | null {
  if (value == null || value === "") return null;
  if (typeof value !== "string") {
    throw badRequest(`${field} must be an ISO-8601 timestamp`);
  }
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) {
    throw badRequest(`${field} must be a valid ISO-8601 timestamp`);
  }
  return d;
}

function reject(
  operation: SyncPushOperation,
  code: string,
  message: string,
): never {
  throw new SyncOpError({
    operationId: operation.operationId,
    status: "rejected",
    entityType: operation.entityType,
    entityId: operation.entityId,
    code,
    message,
  });
}

function assertVersion(
  operation: SyncPushOperation,
  existingVersion: number,
  entityType: string,
  serverRecord: Record<string, unknown> | null,
) {
  if (
    operation.expectedVersion == null ||
    operation.expectedVersion !== existingVersion
  ) {
    throw new SyncOpError({
      operationId: operation.operationId,
      status: "conflict",
      entityType,
      entityId: operation.entityId,
      code: "version_conflict",
      message:
        operation.expectedVersion == null
          ? "expectedVersion is required when updating an existing record"
          : "Expected version does not match server version",
      serverVersion: existingVersion,
      serverRecord,
    });
  }
}

async function logChange(
  tx: Database,
  farmId: string,
  entityType: string,
  entityId: string,
  operation: string,
  version: number,
  payload: Record<string, unknown>,
) {
  await tx.insert(syncChangeLog).values({
    farmId,
    entityType,
    entityId,
    operation,
    version,
    payload,
  });
}

function assertActivityPermission(
  membership: ActiveMembership,
  activityType: ActivityType,
) {
  if (activityType === "FEED") {
    assertCanEditFeed(membership);
  } else {
    assertCanEditHealth(membership);
  }
}

function parseActivityType(
  value: unknown,
  operation: SyncPushOperation,
): ActivityType {
  const raw = asRequiredString(value, "activityType").toUpperCase();
  if (!(ACTIVITY_TYPES as readonly string[]).includes(raw)) {
    reject(operation, "validation", "activityType must be FEED or MEDICATION");
  }
  return raw as ActivityType;
}

async function assertActivityDatesOpen(
  tx: Database,
  farmId: string,
  operation: SyncPushOperation,
  dates: Array<string | null | undefined>,
) {
  const closed = await closedYearMonthsForDates(tx, farmId, dates);
  if (closed.length > 0) {
    reject(
      operation,
      PERIOD_CLOSED_CODE,
      `Accounting period ${closed.join(", ")} is closed. Owner must reopen before this operation can apply. Local copy remains for recovery.`,
    );
  }
}

async function sumOnHandBase(
  tx: Database,
  farmId: string,
  itemId: string,
): Promise<string> {
  const [row] = await tx
    .select({
      total: sql<string>`coalesce(sum(${inventoryMovements.qtyDeltaBase}), 0)`,
    })
    .from(inventoryMovements)
    .where(
      and(
        eq(inventoryMovements.farmId, farmId),
        eq(inventoryMovements.itemId, itemId),
        isNull(inventoryMovements.voidedAt),
        isNull(inventoryMovements.deletedAt),
      ),
    );
  return row?.total ?? "0";
}

async function loadActivityRecord(
  tx: Database,
  farmId: string,
  activityId: string,
): Promise<Record<string, unknown>> {
  const [activity] = await tx
    .select()
    .from(careActivities)
    .where(
      and(
        eq(careActivities.id, activityId),
        eq(careActivities.farmId, farmId),
      ),
    )
    .limit(1);
  if (!activity) {
    throw badRequest("Care activity not found");
  }
  const lines = await tx
    .select()
    .from(careActivityLines)
    .where(eq(careActivityLines.activityId, activityId))
    .orderBy(asc(careActivityLines.sortOrder), asc(careActivityLines.createdAt));
  return serializeCareActivity(activity, lines);
}

function parseLines(
  payload: Record<string, unknown>,
  operation: SyncPushOperation,
): ParsedLine[] {
  const raw = payload.lines;
  if (!Array.isArray(raw) || raw.length === 0) {
    reject(operation, "validation", "At least one activity line is required");
  }
  const parsed: ParsedLine[] = [];
  for (let i = 0; i < raw.length; i++) {
    const line = raw[i];
    if (!line || typeof line !== "object") {
      reject(operation, "validation", `lines[${i}] must be an object`);
    }
    const obj = line as Record<string, unknown>;
    const id = asRequiredString(obj.id, `lines[${i}].id`);
    const cattleId = asRequiredString(obj.cattleId, `lines[${i}].cattleId`);
    const itemId = asRequiredString(obj.itemId, `lines[${i}].itemId`);
    let entryQty: string;
    try {
      entryQty = parseVolumeString(obj.entryQty, `lines[${i}].entryQty`);
    } catch (e) {
      reject(
        operation,
        "validation",
        e instanceof Error ? e.message : "Invalid entryQty",
      );
    }
    const entryUnit = asRequiredString(obj.entryUnit, `lines[${i}].entryUnit`);
    if (!isInventoryUnit(entryUnit)) {
      reject(operation, "validation", `lines[${i}].entryUnit is not supported`);
    }
    const dosageNote = asOptionalString(obj.dosageNote);
    const sortOrder =
      typeof obj.sortOrder === "number" && Number.isFinite(obj.sortOrder)
        ? obj.sortOrder
        : i;
    parsed.push({
      id,
      cattleId,
      itemId,
      entryQty,
      entryUnit,
      qtyBase: "",
      dosageNote,
      sortOrder,
    });
  }
  return parsed;
}

async function validateAndEnrichLines(
  tx: Database,
  membership: ActiveMembership,
  operation: SyncPushOperation,
  lines: ParsedLine[],
): Promise<ParsedLine[]> {
  const cattleIds = [...new Set(lines.map((l) => l.cattleId))];
  const itemIds = [...new Set(lines.map((l) => l.itemId))];

  const cattleRows =
    cattleIds.length === 0
      ? []
      : await tx
          .select({ id: cattle.id, status: cattle.status })
          .from(cattle)
          .where(
            and(
              eq(cattle.farmId, membership.farmId),
              inArray(cattle.id, cattleIds),
              isNull(cattle.deletedAt),
            ),
          );
  const cattleOk = new Set(
    cattleRows.filter((c) => c.status === "ACTIVE").map((c) => c.id),
  );

  const itemRows =
    itemIds.length === 0
      ? []
      : await tx
          .select()
          .from(inventoryItems)
          .where(
            and(
              eq(inventoryItems.farmId, membership.farmId),
              inArray(inventoryItems.id, itemIds),
              isNull(inventoryItems.deletedAt),
            ),
          );
  const itemById = new Map(itemRows.map((i) => [i.id, i]));

  const neededByItem = new Map<string, ReturnType<typeof d>>();
  const enriched: ParsedLine[] = [];

  for (const line of lines) {
    if (!cattleOk.has(line.cattleId)) {
      reject(
        operation,
        "dependency_missing",
        "Each line cattleId must be an ACTIVE animal on this farm",
      );
    }
    const item = itemById.get(line.itemId);
    if (!item || item.status !== "ACTIVE") {
      reject(
        operation,
        "dependency_missing",
        "Each line itemId must be an ACTIVE inventory item on this farm",
      );
    }
    let qtyBase: string;
    try {
      qtyBase = toBaseQuantity({
        entryQty: line.entryQty,
        entryUnit: line.entryUnit,
        baseUnit: item!.baseUnit,
        conversionFactors: item!.conversionFactors,
      });
    } catch (e) {
      reject(
        operation,
        "validation",
        e instanceof Error ? e.message : "Unit conversion failed",
      );
    }
    const prev = neededByItem.get(line.itemId) ?? d(0);
    neededByItem.set(line.itemId, prev.plus(d(qtyBase)));
    enriched.push({ ...line, qtyBase });
  }

  for (const [itemId, need] of neededByItem) {
    const onHand = d(await sumOnHandBase(tx, membership.farmId, itemId));
    if (onHand.lt(need)) {
      reject(
        operation,
        "insufficient_stock",
        "Activity would reduce on-hand below zero",
      );
    }
  }

  return enriched;
}

async function voidLinkedMovements(
  tx: Database,
  membership: ActiveMembership,
  activityId: string,
  now: Date,
): Promise<void> {
  const movements = await tx
    .select()
    .from(inventoryMovements)
    .where(
      and(
        eq(inventoryMovements.farmId, membership.farmId),
        eq(inventoryMovements.activityId, activityId),
        isNull(inventoryMovements.voidedAt),
        isNull(inventoryMovements.deletedAt),
      ),
    );
  for (const mov of movements) {
    const nextVersion = mov.version + 1;
    const [updated] = await tx
      .update(inventoryMovements)
      .set({
        version: nextVersion,
        voidedAt: now,
        deletedAt: now,
        updatedAt: now,
        updatedBy: membership.userId,
      })
      .where(eq(inventoryMovements.id, mov.id))
      .returning();
    await logChange(
      tx,
      membership.farmId,
      "inventory_movement",
      mov.id,
      "delete",
      nextVersion,
      serializeInventoryMovement(updated!),
    );
  }
}

export async function applyCareActivity(
  tx: Database,
  membership: ActiveMembership,
  operation: SyncPushOperation,
): Promise<SyncOpResult> {
  const [existing] = await tx
    .select()
    .from(careActivities)
    .where(
      and(
        eq(careActivities.id, operation.entityId),
        eq(careActivities.farmId, membership.farmId),
      ),
    )
    .limit(1);

  if (operation.op === "delete") {
    if (!existing || existing.deletedAt || existing.voidedAt) {
      return {
        operationId: operation.operationId,
        status: "applied",
        entityType: "care_activity",
        entityId: operation.entityId,
        version: existing?.version ?? 0,
        deleted: true,
        record: existing
          ? await loadActivityRecord(tx, membership.farmId, existing.id)
          : undefined,
      };
    }
    assertActivityPermission(
      membership,
      existing.activityType as ActivityType,
    );
    await assertActivityDatesOpen(tx, membership.farmId, operation, [
      existing.businessDate,
    ]);
    assertVersion(
      operation,
      existing.version,
      "care_activity",
      await loadActivityRecord(tx, membership.farmId, existing.id),
    );
    const nextVersion = existing.version + 1;
    const now = new Date();
    await voidLinkedMovements(tx, membership, existing.id, now);
    const activeLines = await tx
      .select()
      .from(careActivityLines)
      .where(
        and(
          eq(careActivityLines.activityId, existing.id),
          isNull(careActivityLines.deletedAt),
        ),
      );
    for (const line of activeLines) {
      await tx
        .update(careActivityLines)
        .set({
          voidedAt: now,
          deletedAt: now,
          version: line.version + 1,
          updatedAt: now,
        })
        .where(eq(careActivityLines.id, line.id));
    }
    const [updated] = await tx
      .update(careActivities)
      .set({
        voidedAt: now,
        deletedAt: now,
        version: nextVersion,
        updatedBy: membership.userId,
        updatedAt: now,
      })
      .where(eq(careActivities.id, existing.id))
      .returning();
    const record = await loadActivityRecord(
      tx,
      membership.farmId,
      updated!.id,
    );
    await logChange(
      tx,
      membership.farmId,
      "care_activity",
      existing.id,
      "delete",
      nextVersion,
      record,
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "care_activity",
      entityId: existing.id,
      version: nextVersion,
      deleted: true,
      record,
    };
  }

  const payload = operation.payload ?? {};

  if (existing) {
    assertActivityPermission(
      membership,
      existing.activityType as ActivityType,
    );

    if (existing.voidedAt || existing.deletedAt) {
      reject(operation, "not_found", "Care activity is voided");
    }

    if (
      operation.expectedVersion === 0 &&
      Array.isArray(payload.lines) &&
      payload.lines.length > 0
    ) {
      const record = await loadActivityRecord(
        tx,
        membership.farmId,
        existing.id,
      );
      return {
        operationId: operation.operationId,
        status: "applied",
        entityType: "care_activity",
        entityId: existing.id,
        version: existing.version,
        deleted: false,
        record,
      };
    }

    const notesOnly =
      Object.keys(payload).length === 0 ||
      Object.keys(payload).every(
        (key) =>
          key === "notes" ||
          payload[key] === undefined ||
          payload[key] === null,
      );

    if (!notesOnly) {
      reject(
        operation,
        "immutable_activity",
        "Care activity lines are immutable; void and create a new activity",
      );
    }

    assertVersion(
      operation,
      existing.version,
      "care_activity",
      await loadActivityRecord(tx, membership.farmId, existing.id),
    );
    const nextVersion = existing.version + 1;
    const now = new Date();
    const [updated] = await tx
      .update(careActivities)
      .set({
        notes: asOptionalString(payload.notes) ?? existing.notes,
        version: nextVersion,
        updatedBy: membership.userId,
        updatedAt: now,
      })
      .where(eq(careActivities.id, existing.id))
      .returning();
    const record = await loadActivityRecord(
      tx,
      membership.farmId,
      updated!.id,
    );
    await logChange(
      tx,
      membership.farmId,
      "care_activity",
      existing.id,
      "upsert",
      nextVersion,
      record,
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "care_activity",
      entityId: existing.id,
      version: nextVersion,
      deleted: false,
      record,
    };
  }

  if (operation.expectedVersion != null && operation.expectedVersion !== 0) {
    throw new SyncOpError({
      operationId: operation.operationId,
      status: "conflict",
      entityType: "care_activity",
      entityId: operation.entityId,
      code: "version_conflict",
      message: "Record does not exist on server but expectedVersion was set",
      serverVersion: 0,
      serverRecord: null,
    });
  }

  const activityType = parseActivityType(payload.activityType, operation);
  assertActivityPermission(membership, activityType);
  const businessDate = asDateString(payload.businessDate, "businessDate");
  const businessAt = asOptionalIsoTimestamp(payload.businessAt, "businessAt");
  await assertActivityDatesOpen(tx, membership.farmId, operation, [
    businessDate,
  ]);
  const notes = asOptionalString(payload.notes);
  const lines = await validateAndEnrichLines(
    tx,
    membership,
    operation,
    parseLines(payload, operation),
  );

  const now = new Date();
  const [activity] = await tx
    .insert(careActivities)
    .values({
      id: operation.entityId,
      farmId: membership.farmId,
      activityType,
      businessDate,
      businessAt,
      notes,
      version: 1,
      createdBy: membership.userId,
      updatedBy: membership.userId,
      createdAt: now,
      updatedAt: now,
    })
    .returning();

  for (const line of lines) {
    await tx.insert(careActivityLines).values({
      id: line.id,
      farmId: membership.farmId,
      activityId: activity!.id,
      cattleId: line.cattleId,
      itemId: line.itemId,
      entryQty: line.entryQty,
      entryUnit: line.entryUnit,
      qtyBase: line.qtyBase,
      dosageNote: line.dosageNote,
      sortOrder: line.sortOrder,
      version: 1,
      createdAt: now,
      updatedAt: now,
    });

    const movementId = stableCareConsumptionMovementId(activity!.id, line.id);
    const movOpId = stableCareConsumptionOperationId(
      operation.operationId,
      line.id,
    );
    const qtyDeltaBase = d(line.qtyBase).neg().toFixed(6);
    const [mov] = await tx
      .insert(inventoryMovements)
      .values({
        id: movementId,
        farmId: membership.farmId,
        itemId: line.itemId,
        movementType: "CONSUMPTION",
        activityId: activity!.id,
        activityLineId: line.id,
        businessDate,
        entryQty: line.entryQty,
        entryUnit: line.entryUnit,
        qtyDeltaBase,
        operationId: movOpId,
        version: 1,
        createdBy: membership.userId,
        updatedBy: membership.userId,
        createdAt: now,
        updatedAt: now,
      })
      .returning();
    await logChange(
      tx,
      membership.farmId,
      "inventory_movement",
      mov!.id,
      "upsert",
      1,
      serializeInventoryMovement(mov!),
    );
  }

  const record = await loadActivityRecord(tx, membership.farmId, activity!.id);
  await logChange(
    tx,
    membership.farmId,
    "care_activity",
    activity!.id,
    "upsert",
    1,
    record,
  );

  return {
    operationId: operation.operationId,
    status: "applied",
    entityType: "care_activity",
    entityId: activity!.id,
    version: 1,
    deleted: false,
    record,
  };
}
