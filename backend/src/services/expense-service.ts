import { and, asc, desc, eq, gte, isNull, lte, sql } from "drizzle-orm";
import { mkdir, writeFile } from "node:fs/promises";
import path from "node:path";
import type { Database } from "../db/client.js";
import { expenseCategories, expenses } from "../db/schema/index.js";
import { DEFAULT_EXPENSE_CATEGORIES } from "../lib/expense-category-defaults.js";
import { badRequest, notFound } from "../lib/http-error.js";
import { money2, volume3 } from "../lib/money.js";
import { stableExpenseCategoryId } from "../lib/stable-uuid.js";
import { requireActiveMembership } from "./membership-guard.js";
import {
  assertCanEditExpenses,
  assertCanViewExpenses,
} from "./permissions.js";
import {
  serializeExpense,
  serializeExpenseCategory,
} from "./sync-serializers.js";

export class ExpenseService {
  constructor(
    private readonly db: Database,
    private readonly uploadRoot = path.join(
      process.cwd(),
      process.env.UPLOAD_ROOT ?? "uploads",
      "receipts",
    ),
  ) {}

  async ensureDefaultCategories(farmId: string, userId: string | null) {
    const now = new Date();
    const { syncChangeLog } = await import("../db/schema/index.js");

    for (const [index, def] of DEFAULT_EXPENSE_CATEGORIES.entries()) {
      const id = stableExpenseCategoryId(farmId, def.slug);
      const [existing] = await this.db
        .select()
        .from(expenseCategories)
        .where(
          and(eq(expenseCategories.id, id), eq(expenseCategories.farmId, farmId)),
        )
        .limit(1);

      if (!existing) {
        const row = {
          id,
          farmId,
          name: def.name,
          sortOrder: index,
          isSystemDefault: true,
          status: "ACTIVE" as const,
          version: 1,
          createdBy: userId,
          updatedBy: userId,
          createdAt: now,
          updatedAt: now,
        };
        await this.db.insert(expenseCategories).values(row).onConflictDoNothing();
        await this.db.insert(syncChangeLog).values({
          farmId,
          entityType: "expense_category",
          entityId: id,
          operation: "upsert",
          version: 1,
          payload: serializeExpenseCategory({ ...row, deletedAt: null }),
        });
      }

      // Remap expenses from legacy random-id rows that share the default name.
      const legacyRows = await this.db
        .select()
        .from(expenseCategories)
        .where(
          and(
            eq(expenseCategories.farmId, farmId),
            eq(expenseCategories.name, def.name),
            isNull(expenseCategories.deletedAt),
          ),
        );
      for (const legacy of legacyRows) {
        if (legacy.id === id) continue;
        await this.db
          .update(expenses)
          .set({ categoryId: id, updatedAt: now })
          .where(
            and(eq(expenses.farmId, farmId), eq(expenses.categoryId, legacy.id)),
          );
        await this.db
          .update(expenseCategories)
          .set({
            deletedAt: now,
            status: "INACTIVE",
            updatedAt: now,
            version: legacy.version + 1,
          })
          .where(eq(expenseCategories.id, legacy.id));
      }
    }
  }

  async listCategories(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    includeInactive?: boolean;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewExpenses(membership);
    await this.ensureDefaultCategories(membership.farmId, membership.userId);

    const conditions = [
      eq(expenseCategories.farmId, membership.farmId),
      isNull(expenseCategories.deletedAt),
    ];
    if (!params.includeInactive) {
      conditions.push(eq(expenseCategories.status, "ACTIVE"));
    }
    const rows = await this.db
      .select()
      .from(expenseCategories)
      .where(and(...conditions))
      .orderBy(asc(expenseCategories.sortOrder), asc(expenseCategories.name));

    return { categories: rows.map(serializeExpenseCategory) };
  }

  async listExpenses(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    categoryId?: string;
    fromDate?: string;
    toDate?: string;
    includeVoided?: boolean;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewExpenses(membership);

    const conditions = [eq(expenses.farmId, membership.farmId)];
    if (!params.includeVoided) {
      conditions.push(isNull(expenses.voidedAt));
      conditions.push(isNull(expenses.deletedAt));
    }
    if (params.categoryId) {
      conditions.push(eq(expenses.categoryId, params.categoryId));
    }
    if (params.fromDate) conditions.push(gte(expenses.expenseDate, params.fromDate));
    if (params.toDate) conditions.push(lte(expenses.expenseDate, params.toDate));

    const rows = await this.db
      .select()
      .from(expenses)
      .where(and(...conditions))
      .orderBy(desc(expenses.expenseDate), desc(expenses.updatedAt));

    const [agg] = await this.db
      .select({
        totalAmount: sql<string>`coalesce(sum(${expenses.amount}), 0)`,
      })
      .from(expenses)
      .where(and(...conditions));

    const byCategory = await this.db
      .select({
        categoryId: expenses.categoryId,
        totalAmount: sql<string>`coalesce(sum(${expenses.amount}), 0)`,
        count: sql<number>`count(*)::int`,
      })
      .from(expenses)
      .where(and(...conditions))
      .groupBy(expenses.categoryId);

    return {
      expenses: rows.map(serializeExpense),
      totals: {
        totalAmount: money2(agg?.totalAmount ?? "0"),
        count: rows.length,
      },
      byCategory: byCategory.map((row) => ({
        categoryId: row.categoryId,
        totalAmount: money2(row.totalAmount),
        count: row.count,
      })),
    };
  }

  async getExpense(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    expenseId: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewExpenses(membership);
    const [row] = await this.db
      .select()
      .from(expenses)
      .where(
        and(
          eq(expenses.id, params.expenseId),
          eq(expenses.farmId, membership.farmId),
        ),
      )
      .limit(1);
    if (!row) throw notFound("Expense not found");
    return { expense: serializeExpense(row) };
  }

  async monthlyOverview(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    yearMonth: string;
  }) {
    if (!/^\d{4}-\d{2}$/.test(params.yearMonth)) {
      throw badRequest("yearMonth must be YYYY-MM");
    }
    const fromDate = `${params.yearMonth}-01`;
    const [y, m] = params.yearMonth.split("-").map(Number);
    const lastDay = new Date(y!, m!, 0).getDate();
    const toDate = `${params.yearMonth}-${String(lastDay).padStart(2, "0")}`;
    return this.listExpenses({ ...params, fromDate, toDate });
  }

  /**
   * Stores receipt bytes on disk; updates expense receipt fields + version.
   * Does not trust client-provided object keys.
   */
  async uploadReceipt(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    expenseId: string;
    contentType: string;
    dataBase64: string;
    expectedVersion: number;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanEditExpenses(membership);

    if (!params.contentType.startsWith("image/")) {
      throw badRequest("Only image receipts are supported");
    }
    let buffer: Buffer;
    try {
      buffer = Buffer.from(params.dataBase64, "base64");
    } catch {
      throw badRequest("Invalid receipt payload");
    }
    if (buffer.length === 0 || buffer.length > 5 * 1024 * 1024) {
      throw badRequest("Receipt must be between 1 byte and 5MB");
    }

    const [existing] = await this.db
      .select()
      .from(expenses)
      .where(
        and(
          eq(expenses.id, params.expenseId),
          eq(expenses.farmId, membership.farmId),
        ),
      )
      .limit(1);
    if (!existing || existing.deletedAt) throw notFound("Expense not found");
    if (existing.version !== params.expectedVersion) {
      throw badRequest("expectedVersion does not match server version", "version_conflict");
    }
    const { assertAccountingDatesWritable } = await import(
      "./period-lock-service.js"
    );
    await assertAccountingDatesWritable(this.db, membership.farmId, [
      existing.expenseDate,
    ]);

    const ext =
      params.contentType === "image/png"
        ? "png"
        : params.contentType === "image/webp"
          ? "webp"
          : "jpg";
    const objectKey = `${membership.farmId}/${params.expenseId}.${ext}`;
    const absDir = path.join(this.uploadRoot, membership.farmId);
    await mkdir(absDir, { recursive: true });
    await writeFile(path.join(this.uploadRoot, objectKey), buffer);

    const nextVersion = existing.version + 1;
    const now = new Date();
    const [updated] = await this.db
      .update(expenses)
      .set({
        receiptObjectKey: objectKey,
        receiptContentType: params.contentType,
        version: nextVersion,
        updatedAt: now,
        updatedBy: membership.userId,
      })
      .where(eq(expenses.id, existing.id))
      .returning();

    const { syncChangeLog } = await import("../db/schema/index.js");
    await this.db.insert(syncChangeLog).values({
      farmId: membership.farmId,
      entityType: "expense",
      entityId: updated.id,
      operation: "upsert",
      version: nextVersion,
      payload: serializeExpense(updated),
    });

    return { expense: serializeExpense(updated) };
  }
}

export function formatQuantity(value: string): string {
  return volume3(value);
}
