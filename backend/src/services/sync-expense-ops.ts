import { and, eq, isNull } from "drizzle-orm";
import type { Database } from "../db/client.js";
import {
  expenseCategories,
  expenses,
  syncChangeLog,
} from "../db/schema/index.js";
import { badRequest } from "../lib/http-error.js";
import {
  computeLineAmount,
  isPositiveMoney,
  parseMoneyString,
  parseVolumeString,
} from "../lib/money.js";
import type { ActiveMembership } from "./membership-guard.js";
import {
  assertCanEditExpenseCategories,
  assertCanEditExpenses,
} from "./membership-guard.js";
import {
  serializeExpense,
  serializeExpenseCategory,
} from "./sync-serializers.js";
import {
  closedYearMonthsForDates,
  PERIOD_CLOSED_CODE,
} from "./period-lock-service.js";
import {
  SyncOpError,
  type SyncOpResult,
  type SyncPushOperation,
} from "./sync-types.js";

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

async function assertExpenseDatesOpen(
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

function assertVersion(
  operation: SyncPushOperation,
  existingVersion: number,
  entityType: "expense_category" | "expense",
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
  entityType: "expense_category" | "expense",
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

export async function applyExpenseCategory(
  tx: Database,
  membership: ActiveMembership,
  operation: SyncPushOperation,
): Promise<SyncOpResult> {
  assertCanEditExpenseCategories(membership);

  const [existing] = await tx
    .select()
    .from(expenseCategories)
    .where(
      and(
        eq(expenseCategories.id, operation.entityId),
        eq(expenseCategories.farmId, membership.farmId),
      ),
    )
    .limit(1);

  if (operation.op === "delete") {
    if (!existing || existing.deletedAt) {
      return {
        operationId: operation.operationId,
        status: "applied",
        entityType: "expense_category",
        entityId: operation.entityId,
        version: existing?.version ?? 0,
        deleted: true,
        record: existing ? serializeExpenseCategory(existing) : undefined,
      };
    }
    assertVersion(
      operation,
      existing.version,
      "expense_category",
      serializeExpenseCategory(existing),
    );
    const nextVersion = existing.version + 1;
    const now = new Date();
    const [updated] = await tx
      .update(expenseCategories)
      .set({
        status: "INACTIVE",
        version: nextVersion,
        deletedAt: now,
        updatedAt: now,
        updatedBy: membership.userId,
      })
      .where(eq(expenseCategories.id, existing.id))
      .returning();
    await logChange(
      tx,
      membership.farmId,
      "expense_category",
      existing.id,
      "delete",
      nextVersion,
      serializeExpenseCategory(updated),
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "expense_category",
      entityId: existing.id,
      version: nextVersion,
      deleted: true,
      record: serializeExpenseCategory(updated),
    };
  }

  const name = asRequiredString(operation.payload?.name, "name");
  const sortOrder =
    typeof operation.payload?.sortOrder === "number"
      ? operation.payload.sortOrder
      : 0;
  const statusRaw = asOptionalString(operation.payload?.status) ?? "ACTIVE";
  if (statusRaw !== "ACTIVE" && statusRaw !== "INACTIVE") {
    reject(operation, "validation", "status must be ACTIVE or INACTIVE");
  }
  const isSystemDefault = Boolean(operation.payload?.isSystemDefault);

  if (!existing) {
    if (operation.expectedVersion != null && operation.expectedVersion !== 0) {
      throw new SyncOpError({
        operationId: operation.operationId,
        status: "conflict",
        entityType: "expense_category",
        entityId: operation.entityId,
        code: "version_conflict",
        message: "Record does not exist on server but expectedVersion was set",
        serverVersion: 0,
        serverRecord: null,
      });
    }
    const [created] = await tx
      .insert(expenseCategories)
      .values({
        id: operation.entityId,
        farmId: membership.farmId,
        name,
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
      "expense_category",
      created.id,
      "upsert",
      created.version,
      serializeExpenseCategory(created),
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "expense_category",
      entityId: created.id,
      version: created.version,
      deleted: false,
      record: serializeExpenseCategory(created),
    };
  }

  assertVersion(
    operation,
    existing.version,
    "expense_category",
    serializeExpenseCategory(existing),
  );
  const nextVersion = existing.version + 1;
  const now = new Date();
  const [updated] = await tx
    .update(expenseCategories)
    .set({
      name,
      sortOrder,
      status: statusRaw,
      // Preserve historical name changes; keep isSystemDefault from existing
      version: nextVersion,
      deletedAt: null,
      updatedAt: now,
      updatedBy: membership.userId,
    })
    .where(eq(expenseCategories.id, existing.id))
    .returning();
  await logChange(
    tx,
    membership.farmId,
    "expense_category",
    updated.id,
    "upsert",
    nextVersion,
    serializeExpenseCategory(updated),
  );
  return {
    operationId: operation.operationId,
    status: "applied",
    entityType: "expense_category",
    entityId: updated.id,
    version: nextVersion,
    deleted: false,
    record: serializeExpenseCategory(updated),
  };
}

export async function applyExpense(
  tx: Database,
  membership: ActiveMembership,
  operation: SyncPushOperation,
): Promise<SyncOpResult> {
  assertCanEditExpenses(membership);

  const [existing] = await tx
    .select()
    .from(expenses)
    .where(
      and(
        eq(expenses.id, operation.entityId),
        eq(expenses.farmId, membership.farmId),
      ),
    )
    .limit(1);

  if (operation.op === "delete") {
    if (!existing || existing.voidedAt || existing.deletedAt) {
      return {
        operationId: operation.operationId,
        status: "applied",
        entityType: "expense",
        entityId: operation.entityId,
        version: existing?.version ?? 0,
        deleted: true,
        record: existing ? serializeExpense(existing) : undefined,
      };
    }
    await assertExpenseDatesOpen(tx, membership.farmId, operation, [
      existing.expenseDate,
    ]);
    assertVersion(
      operation,
      existing.version,
      "expense",
      serializeExpense(existing),
    );
    const nextVersion = existing.version + 1;
    const now = new Date();
    const [updated] = await tx
      .update(expenses)
      .set({
        version: nextVersion,
        voidedAt: now,
        deletedAt: now,
        updatedAt: now,
        updatedBy: membership.userId,
      })
      .where(eq(expenses.id, existing.id))
      .returning();
    await logChange(
      tx,
      membership.farmId,
      "expense",
      existing.id,
      "delete",
      nextVersion,
      serializeExpense(updated),
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "expense",
      entityId: existing.id,
      version: nextVersion,
      deleted: true,
      record: serializeExpense(updated),
    };
  }

  const categoryId = asRequiredString(operation.payload?.categoryId, "categoryId");
  const expenseDate = asDateString(operation.payload?.expenseDate, "expenseDate");
  await assertExpenseDatesOpen(tx, membership.farmId, operation, [
    expenseDate,
    existing?.expenseDate,
  ]);
  const description = asRequiredString(operation.payload?.description, "description");
  const unit = asOptionalString(operation.payload?.unit) ?? "unit";
  const notes = asOptionalString(operation.payload?.notes);

  let quantity: string;
  let rate: string;
  try {
    quantity = parseVolumeString(operation.payload?.quantity, "quantity");
  } catch (e) {
    reject(operation, "validation", e instanceof Error ? e.message : "Invalid quantity");
  }
  try {
    rate = parseMoneyString(operation.payload?.rate, "rate");
    if (!isPositiveMoney(rate) && rate !== "0.00") {
      // allow zero rate? No — require > 0
      if (!isPositiveMoney(rate)) {
        reject(operation, "validation", "rate must be > 0");
      }
    }
  } catch (e) {
    reject(operation, "validation", e instanceof Error ? e.message : "Invalid rate");
  }
  const amount = computeLineAmount(quantity, rate);

  // Receipt metadata may arrive after binary upload; never invent keys from client alone
  // except mirroring a previously uploaded server key on edits.
  const receiptObjectKey = asOptionalString(operation.payload?.receiptObjectKey);
  const receiptContentType = asOptionalString(operation.payload?.receiptContentType);

  const [category] = await tx
    .select()
    .from(expenseCategories)
    .where(
      and(
        eq(expenseCategories.id, categoryId),
        eq(expenseCategories.farmId, membership.farmId),
        isNull(expenseCategories.deletedAt),
      ),
    )
    .limit(1);
  if (!category) {
    reject(operation, "dependency_missing", "Expense category not found on server");
  }
  if (category.status === "INACTIVE" && !existing) {
    reject(
      operation,
      "inactive_category",
      "Cannot create expenses under an inactive category",
    );
  }

  if (!existing) {
    if (operation.expectedVersion != null && operation.expectedVersion !== 0) {
      throw new SyncOpError({
        operationId: operation.operationId,
        status: "conflict",
        entityType: "expense",
        entityId: operation.entityId,
        code: "version_conflict",
        message: "Record does not exist on server but expectedVersion was set",
        serverVersion: 0,
        serverRecord: null,
      });
    }
    const [created] = await tx
      .insert(expenses)
      .values({
        id: operation.entityId,
        farmId: membership.farmId,
        categoryId,
        expenseDate,
        description,
        quantity,
        unit,
        rate,
        amount,
        notes,
        receiptObjectKey: null,
        receiptContentType: null,
        version: 1,
        createdBy: membership.userId,
        updatedBy: membership.userId,
      })
      .returning();
    await logChange(
      tx,
      membership.farmId,
      "expense",
      created.id,
      "upsert",
      created.version,
      serializeExpense(created),
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "expense",
      entityId: created.id,
      version: created.version,
      deleted: false,
      record: serializeExpense(created),
    };
  }

  assertVersion(
    operation,
    existing.version,
    "expense",
    serializeExpense(existing),
  );
  const nextVersion = existing.version + 1;
  const now = new Date();
  const [updated] = await tx
    .update(expenses)
    .set({
      categoryId,
      expenseDate,
      description,
      quantity,
      unit,
      rate,
      amount,
      notes,
      // Preserve server receipt unless client echoes the same key
      receiptObjectKey:
        receiptObjectKey && receiptObjectKey === existing.receiptObjectKey
          ? existing.receiptObjectKey
          : existing.receiptObjectKey,
      receiptContentType: existing.receiptContentType ?? receiptContentType,
      version: nextVersion,
      voidedAt: null,
      deletedAt: null,
      updatedAt: now,
      updatedBy: membership.userId,
    })
    .where(eq(expenses.id, existing.id))
    .returning();
  await logChange(
    tx,
    membership.farmId,
    "expense",
    updated.id,
    "upsert",
    nextVersion,
    serializeExpense(updated),
  );
  return {
    operationId: operation.operationId,
    status: "applied",
    entityType: "expense",
    entityId: updated.id,
    version: nextVersion,
    deleted: false,
    record: serializeExpense(updated),
  };
}
