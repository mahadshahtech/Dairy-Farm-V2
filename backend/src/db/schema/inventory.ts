import {
  bigint,
  boolean,
  date,
  index,
  jsonb,
  numeric,
  pgTable,
  text,
  timestamp,
  uniqueIndex,
  uuid,
} from "drizzle-orm/pg-core";
import { expenses } from "./expenses.js";
import { farms } from "./farms.js";
import { users } from "./users.js";

/**
 * Phase 11B inventory — stock catalog + append-oriented ledger.
 * Consumption→care deductions are Phase 11C (not here).
 * Purchases do NOT auto-post expenses; optional linkedExpenseId only.
 */

export const inventoryCategories = pgTable(
  "inventory_categories",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    name: text("name").notNull(),
    slug: text("slug"),
    sortOrder: bigint("sort_order", { mode: "number" }).notNull().default(0),
    isSystemDefault: boolean("is_system_default").notNull().default(false),
    status: text("status").notNull().default("ACTIVE"),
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
    index("inventory_categories_farm_idx").on(table.farmId),
    index("inventory_categories_farm_updated_idx").on(
      table.farmId,
      table.updatedAt,
    ),
    uniqueIndex("inventory_categories_farm_name_uidx").on(
      table.farmId,
      table.name,
    ),
  ],
);

export const inventoryItems = pgTable(
  "inventory_items",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    categoryId: uuid("category_id")
      .notNull()
      .references(() => inventoryCategories.id, { onDelete: "restrict" }),
    name: text("name").notNull(),
    /** Ledger unit (kg, g, L, ml, tablet, bottle, bag, piece). */
    baseUnit: text("base_unit").notNull(),
    /**
     * Explicit conversion: entryUnit → multiplier to baseUnit.
     * Example: baseUnit=kg, { "bag": "50" } means 1 bag = 50 kg.
     * Mass/volume SI pairs (g/kg, ml/L) are built-in and need not be listed.
     */
    conversionFactors: jsonb("conversion_factors")
      .$type<Record<string, string>>()
      .notNull()
      .default({}),
    reorderLevel: numeric("reorder_level", { precision: 14, scale: 6 })
      .notNull()
      .default("0"),
    notes: text("notes"),
    status: text("status").notNull().default("ACTIVE"),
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
    index("inventory_items_farm_idx").on(table.farmId),
    index("inventory_items_farm_category_idx").on(table.farmId, table.categoryId),
    index("inventory_items_farm_updated_idx").on(table.farmId, table.updatedAt),
    uniqueIndex("inventory_items_farm_name_uidx").on(table.farmId, table.name),
  ],
);

/**
 * Stock ledger. qty_delta_base is signed in baseUnit.
 * Voiding sets voided_at; balances exclude voided rows (no silent rewrite).
 */
export const inventoryMovements = pgTable(
  "inventory_movements",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    itemId: uuid("item_id")
      .notNull()
      .references(() => inventoryItems.id, { onDelete: "restrict" }),
    /** RECEIPT | WASTE | ADJUSTMENT | CORRECTION | CONSUMPTION (11C care) */
    movementType: text("movement_type").notNull(),
    /** Phase 11C: set when movement was created by a care activity. */
    activityId: uuid("activity_id"),
    activityLineId: uuid("activity_line_id"),
    businessDate: date("business_date").notNull(),
    /** Quantity in the unit the user entered (always > 0). */
    entryQty: numeric("entry_qty", { precision: 14, scale: 6 }).notNull(),
    entryUnit: text("entry_unit").notNull(),
    /** Signed delta in item baseUnit (RECEIPT +, WASTE −, ADJUSTMENT/CORRECTION signed). */
    qtyDeltaBase: numeric("qty_delta_base", { precision: 14, scale: 6 }).notNull(),
    unitCost: numeric("unit_cost", { precision: 14, scale: 2 }),
    /** entryQty × unitCost when both present — inventory metadata only, not P&L. */
    lineCost: numeric("line_cost", { precision: 14, scale: 2 }),
    supplier: text("supplier"),
    notes: text("notes"),
    /**
     * Optional link to an existing expense. Does not create expenses.
     * Idempotent: at most one non-voided RECEIPT per expenseId per farm.
     */
    linkedExpenseId: uuid("linked_expense_id").references(() => expenses.id, {
      onDelete: "set null",
    }),
    /** Client sync operation id — unique per farm for idempotency. */
    operationId: uuid("operation_id").notNull(),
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
    index("inventory_movements_farm_idx").on(table.farmId),
    index("inventory_movements_farm_item_idx").on(table.farmId, table.itemId),
    index("inventory_movements_farm_date_idx").on(
      table.farmId,
      table.businessDate,
    ),
    index("inventory_movements_farm_updated_idx").on(
      table.farmId,
      table.updatedAt,
    ),
    uniqueIndex("inventory_movements_farm_operation_uidx").on(
      table.farmId,
      table.operationId,
    ),
  ],
);

export type InventoryCategory = typeof inventoryCategories.$inferSelect;
export type InventoryItem = typeof inventoryItems.$inferSelect;
export type InventoryMovement = typeof inventoryMovements.$inferSelect;
