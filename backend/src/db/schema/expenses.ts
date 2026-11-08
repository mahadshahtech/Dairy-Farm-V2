import {
  bigint,
  boolean,
  date,
  index,
  integer,
  numeric,
  pgTable,
  text,
  timestamp,
  uuid,
  varchar,
} from "drizzle-orm/pg-core";
import { expenseCategoryStatusEnum } from "./enums.js";
import { farms } from "./farms.js";
import { users } from "./users.js";

export const expenseCategories = pgTable(
  "expense_categories",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    name: varchar("name", { length: 120 }).notNull(),
    sortOrder: integer("sort_order").notNull().default(0),
    isSystemDefault: boolean("is_system_default").notNull().default(false),
    status: expenseCategoryStatusEnum("status").notNull().default("ACTIVE"),
    version: bigint("version", { mode: "number" }).notNull().default(1),
    createdBy: uuid("created_by").references(() => users.id, {
      onDelete: "set null",
    }),
    updatedBy: uuid("updated_by").references(() => users.id, {
      onDelete: "set null",
    }),
    createdAt: timestamp("created_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
    deletedAt: timestamp("deleted_at", { withTimezone: true }),
  },
  (table) => [
    index("expense_categories_farm_idx").on(table.farmId),
    index("expense_categories_farm_status_idx").on(table.farmId, table.status),
    index("expense_categories_farm_updated_idx").on(table.farmId, table.updatedAt),
  ],
);

export const expenses = pgTable(
  "expenses",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    categoryId: uuid("category_id")
      .notNull()
      .references(() => expenseCategories.id, { onDelete: "restrict" }),
    expenseDate: date("expense_date").notNull(),
    description: varchar("description", { length: 300 }).notNull(),
    quantity: numeric("quantity", { precision: 14, scale: 3 }).notNull(),
    unit: varchar("unit", { length: 32 }).notNull().default("unit"),
    rate: numeric("rate", { precision: 14, scale: 2 }).notNull(),
    /** Server-computed quantity × rate. */
    amount: numeric("amount", { precision: 14, scale: 2 }).notNull(),
    notes: text("notes"),
    receiptObjectKey: varchar("receipt_object_key", { length: 512 }),
    receiptContentType: varchar("receipt_content_type", { length: 128 }),
    version: bigint("version", { mode: "number" }).notNull().default(1),
    createdBy: uuid("created_by").references(() => users.id, {
      onDelete: "set null",
    }),
    updatedBy: uuid("updated_by").references(() => users.id, {
      onDelete: "set null",
    }),
    createdAt: timestamp("created_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
    voidedAt: timestamp("voided_at", { withTimezone: true }),
    deletedAt: timestamp("deleted_at", { withTimezone: true }),
  },
  (table) => [
    index("expenses_farm_idx").on(table.farmId),
    index("expenses_farm_date_idx").on(table.farmId, table.expenseDate),
    index("expenses_farm_category_idx").on(table.farmId, table.categoryId),
    index("expenses_farm_updated_idx").on(table.farmId, table.updatedAt),
  ],
);

export { DEFAULT_EXPENSE_CATEGORIES } from "../../lib/expense-category-defaults.js";

export type ExpenseCategory = typeof expenseCategories.$inferSelect;
export type Expense = typeof expenses.$inferSelect;
