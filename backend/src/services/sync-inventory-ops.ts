import { and, eq, isNull, ne, sql } from "drizzle-orm";
import type { Database } from "../db/client.js";
import {
  expenses,
  inventoryCategories,
  inventoryItems,
  inventoryMovements,
  syncChangeLog,
} from "../db/schema/index.js";
import { badRequest } from "../lib/http-error.js";
import { isInventoryUnit, toBaseQuantity } from "../lib/inventory-units.js";
import {
  d,
  money2,
  parseMoneyString,
  parseNonNegativeVolumeString,
  parseVolumeString,
} from "../lib/money.js";
import type { ActiveMembership } from "./membership-guard.js";
import {
  assertCanAdjustInventory,
  assertCanEditInventory,
} from "./permissions.js";
import {
  closedYearMonthsForDates,
  PERIOD_CLOSED_CODE,
} from "./period-lock-service.js";
import {
  serializeInventoryCategory,
  serializeInventoryItem,
  serializeInventoryMovement,
} from "./sync-serializers.js";
import {
  SyncOpError,
  type SyncOpResult,
  type SyncPushOperation,
} from "./sync-types.js";

/**
 * Phase 11B conservative defaults (Appendix B):
 * - Reject movements that would drive on-hand below zero (insufficient_stock).
 * - Purchases never auto-create expenses; linkedExpenseId on RECEIPT only.
 * - lineCost/unitCost are inventory metadata — not finance P&L.
 * - Period lock applies to movement businessDate (same as expenses).
 */

const MOVEMENT_TYPES = [
  "RECEIPT",
  "WASTE",
  "ADJUSTMENT",
  "CORRECTION",
] as const;
type MovementType = (typeof MOVEMENT_TYPES)[number];

function asOptionalString(value: unknown): string | null {
  if (value == null) return null;
  if (typeof value !== "string") return null;
  const trimmed = value.trim();
  return trimmed.length === 0 ? null : trimmed;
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

async function assertMovementDatesOpen(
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

function parseMovementType(value: unknown, operation: SyncPushOperation): MovementType {
  const raw = asRequiredString(value, "movementType");
  if (raw === "CONSUMPTION") {
    reject(
      operation,
      "consumption_via_care_only",
      "CONSUMPTION movements are created only via care_activity sync",
    );
  }
  if (!(MOVEMENT_TYPES as readonly string[]).includes(raw)) {
    reject(operation, "validation", "movementType must be RECEIPT, WASTE, ADJUSTMENT, or CORRECTION");
  }
  return raw as MovementType;
}

function assertCanVoidConsumptionMovement(
  membership: ActiveMembership,
  operation: SyncPushOperation,
) {
  if (membership.role === "OWNER") return;
  if (membership.permissions.inventoryAdjust) return;
  if (membership.permissions.feedEdit) return;
  if (membership.permissions.healthEdit) return;
  reject(
    operation,
    "forbidden",
    "Missing permission to void consumption movement",
  );
}

function assertMovementPermission(
  membership: ActiveMembership,
  movementType: MovementType,
) {
  if (movementType === "RECEIPT") {
    assertCanEditInventory(membership);
  } else {
    assertCanAdjustInventory(membership);
  }
}

async function sumOnHandBase(
  tx: Database,
  farmId: string,
  itemId: string,
  excludeMovementId?: string,
): Promise<string> {
  const conditions = [
    eq(inventoryMovements.farmId, farmId),
    eq(inventoryMovements.itemId, itemId),
    isNull(inventoryMovements.voidedAt),
    isNull(inventoryMovements.deletedAt),
  ];
  if (excludeMovementId) {
    conditions.push(ne(inventoryMovements.id, excludeMovementId));
  }
  const [row] = await tx
    .select({
      total: sql<string>`coalesce(sum(${inventoryMovements.qtyDeltaBase}), 0)`,
    })
    .from(inventoryMovements)
    .where(and(...conditions));
  return row?.total ?? "0";
}

function resolveSignedQtyDeltaBase(params: {
  movementType: MovementType;
  baseQty: string;
  payload: Record<string, unknown>;
  operation: SyncPushOperation;
}): string {
  const { movementType, baseQty, payload, operation } = params;
  const magnitude = d(baseQty);
  if (movementType === "RECEIPT") {
    return magnitude.toFixed(6);
  }
  if (movementType === "WASTE") {
    return magnitude.neg().toFixed(6);
  }
  const signedRaw = payload.qtyDeltaBase;
  if (signedRaw != null && signedRaw !== "") {
    let signed: ReturnType<typeof d>;
    try {
      signed = d(String(signedRaw));
    } catch {
      reject(operation, "validation", "qtyDeltaBase must be numeric");
    }
    if (signed.isZero()) {
      reject(operation, "validation", "qtyDeltaBase must be non-zero");
    }
    return signed.toFixed(6);
  }
  const sign = asOptionalString(payload.sign);
  if (sign === "+") return magnitude.toFixed(6);
  if (sign === "-") return magnitude.neg().toFixed(6);
  reject(
    operation,
    "validation",
    "ADJUSTMENT/CORRECTION require payload.sign (+|-) or signed qtyDeltaBase",
  );
}

export async function applyInventoryCategory(
  tx: Database,
  membership: ActiveMembership,
  operation: SyncPushOperation,
): Promise<SyncOpResult> {
  assertCanEditInventory(membership);

  const [existing] = await tx
    .select()
    .from(inventoryCategories)
    .where(
      and(
        eq(inventoryCategories.id, operation.entityId),
        eq(inventoryCategories.farmId, membership.farmId),
      ),
    )
    .limit(1);

  if (operation.op === "delete") {
    if (!existing || existing.deletedAt) {
      return {
        operationId: operation.operationId,
        status: "applied",
        entityType: "inventory_category",
        entityId: operation.entityId,
        version: existing?.version ?? 0,
        deleted: true,
        record: existing ? serializeInventoryCategory(existing) : undefined,
      };
    }
    assertVersion(
      operation,
      existing.version,
      "inventory_category",
      serializeInventoryCategory(existing),
    );
    const nextVersion = existing.version + 1;
    const now = new Date();
    const [updated] = await tx
      .update(inventoryCategories)
      .set({
        status: "INACTIVE",
        version: nextVersion,
        deletedAt: now,
        updatedAt: now,
        updatedBy: membership.userId,
      })
      .where(eq(inventoryCategories.id, existing.id))
      .returning();
    await logChange(
      tx,
      membership.farmId,
      "inventory_category",
      existing.id,
      "delete",
      nextVersion,
      serializeInventoryCategory(updated!),
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "inventory_category",
      entityId: existing.id,
      version: nextVersion,
      deleted: true,
      record: serializeInventoryCategory(updated!),
    };
  }

  const payload = operation.payload ?? {};
  const name = asRequiredString(payload.name, "name");
  const slug = asOptionalString(payload.slug);
  const sortOrder =
    typeof payload.sortOrder === "number" ? payload.sortOrder : 0;
  const statusRaw = asOptionalString(payload.status) ?? "ACTIVE";
  if (statusRaw !== "ACTIVE" && statusRaw !== "INACTIVE") {
    reject(operation, "validation", "status must be ACTIVE or INACTIVE");
  }
  const isSystemDefault = Boolean(payload.isSystemDefault);

  if (!existing) {
    if (operation.expectedVersion != null && operation.expectedVersion !== 0) {
      throw new SyncOpError({
        operationId: operation.operationId,
        status: "conflict",
        entityType: "inventory_category",
        entityId: operation.entityId,
        code: "version_conflict",
        message: "Record does not exist on server but expectedVersion was set",
        serverVersion: 0,
        serverRecord: null,
      });
    }
    const [created] = await tx
      .insert(inventoryCategories)
      .values({
        id: operation.entityId,
        farmId: membership.farmId,
        name,
        slug,
        sortOrder,
        isSystemDefault,
        status: statusRaw,
        version: 1,
        createdBy: membership.userId,
        updatedBy: membership.userId,
      })
      .returning();
    await logChange(
      tx,
      membership.farmId,
      "inventory_category",
      created!.id,
      "upsert",
      1,
      serializeInventoryCategory(created!),
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "inventory_category",
      entityId: created!.id,
      version: 1,
      deleted: false,
      record: serializeInventoryCategory(created!),
    };
  }

  assertVersion(
    operation,
    existing.version,
    "inventory_category",
    serializeInventoryCategory(existing),
  );
  const nextVersion = existing.version + 1;
  const now = new Date();
  const [updated] = await tx
    .update(inventoryCategories)
    .set({
      name,
      slug: slug ?? existing.slug,
      sortOrder,
      status: statusRaw,
      version: nextVersion,
      deletedAt: null,
      updatedAt: now,
      updatedBy: membership.userId,
    })
    .where(eq(inventoryCategories.id, existing.id))
    .returning();
  await logChange(
    tx,
    membership.farmId,
    "inventory_category",
    updated!.id,
    "upsert",
    nextVersion,
    serializeInventoryCategory(updated!),
  );
  return {
    operationId: operation.operationId,
    status: "applied",
    entityType: "inventory_category",
    entityId: updated!.id,
    version: nextVersion,
    deleted: false,
    record: serializeInventoryCategory(updated!),
  };
}

export async function applyInventoryItem(
  tx: Database,
  membership: ActiveMembership,
  operation: SyncPushOperation,
): Promise<SyncOpResult> {
  assertCanEditInventory(membership);

  const [existing] = await tx
    .select()
    .from(inventoryItems)
    .where(
      and(
        eq(inventoryItems.id, operation.entityId),
        eq(inventoryItems.farmId, membership.farmId),
      ),
    )
    .limit(1);

  if (operation.op === "delete") {
    if (!existing || existing.deletedAt) {
      return {
        operationId: operation.operationId,
        status: "applied",
        entityType: "inventory_item",
        entityId: operation.entityId,
        version: existing?.version ?? 0,
        deleted: true,
        record: existing ? serializeInventoryItem(existing) : undefined,
      };
    }
    assertVersion(
      operation,
      existing.version,
      "inventory_item",
      serializeInventoryItem(existing),
    );
    const nextVersion = existing.version + 1;
    const now = new Date();
    const [updated] = await tx
      .update(inventoryItems)
      .set({
        status: "INACTIVE",
        version: nextVersion,
        deletedAt: now,
        updatedAt: now,
        updatedBy: membership.userId,
      })
      .where(eq(inventoryItems.id, existing.id))
      .returning();
    await logChange(
      tx,
      membership.farmId,
      "inventory_item",
      existing.id,
      "delete",
      nextVersion,
      serializeInventoryItem(updated!),
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "inventory_item",
      entityId: existing.id,
      version: nextVersion,
      deleted: true,
      record: serializeInventoryItem(updated!),
    };
  }

  const payload = operation.payload ?? {};
  const categoryId = asRequiredString(payload.categoryId, "categoryId");
  const name = asRequiredString(payload.name, "name");
  const baseUnit = asRequiredString(payload.baseUnit, "baseUnit");
  if (!isInventoryUnit(baseUnit)) {
    reject(operation, "validation", "baseUnit is not a supported inventory unit");
  }
  const conversionFactors =
    payload.conversionFactors != null &&
    typeof payload.conversionFactors === "object" &&
    !Array.isArray(payload.conversionFactors)
      ? (payload.conversionFactors as Record<string, string>)
      : {};
  let reorderLevel = "0.000";
  try {
    reorderLevel = parseNonNegativeVolumeString(
      payload.reorderLevel ?? "0",
      "reorderLevel",
    );
  } catch (e) {
    reject(
      operation,
      "validation",
      e instanceof Error ? e.message : "Invalid reorderLevel",
    );
  }
  const notes = asOptionalString(payload.notes);
  const statusRaw = asOptionalString(payload.status) ?? "ACTIVE";
  if (statusRaw !== "ACTIVE" && statusRaw !== "INACTIVE") {
    reject(operation, "validation", "status must be ACTIVE or INACTIVE");
  }

  const [category] = await tx
    .select()
    .from(inventoryCategories)
    .where(
      and(
        eq(inventoryCategories.id, categoryId),
        eq(inventoryCategories.farmId, membership.farmId),
        isNull(inventoryCategories.deletedAt),
      ),
    )
    .limit(1);
  if (!category) {
    reject(operation, "dependency_missing", "Inventory category not found on server");
  }

  if (!existing) {
    if (operation.expectedVersion != null && operation.expectedVersion !== 0) {
      throw new SyncOpError({
        operationId: operation.operationId,
        status: "conflict",
        entityType: "inventory_item",
        entityId: operation.entityId,
        code: "version_conflict",
        message: "Record does not exist on server but expectedVersion was set",
        serverVersion: 0,
        serverRecord: null,
      });
    }
    const [created] = await tx
      .insert(inventoryItems)
      .values({
        id: operation.entityId,
        farmId: membership.farmId,
        categoryId,
        name,
        baseUnit,
        conversionFactors,
        reorderLevel,
        notes,
        status: statusRaw,
        version: 1,
        createdBy: membership.userId,
        updatedBy: membership.userId,
      })
      .returning();
    await logChange(
      tx,
      membership.farmId,
      "inventory_item",
      created!.id,
      "upsert",
      1,
      serializeInventoryItem(created!),
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "inventory_item",
      entityId: created!.id,
      version: 1,
      deleted: false,
      record: serializeInventoryItem(created!),
    };
  }

  assertVersion(
    operation,
    existing.version,
    "inventory_item",
    serializeInventoryItem(existing),
  );
  const nextVersion = existing.version + 1;
  const now = new Date();
  const [updated] = await tx
    .update(inventoryItems)
    .set({
      categoryId,
      name,
      baseUnit,
      conversionFactors,
      reorderLevel,
      notes,
      status: statusRaw,
      version: nextVersion,
      deletedAt: null,
      updatedAt: now,
      updatedBy: membership.userId,
    })
    .where(eq(inventoryItems.id, existing.id))
    .returning();
  await logChange(
    tx,
    membership.farmId,
    "inventory_item",
    updated!.id,
    "upsert",
    nextVersion,
    serializeInventoryItem(updated!),
  );
  return {
    operationId: operation.operationId,
    status: "applied",
    entityType: "inventory_item",
    entityId: updated!.id,
    version: nextVersion,
    deleted: false,
    record: serializeInventoryItem(updated!),
  };
}

export async function applyInventoryMovement(
  tx: Database,
  membership: ActiveMembership,
  operation: SyncPushOperation,
): Promise<SyncOpResult> {
  const [existing] = await tx
    .select()
    .from(inventoryMovements)
    .where(
      and(
        eq(inventoryMovements.id, operation.entityId),
        eq(inventoryMovements.farmId, membership.farmId),
      ),
    )
    .limit(1);

  if (operation.op === "delete") {
    if (!existing || existing.voidedAt || existing.deletedAt) {
      return {
        operationId: operation.operationId,
        status: "applied",
        entityType: "inventory_movement",
        entityId: operation.entityId,
        version: existing?.version ?? 0,
        deleted: true,
        record: existing ? serializeInventoryMovement(existing) : undefined,
      };
    }
    if (existing.movementType === "CONSUMPTION") {
      assertCanVoidConsumptionMovement(membership, operation);
    } else {
      const movementType = existing.movementType as MovementType;
      assertMovementPermission(membership, movementType);
    }
    await assertMovementDatesOpen(tx, membership.farmId, operation, [
      existing.businessDate,
    ]);
    assertVersion(
      operation,
      existing.version,
      "inventory_movement",
      serializeInventoryMovement(existing),
    );
    const nextVersion = existing.version + 1;
    const now = new Date();
    const [updated] = await tx
      .update(inventoryMovements)
      .set({
        version: nextVersion,
        voidedAt: now,
        deletedAt: now,
        updatedAt: now,
        updatedBy: membership.userId,
      })
      .where(eq(inventoryMovements.id, existing.id))
      .returning();
    await logChange(
      tx,
      membership.farmId,
      "inventory_movement",
      existing.id,
      "delete",
      nextVersion,
      serializeInventoryMovement(updated!),
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "inventory_movement",
      entityId: existing.id,
      version: nextVersion,
      deleted: true,
      record: serializeInventoryMovement(updated!),
    };
  }

  const payload = operation.payload ?? {};
  const movementType = parseMovementType(payload.movementType, operation);
  assertMovementPermission(membership, movementType);

  if (existing) {
    assertVersion(
      operation,
      existing.version,
      "inventory_movement",
      serializeInventoryMovement(existing),
    );
    await assertMovementDatesOpen(tx, membership.farmId, operation, [
      existing.businessDate,
      asOptionalString(payload.businessDate),
    ]);

    const notesOnly = Object.keys(payload).every(
      (key) => key === "notes" || payload[key] === undefined,
    );

    if (!notesOnly) {
      reject(
        operation,
        "immutable_movement",
        "Inventory movements are immutable except notes and void",
      );
    }

    const nextVersion = existing.version + 1;
    const now = new Date();
    const [updated] = await tx
      .update(inventoryMovements)
      .set({
        notes: asOptionalString(payload.notes) ?? existing.notes,
        version: nextVersion,
        updatedAt: now,
        updatedBy: membership.userId,
      })
      .where(eq(inventoryMovements.id, existing.id))
      .returning();
    await logChange(
      tx,
      membership.farmId,
      "inventory_movement",
      existing.id,
      "upsert",
      nextVersion,
      serializeInventoryMovement(updated!),
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "inventory_movement",
      entityId: existing.id,
      version: nextVersion,
      deleted: false,
      record: serializeInventoryMovement(updated!),
    };
  }

  if (operation.expectedVersion != null && operation.expectedVersion !== 0) {
    throw new SyncOpError({
      operationId: operation.operationId,
      status: "conflict",
      entityType: "inventory_movement",
      entityId: operation.entityId,
      code: "version_conflict",
      message: "Record does not exist on server but expectedVersion was set",
      serverVersion: 0,
      serverRecord: null,
    });
  }

  const itemId = asRequiredString(payload.itemId, "itemId");
  const businessDate = asDateString(payload.businessDate, "businessDate");
  await assertMovementDatesOpen(tx, membership.farmId, operation, [businessDate]);

  const [item] = await tx
    .select()
    .from(inventoryItems)
    .where(
      and(
        eq(inventoryItems.id, itemId),
        eq(inventoryItems.farmId, membership.farmId),
        isNull(inventoryItems.deletedAt),
      ),
    )
    .limit(1);
  if (!item) {
    reject(operation, "dependency_missing", "Inventory item not found on server");
  }

  let entryQty: string;
  try {
    entryQty = parseVolumeString(payload.entryQty, "entryQty");
  } catch (e) {
    reject(
      operation,
      "validation",
      e instanceof Error ? e.message : "Invalid entryQty",
    );
  }
  const entryUnit = asRequiredString(payload.entryUnit, "entryUnit");

  let baseQty: string;
  try {
    baseQty = toBaseQuantity({
      entryQty,
      entryUnit,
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

  const qtyDeltaBase = resolveSignedQtyDeltaBase({
    movementType,
    baseQty,
    payload,
    operation,
  });

  const onHand = d(await sumOnHandBase(tx, membership.farmId, itemId));
  const after = onHand.plus(qtyDeltaBase);
  if (after.lt(0)) {
    reject(
      operation,
      "insufficient_stock",
      "Movement would reduce on-hand below zero",
    );
  }

  let linkedExpenseId: string | null = null;
  if (payload.linkedExpenseId != null && payload.linkedExpenseId !== "") {
    if (movementType !== "RECEIPT") {
      reject(
        operation,
        "validation",
        "linkedExpenseId is only allowed on RECEIPT movements",
      );
    }
    linkedExpenseId = asRequiredString(payload.linkedExpenseId, "linkedExpenseId");
    const [expense] = await tx
      .select()
      .from(expenses)
      .where(
        and(
          eq(expenses.id, linkedExpenseId),
          eq(expenses.farmId, membership.farmId),
          isNull(expenses.deletedAt),
        ),
      )
      .limit(1);
    if (!expense || expense.voidedAt) {
      reject(operation, "dependency_missing", "Linked expense not found on server");
    }
    const [dup] = await tx
      .select({ id: inventoryMovements.id })
      .from(inventoryMovements)
      .where(
        and(
          eq(inventoryMovements.farmId, membership.farmId),
          eq(inventoryMovements.linkedExpenseId, linkedExpenseId),
          isNull(inventoryMovements.voidedAt),
          isNull(inventoryMovements.deletedAt),
        ),
      )
      .limit(1);
    if (dup) {
      reject(
        operation,
        "duplicate_expense_link",
        "A non-voided inventory receipt already links this expense",
      );
    }
  }

  let unitCost: string | null = null;
  let lineCost: string | null = null;
  if (payload.unitCost != null && payload.unitCost !== "") {
    try {
      unitCost = parseMoneyString(payload.unitCost, "unitCost");
      lineCost = money2(d(entryQty).times(d(unitCost)));
    } catch (e) {
      reject(
        operation,
        "validation",
        e instanceof Error ? e.message : "Invalid unitCost",
      );
    }
  }
  if (payload.lineCost != null && payload.lineCost !== "") {
    try {
      lineCost = parseMoneyString(payload.lineCost, "lineCost");
    } catch (e) {
      reject(
        operation,
        "validation",
        e instanceof Error ? e.message : "Invalid lineCost",
      );
    }
  }

  const supplier = asOptionalString(payload.supplier);
  const notes = asOptionalString(payload.notes);

  try {
    const [created] = await tx
      .insert(inventoryMovements)
      .values({
        id: operation.entityId,
        farmId: membership.farmId,
        itemId,
        movementType,
        businessDate,
        entryQty,
        entryUnit,
        qtyDeltaBase,
        unitCost,
        lineCost,
        supplier,
        notes,
        linkedExpenseId,
        activityId: null,
        activityLineId: null,
        operationId: operation.operationId,
        version: 1,
        createdBy: membership.userId,
        updatedBy: membership.userId,
      })
      .returning();
    await logChange(
      tx,
      membership.farmId,
      "inventory_movement",
      created!.id,
      "upsert",
      1,
      serializeInventoryMovement(created!),
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "inventory_movement",
      entityId: created!.id,
      version: 1,
      deleted: false,
      record: serializeInventoryMovement(created!),
    };
  } catch (e) {
    const msg = e instanceof Error ? e.message : String(e);
    if (msg.includes("inventory_movements_farm_operation_uidx")) {
      reject(
        operation,
        "duplicate_operation",
        "An inventory movement with this operationId already exists",
      );
    }
    throw e;
  }
}
