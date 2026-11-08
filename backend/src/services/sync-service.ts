import { and, asc, eq, gt, isNull } from "drizzle-orm";
import type { Database } from "../db/client.js";
import {
  customerPayments,
  customers,
  farms,
  milkSales,
  syncChangeLog,
  syncOperationReceipts,
  syncProbes,
} from "../db/schema/index.js";
import { badRequest, forbidden } from "../lib/http-error.js";
import {
  computeSaleAmount,
  isPositiveMoney,
  money2,
  parseMoneyString,
  parseVolumeString,
} from "../lib/money.js";
import { LedgerService } from "./ledger-service.js";
import {
  assertCanEditCustomers,
  assertCanEditMilkSales,
  assertCanEditPayments,
  assertCanMutateEntity,
  requireActiveMembership,
  type ActiveMembership,
} from "./membership-guard.js";
import {
  serializeCustomer,
  serializeMilkSale,
  serializePayment,
  serializeProbe,
} from "./sync-serializers.js";

import { applyCattle, applyMilkProduction } from "./sync-cattle-ops.js";
import {
  applyBreedingEvent,
  applyFeedConsumption,
  applyFeedType,
  applyHealthEvent,
} from "./sync-care-ops.js";
import { applyCareActivity } from "./sync-care-activity-ops.js";
import { applyExpense, applyExpenseCategory } from "./sync-expense-ops.js";
import {
  applyInventoryCategory,
  applyInventoryItem,
  applyInventoryMovement,
} from "./sync-inventory-ops.js";
import {
  closedYearMonthsForDates,
  PERIOD_CLOSED_CODE,
} from "./period-lock-service.js";
import {
  entityPriority,
  isEntityType,
  SyncOpError,
  SYNC_ENTITY_TYPES,
  type SyncEntityType,
  type SyncOpResult,
  type SyncPushOperation,
} from "./sync-types.js";

export {
  SYNC_ENTITY_TYPES,
  SyncOpError,
  type SyncEntityType,
  type SyncOpResult,
  type SyncPushOperation,
};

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

export class SyncService {
  constructor(private readonly db: Database) {}

  async push(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    operations: SyncPushOperation[];
  }): Promise<{ results: SyncOpResult[] }> {
    const membership = await requireActiveMembership(this.db, params);
    if (membership.farmId !== params.farmId) {
      throw forbidden("Farm isolation violation");
    }

    // Ensure stable default categories exist before expense/inventory ops arrive offline-first.
    const { ExpenseService } = await import("./expense-service.js");
    await new ExpenseService(this.db).ensureDefaultCategories(
      membership.farmId,
      membership.userId,
    );
    const { InventoryService } = await import("./inventory-service.js");
    await new InventoryService(this.db).ensureDefaultCategories(
      membership.farmId,
      membership.userId,
    );

    const ordered = [...params.operations].sort(
      (a, b) => entityPriority(a.entityType) - entityPriority(b.entityType),
    );

    const results: SyncOpResult[] = [];
    for (const operation of ordered) {
      results.push(await this.applyOne(membership, operation));
    }
    return { results };
  }

  async pull(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    cursor: number;
    limit: number;
  }) {
    await requireActiveMembership(this.db, params);
    // Ensure finance-ready default categories exist and appear in change-log.
    const { ExpenseService } = await import("./expense-service.js");
    await new ExpenseService(this.db).ensureDefaultCategories(
      params.farmId,
      params.userId,
    );
    const { InventoryService } = await import("./inventory-service.js");
    await new InventoryService(this.db).ensureDefaultCategories(
      params.farmId,
      params.userId,
    );

    const rows = await this.db
      .select()
      .from(syncChangeLog)
      .where(
        and(
          eq(syncChangeLog.farmId, params.farmId),
          gt(syncChangeLog.seq, params.cursor),
        ),
      )
      .orderBy(asc(syncChangeLog.seq))
      .limit(params.limit);

    const nextCursor =
      rows.length > 0 ? rows[rows.length - 1]!.seq : params.cursor;

    return {
      cursor: params.cursor,
      nextCursor,
      hasMore: rows.length === params.limit,
      changes: rows.map((row) => ({
        seq: row.seq,
        entityType: row.entityType,
        entityId: row.entityId,
        operation: row.operation,
        version: row.version,
        payload: row.payload,
        changedAt: row.changedAt.toISOString(),
      })),
    };
  }

  private async applyOne(
    membership: ActiveMembership,
    operation: SyncPushOperation,
  ): Promise<SyncOpResult> {
    if (!isEntityType(operation.entityType)) {
      return {
        operationId: operation.operationId,
        status: "rejected",
        entityType: operation.entityType,
        entityId: operation.entityId,
        code: "unsupported_entity",
        message: "Entity type is not allowlisted for sync",
      };
    }

    try {
      assertCanMutateEntity(
        membership,
        operation.entityType,
        operation.op,
        operation,
      );
    } catch (error) {
      return {
        operationId: operation.operationId,
        status: "rejected",
        entityType: operation.entityType,
        entityId: operation.entityId,
        code: "forbidden",
        message: error instanceof Error ? error.message : "Forbidden",
      };
    }

    const [existingReceipt] = await this.db
      .select()
      .from(syncOperationReceipts)
      .where(
        and(
          eq(syncOperationReceipts.farmId, membership.farmId),
          eq(syncOperationReceipts.operationId, operation.operationId),
        ),
      )
      .limit(1);

    if (existingReceipt) {
      const prior = existingReceipt.result as SyncOpResult;
      if (prior.status === "applied" || prior.status === "duplicate") {
        return {
          operationId: operation.operationId,
          status: "duplicate",
          entityType: prior.entityType as SyncEntityType,
          entityId: prior.entityId,
          version: prior.version,
          deleted: prior.deleted,
          record: prior.record,
        };
      }
      return { ...prior, operationId: operation.operationId };
    }

    try {
      return await this.db.transaction(async (tx) => {
        const applied = await this.dispatch(
          tx as unknown as Database,
          membership,
          operation,
        );
        await tx.insert(syncOperationReceipts).values({
          farmId: membership.farmId,
          operationId: operation.operationId,
          entityType: operation.entityType,
          entityId: operation.entityId,
          result: applied,
        });
        return applied;
      });
    } catch (error) {
      if (error instanceof SyncOpError) {
        await this.db
          .insert(syncOperationReceipts)
          .values({
            farmId: membership.farmId,
            operationId: operation.operationId,
            entityType: operation.entityType,
            entityId: operation.entityId,
            result: error.syncResult,
          })
          .onConflictDoNothing();
        return error.syncResult;
      }
      throw error;
    }
  }

  private async dispatch(
    tx: Database,
    membership: ActiveMembership,
    operation: SyncPushOperation,
  ): Promise<SyncOpResult> {
    switch (operation.entityType as SyncEntityType) {
      case "sync_probe":
        return this.applySyncProbe(tx, membership, operation);
      case "customer":
        return this.applyCustomer(tx, membership, operation);
      case "milk_sale":
        return this.applyMilkSale(tx, membership, operation);
      case "customer_payment":
        return this.applyPayment(tx, membership, operation);
      case "expense_category":
        return applyExpenseCategory(tx, membership, operation);
      case "inventory_category":
        return applyInventoryCategory(tx, membership, operation);
      case "inventory_item":
        return applyInventoryItem(tx, membership, operation);
      case "expense":
        return applyExpense(tx, membership, operation);
      case "inventory_movement":
        return applyInventoryMovement(tx, membership, operation);
      case "care_activity":
        return applyCareActivity(tx, membership, operation);
      case "cattle":
        return applyCattle(tx, membership, operation);
      case "milk_production":
        return applyMilkProduction(tx, membership, operation);
      case "feed_type":
        return applyFeedType(tx, membership, operation);
      case "feed_consumption":
        return applyFeedConsumption(tx, membership, operation);
      case "health_event":
        return applyHealthEvent(tx, membership, operation);
      case "breeding_event":
        return applyBreedingEvent(tx, membership, operation);
      default:
        return {
          operationId: operation.operationId,
          status: "rejected",
          entityType: operation.entityType,
          entityId: operation.entityId,
          code: "unsupported_entity",
          message: "Entity type is not allowlisted for sync",
        };
    }
  }

  private assertVersion(
    operation: SyncPushOperation,
    existingVersion: number,
    entityType: SyncEntityType,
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

  private reject(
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

  private async assertFinancialDatesOpen(
    tx: Database,
    farmId: string,
    operation: SyncPushOperation,
    dates: Array<string | null | undefined>,
  ): Promise<void> {
    const closed = await closedYearMonthsForDates(tx, farmId, dates);
    if (closed.length > 0) {
      this.reject(
        operation,
        PERIOD_CLOSED_CODE,
        `Accounting period ${closed.join(", ")} is closed. Owner must reopen before this operation can apply. Local copy remains for recovery.`,
      );
    }
  }

  // ── sync_probe ──────────────────────────────────────────────

  private async applySyncProbe(
    tx: Database,
    membership: ActiveMembership,
    operation: SyncPushOperation,
  ): Promise<SyncOpResult> {
    const [existing] = await tx
      .select()
      .from(syncProbes)
      .where(
        and(
          eq(syncProbes.id, operation.entityId),
          eq(syncProbes.farmId, membership.farmId),
        ),
      )
      .limit(1);

    if (operation.op === "delete") {
      if (!existing) {
        return {
          operationId: operation.operationId,
          status: "applied",
          entityType: "sync_probe",
          entityId: operation.entityId,
          version: 0,
          deleted: true,
        };
      }
      if (existing.deletedAt) {
        return {
          operationId: operation.operationId,
          status: "applied",
          entityType: "sync_probe",
          entityId: existing.id,
          version: existing.version,
          deleted: true,
          record: serializeProbe(existing),
        };
      }
      this.assertVersion(
        operation,
        existing.version,
        "sync_probe",
        serializeProbe(existing),
      );
      const nextVersion = existing.version + 1;
      const now = new Date();
      const [updated] = await tx
        .update(syncProbes)
        .set({
          version: nextVersion,
          deletedAt: now,
          updatedAt: now,
          updatedBy: membership.userId,
        })
        .where(eq(syncProbes.id, existing.id))
        .returning();
      await this.logChange(tx, membership.farmId, "sync_probe", existing.id, "delete", nextVersion, serializeProbe(updated));
      return {
        operationId: operation.operationId,
        status: "applied",
        entityType: "sync_probe",
        entityId: existing.id,
        version: nextVersion,
        deleted: true,
        record: serializeProbe(updated),
      };
    }

    const title = asOptionalString(operation.payload?.title);
    if (!title) {
      throw badRequest("sync_probe upsert requires payload.title");
    }
    const body = asOptionalString(operation.payload?.body) ?? "";

    if (!existing) {
      if (operation.expectedVersion != null && operation.expectedVersion !== 0) {
        throw new SyncOpError({
          operationId: operation.operationId,
          status: "conflict",
          entityType: "sync_probe",
          entityId: operation.entityId,
          code: "version_conflict",
          message: "Record does not exist on server but expectedVersion was set",
          serverVersion: 0,
          serverRecord: null,
        });
      }
      const [created] = await tx
        .insert(syncProbes)
        .values({
          id: operation.entityId,
          farmId: membership.farmId,
          title,
          body,
          version: 1,
          createdBy: membership.userId,
          updatedBy: membership.userId,
        })
        .returning();
      await this.logChange(tx, membership.farmId, "sync_probe", created.id, "upsert", created.version, serializeProbe(created));
      return {
        operationId: operation.operationId,
        status: "applied",
        entityType: "sync_probe",
        entityId: created.id,
        version: created.version,
        deleted: false,
        record: serializeProbe(created),
      };
    }

    this.assertVersion(
      operation,
      existing.version,
      "sync_probe",
      serializeProbe(existing),
    );
    const nextVersion = existing.version + 1;
    const now = new Date();
    const [updated] = await tx
      .update(syncProbes)
      .set({
        title,
        body,
        version: nextVersion,
        deletedAt: null,
        updatedAt: now,
        updatedBy: membership.userId,
      })
      .where(eq(syncProbes.id, existing.id))
      .returning();
    await this.logChange(tx, membership.farmId, "sync_probe", updated.id, "upsert", nextVersion, serializeProbe(updated));
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "sync_probe",
      entityId: updated.id,
      version: nextVersion,
      deleted: false,
      record: serializeProbe(updated),
    };
  }

  // ── customer ────────────────────────────────────────────────

  private async applyCustomer(
    tx: Database,
    membership: ActiveMembership,
    operation: SyncPushOperation,
  ): Promise<SyncOpResult> {
    assertCanEditCustomers(membership);

    const [existing] = await tx
      .select()
      .from(customers)
      .where(
        and(
          eq(customers.id, operation.entityId),
          eq(customers.farmId, membership.farmId),
        ),
      )
      .limit(1);

    if (operation.op === "delete") {
      if (!existing || existing.deletedAt) {
        return {
          operationId: operation.operationId,
          status: "applied",
          entityType: "customer",
          entityId: operation.entityId,
          version: existing?.version ?? 0,
          deleted: true,
          record: existing ? serializeCustomer(existing) : undefined,
        };
      }
      this.assertVersion(
        operation,
        existing.version,
        "customer",
        serializeCustomer(existing),
      );
      const nextVersion = existing.version + 1;
      const now = new Date();
      const [updated] = await tx
        .update(customers)
        .set({
          status: "INACTIVE",
          version: nextVersion,
          deletedAt: now,
          updatedAt: now,
          updatedBy: membership.userId,
        })
        .where(eq(customers.id, existing.id))
        .returning();
      await this.logChange(tx, membership.farmId, "customer", existing.id, "delete", nextVersion, serializeCustomer(updated));
      return {
        operationId: operation.operationId,
        status: "applied",
        entityType: "customer",
        entityId: existing.id,
        version: nextVersion,
        deleted: true,
        record: serializeCustomer(updated),
      };
    }

    const name = asRequiredString(operation.payload?.name, "name");
    const phone = asOptionalString(operation.payload?.phone);
    const address = asOptionalString(operation.payload?.address);
    const notes = asOptionalString(operation.payload?.notes);
    const statusRaw = asOptionalString(operation.payload?.status) ?? "ACTIVE";
    if (statusRaw !== "ACTIVE" && statusRaw !== "INACTIVE") {
      this.reject(operation, "validation", "status must be ACTIVE or INACTIVE");
    }
    let defaultMilkRate: string | null = null;
    if (
      operation.payload?.defaultMilkRate !== undefined &&
      operation.payload?.defaultMilkRate !== null
    ) {
      try {
        defaultMilkRate = parseMoneyString(
          operation.payload.defaultMilkRate,
          "defaultMilkRate",
        );
        if (!isPositiveMoney(defaultMilkRate)) {
          this.reject(operation, "validation", "defaultMilkRate must be > 0");
        }
      } catch (e) {
        this.reject(
          operation,
          "validation",
          e instanceof Error ? e.message : "Invalid defaultMilkRate",
        );
      }
    }

    if (!existing) {
      if (operation.expectedVersion != null && operation.expectedVersion !== 0) {
        throw new SyncOpError({
          operationId: operation.operationId,
          status: "conflict",
          entityType: "customer",
          entityId: operation.entityId,
          code: "version_conflict",
          message: "Record does not exist on server but expectedVersion was set",
          serverVersion: 0,
          serverRecord: null,
        });
      }
      const [created] = await tx
        .insert(customers)
        .values({
          id: operation.entityId,
          farmId: membership.farmId,
          name,
          phone,
          address,
          notes,
          status: statusRaw,
          defaultMilkRate,
          version: 1,
          createdBy: membership.userId,
          updatedBy: membership.userId,
        })
        .returning();
      await this.logChange(tx, membership.farmId, "customer", created.id, "upsert", created.version, serializeCustomer(created));
      return {
        operationId: operation.operationId,
        status: "applied",
        entityType: "customer",
        entityId: created.id,
        version: created.version,
        deleted: false,
        record: serializeCustomer(created),
      };
    }

    this.assertVersion(
      operation,
      existing.version,
      "customer",
      serializeCustomer(existing),
    );
    const nextVersion = existing.version + 1;
    const now = new Date();
    const [updated] = await tx
      .update(customers)
      .set({
        name,
        phone,
        address,
        notes,
        status: statusRaw,
        defaultMilkRate,
        version: nextVersion,
        deletedAt: null,
        updatedAt: now,
        updatedBy: membership.userId,
      })
      .where(eq(customers.id, existing.id))
      .returning();
    await this.logChange(tx, membership.farmId, "customer", updated.id, "upsert", nextVersion, serializeCustomer(updated));
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "customer",
      entityId: updated.id,
      version: nextVersion,
      deleted: false,
      record: serializeCustomer(updated),
    };
  }

  // ── milk_sale ───────────────────────────────────────────────

  private async applyMilkSale(
    tx: Database,
    membership: ActiveMembership,
    operation: SyncPushOperation,
  ): Promise<SyncOpResult> {
    assertCanEditMilkSales(membership);

    const [existing] = await tx
      .select()
      .from(milkSales)
      .where(
        and(
          eq(milkSales.id, operation.entityId),
          eq(milkSales.farmId, membership.farmId),
        ),
      )
      .limit(1);

    if (operation.op === "delete") {
      // Soft-void financial records
      if (!existing || existing.voidedAt || existing.deletedAt) {
        return {
          operationId: operation.operationId,
          status: "applied",
          entityType: "milk_sale",
          entityId: operation.entityId,
          version: existing?.version ?? 0,
          deleted: true,
          record: existing ? serializeMilkSale(existing) : undefined,
        };
      }
      await this.assertFinancialDatesOpen(tx, membership.farmId, operation, [
        existing.saleDate,
      ]);
      this.assertVersion(
        operation,
        existing.version,
        "milk_sale",
        serializeMilkSale(existing),
      );
      const nextVersion = existing.version + 1;
      const now = new Date();
      const [updated] = await tx
        .update(milkSales)
        .set({
          version: nextVersion,
          voidedAt: now,
          deletedAt: now,
          updatedAt: now,
          updatedBy: membership.userId,
        })
        .where(eq(milkSales.id, existing.id))
        .returning();
      await this.logChange(tx, membership.farmId, "milk_sale", existing.id, "delete", nextVersion, serializeMilkSale(updated));
      return {
        operationId: operation.operationId,
        status: "applied",
        entityType: "milk_sale",
        entityId: existing.id,
        version: nextVersion,
        deleted: true,
        record: serializeMilkSale(updated),
      };
    }

    const customerId = asRequiredString(
      operation.payload?.customerId,
      "customerId",
    );
    const saleDate = asDateString(operation.payload?.saleDate, "saleDate");
    await this.assertFinancialDatesOpen(tx, membership.farmId, operation, [
      saleDate,
      existing?.saleDate,
    ]);
    let litres: string;
    let rate: string;
    try {
      litres = parseVolumeString(operation.payload?.litres, "litres");
    } catch (e) {
      this.reject(operation, "validation", e instanceof Error ? e.message : "Invalid litres");
    }
    try {
      rate = parseMoneyString(operation.payload?.rate, "rate");
      if (!isPositiveMoney(rate)) {
        this.reject(operation, "validation", "rate must be > 0");
      }
    } catch (e) {
      this.reject(operation, "validation", e instanceof Error ? e.message : "Invalid rate");
    }

    const saleTypeRaw = asRequiredString(operation.payload?.saleType, "saleType");
    if (saleTypeRaw !== "CASH" && saleTypeRaw !== "CREDIT") {
      this.reject(operation, "validation", "saleType must be CASH or CREDIT");
    }
    const notes = asOptionalString(operation.payload?.notes);
    const amount = computeSaleAmount(litres, rate);

    const [customer] = await tx
      .select()
      .from(customers)
      .where(
        and(
          eq(customers.id, customerId),
          eq(customers.farmId, membership.farmId),
          isNull(customers.deletedAt),
        ),
      )
      .limit(1);

    if (!customer) {
      this.reject(operation, "dependency_missing", "Customer not found on server");
    }
    if (customer.status === "INACTIVE" && !existing) {
      this.reject(
        operation,
        "inactive_customer",
        "Cannot create sales for inactive customers",
      );
    }

    if (!existing) {
      if (operation.expectedVersion != null && operation.expectedVersion !== 0) {
        throw new SyncOpError({
          operationId: operation.operationId,
          status: "conflict",
          entityType: "milk_sale",
          entityId: operation.entityId,
          code: "version_conflict",
          message: "Record does not exist on server but expectedVersion was set",
          serverVersion: 0,
          serverRecord: null,
        });
      }
      const [created] = await tx
        .insert(milkSales)
        .values({
          id: operation.entityId,
          farmId: membership.farmId,
          customerId,
          saleDate,
          litres,
          rate,
          amount,
          saleType: saleTypeRaw,
          notes,
          version: 1,
          createdBy: membership.userId,
          updatedBy: membership.userId,
        })
        .returning();
      await this.logChange(tx, membership.farmId, "milk_sale", created.id, "upsert", created.version, serializeMilkSale(created));

      // CASH sale may include a linked full payment in the same transaction
      // (avoids requiring paymentsEdit for routine cash sales).
      const cashPaymentId = asOptionalString(operation.payload?.cashPaymentId);
      if (saleTypeRaw === "CASH" && cashPaymentId) {
        await tx.insert(customerPayments).values({
          id: cashPaymentId,
          farmId: membership.farmId,
          customerId,
          milkSaleId: created.id,
          paidOn: saleDate,
          amount,
          method: "CASH",
          notes: "Auto cash payment for sale",
          version: 1,
          createdBy: membership.userId,
          updatedBy: membership.userId,
        });
        const [pay] = await tx
          .select()
          .from(customerPayments)
          .where(eq(customerPayments.id, cashPaymentId))
          .limit(1);
        if (pay) {
          await this.logChange(
            tx,
            membership.farmId,
            "customer_payment",
            pay.id,
            "upsert",
            pay.version,
            serializePayment(pay),
          );
        }
      }

      return {
        operationId: operation.operationId,
        status: "applied",
        entityType: "milk_sale",
        entityId: created.id,
        version: created.version,
        deleted: false,
        record: serializeMilkSale(created),
      };
    }

    this.assertVersion(
      operation,
      existing.version,
      "milk_sale",
      serializeMilkSale(existing),
    );
    const nextVersion = existing.version + 1;
    const now = new Date();
    const [updated] = await tx
      .update(milkSales)
      .set({
        customerId,
        saleDate,
        litres,
        rate,
        amount,
        saleType: saleTypeRaw,
        notes,
        version: nextVersion,
        voidedAt: null,
        deletedAt: null,
        updatedAt: now,
        updatedBy: membership.userId,
      })
      .where(eq(milkSales.id, existing.id))
      .returning();
    await this.logChange(tx, membership.farmId, "milk_sale", updated.id, "upsert", nextVersion, serializeMilkSale(updated));
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "milk_sale",
      entityId: updated.id,
      version: nextVersion,
      deleted: false,
      record: serializeMilkSale(updated),
    };
  }

  // ── customer_payment ────────────────────────────────────────

  private async applyPayment(
    tx: Database,
    membership: ActiveMembership,
    operation: SyncPushOperation,
  ): Promise<SyncOpResult> {
    assertCanEditPayments(membership);

    const ledger = new LedgerService(tx);

    const [existing] = await tx
      .select()
      .from(customerPayments)
      .where(
        and(
          eq(customerPayments.id, operation.entityId),
          eq(customerPayments.farmId, membership.farmId),
        ),
      )
      .limit(1);

    if (operation.op === "delete") {
      if (!existing || existing.voidedAt || existing.deletedAt) {
        return {
          operationId: operation.operationId,
          status: "applied",
          entityType: "customer_payment",
          entityId: operation.entityId,
          version: existing?.version ?? 0,
          deleted: true,
          record: existing ? serializePayment(existing) : undefined,
        };
      }
      await this.assertFinancialDatesOpen(tx, membership.farmId, operation, [
        existing.paidOn,
      ]);
      this.assertVersion(
        operation,
        existing.version,
        "customer_payment",
        serializePayment(existing),
      );
      const nextVersion = existing.version + 1;
      const now = new Date();
      const [updated] = await tx
        .update(customerPayments)
        .set({
          version: nextVersion,
          voidedAt: now,
          deletedAt: now,
          updatedAt: now,
          updatedBy: membership.userId,
        })
        .where(eq(customerPayments.id, existing.id))
        .returning();
      await this.logChange(tx, membership.farmId, "customer_payment", existing.id, "delete", nextVersion, serializePayment(updated));
      return {
        operationId: operation.operationId,
        status: "applied",
        entityType: "customer_payment",
        entityId: existing.id,
        version: nextVersion,
        deleted: true,
        record: serializePayment(updated),
      };
    }

    const customerId = asRequiredString(
      operation.payload?.customerId,
      "customerId",
    );
    const paidOn = asDateString(operation.payload?.paidOn, "paidOn");
    await this.assertFinancialDatesOpen(tx, membership.farmId, operation, [
      paidOn,
      existing?.paidOn,
    ]);
    let amount: string;
    try {
      amount = parseMoneyString(operation.payload?.amount, "amount");
      if (!isPositiveMoney(amount)) {
        this.reject(operation, "validation", "amount must be > 0");
      }
    } catch (e) {
      this.reject(operation, "validation", e instanceof Error ? e.message : "Invalid amount");
    }
    const methodRaw = asOptionalString(operation.payload?.method) ?? "CASH";
    if (methodRaw !== "CASH" && methodRaw !== "BANK" && methodRaw !== "OTHER") {
      this.reject(operation, "validation", "method must be CASH, BANK, or OTHER");
    }
    const notes = asOptionalString(operation.payload?.notes);
    const milkSaleId = asOptionalString(operation.payload?.milkSaleId);

    const [customer] = await tx
      .select()
      .from(customers)
      .where(
        and(
          eq(customers.id, customerId),
          eq(customers.farmId, membership.farmId),
          isNull(customers.deletedAt),
        ),
      )
      .limit(1);
    if (!customer) {
      this.reject(operation, "dependency_missing", "Customer not found on server");
    }

    if (milkSaleId) {
      const [sale] = await tx
        .select()
        .from(milkSales)
        .where(
          and(
            eq(milkSales.id, milkSaleId),
            eq(milkSales.farmId, membership.farmId),
            isNull(milkSales.deletedAt),
          ),
        )
        .limit(1);
      if (!sale) {
        this.reject(operation, "dependency_missing", "Milk sale not found on server");
      }
      if (sale.customerId !== customerId) {
        this.reject(operation, "validation", "milkSaleId does not belong to customer");
      }
    }

    try {
      await ledger.assertPaymentWithinOutstanding({
        farmId: membership.farmId,
        customerId,
        paymentAmount: amount,
        excludePaymentId: existing?.id,
      });
    } catch (e) {
      this.reject(
        operation,
        "over_allocation",
        e instanceof Error ? e.message : "Payment exceeds outstanding",
      );
    }

    if (!existing) {
      if (operation.expectedVersion != null && operation.expectedVersion !== 0) {
        throw new SyncOpError({
          operationId: operation.operationId,
          status: "conflict",
          entityType: "customer_payment",
          entityId: operation.entityId,
          code: "version_conflict",
          message: "Record does not exist on server but expectedVersion was set",
          serverVersion: 0,
          serverRecord: null,
        });
      }
      const [created] = await tx
        .insert(customerPayments)
        .values({
          id: operation.entityId,
          farmId: membership.farmId,
          customerId,
          milkSaleId,
          paidOn,
          amount,
          method: methodRaw,
          notes,
          version: 1,
          createdBy: membership.userId,
          updatedBy: membership.userId,
        })
        .returning();
      await this.logChange(tx, membership.farmId, "customer_payment", created.id, "upsert", created.version, serializePayment(created));
      return {
        operationId: operation.operationId,
        status: "applied",
        entityType: "customer_payment",
        entityId: created.id,
        version: created.version,
        deleted: false,
        record: serializePayment(created),
      };
    }

    this.assertVersion(
      operation,
      existing.version,
      "customer_payment",
      serializePayment(existing),
    );
    const nextVersion = existing.version + 1;
    const now = new Date();
    const [updated] = await tx
      .update(customerPayments)
      .set({
        customerId,
        milkSaleId,
        paidOn,
        amount,
        method: methodRaw,
        notes,
        version: nextVersion,
        voidedAt: null,
        deletedAt: null,
        updatedAt: now,
        updatedBy: membership.userId,
      })
      .where(eq(customerPayments.id, existing.id))
      .returning();
    await this.logChange(tx, membership.farmId, "customer_payment", updated.id, "upsert", nextVersion, serializePayment(updated));
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "customer_payment",
      entityId: updated.id,
      version: nextVersion,
      deleted: false,
      record: serializePayment(updated),
    };
  }

  private async logChange(
    tx: Database,
    farmId: string,
    entityType: SyncEntityType,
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
}

/** Resolve effective milk rate: customer override → farm default. */
export async function resolveDefaultMilkRate(
  db: Database,
  farmId: string,
  customerId: string,
): Promise<string | null> {
  const [customer] = await db
    .select()
    .from(customers)
    .where(
      and(eq(customers.id, customerId), eq(customers.farmId, farmId)),
    )
    .limit(1);
  if (customer?.defaultMilkRate) {
    return money2(customer.defaultMilkRate);
  }
  const [farm] = await db
    .select()
    .from(farms)
    .where(eq(farms.id, farmId))
    .limit(1);
  return farm?.defaultMilkRate ? money2(farm.defaultMilkRate) : null;
}
