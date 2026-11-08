import {
  bigint,
  date,
  index,
  numeric,
  pgTable,
  text,
  timestamp,
  uuid,
} from "drizzle-orm/pg-core";
import { customers } from "./customers.js";
import { milkSaleTypeEnum } from "./enums.js";
import { farms } from "./farms.js";
import { users } from "./users.js";

export const milkSales = pgTable(
  "milk_sales",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    customerId: uuid("customer_id")
      .notNull()
      .references(() => customers.id, { onDelete: "restrict" }),
    saleDate: date("sale_date").notNull(),
    litres: numeric("litres", { precision: 12, scale: 3 }).notNull(),
    rate: numeric("rate", { precision: 12, scale: 2 }).notNull(),
    /** Server-computed litres × rate (exact decimal). Never trust client totals. */
    amount: numeric("amount", { precision: 14, scale: 2 }).notNull(),
    saleType: milkSaleTypeEnum("sale_type").notNull(),
    notes: text("notes"),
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
    /** Soft void — financial records are not hard-deleted. */
    voidedAt: timestamp("voided_at", { withTimezone: true }),
    deletedAt: timestamp("deleted_at", { withTimezone: true }),
  },
  (table) => [
    index("milk_sales_farm_idx").on(table.farmId),
    index("milk_sales_farm_date_idx").on(table.farmId, table.saleDate),
    index("milk_sales_customer_idx").on(table.farmId, table.customerId),
    index("milk_sales_farm_updated_idx").on(table.farmId, table.updatedAt),
  ],
);

export type MilkSale = typeof milkSales.$inferSelect;
export type NewMilkSale = typeof milkSales.$inferInsert;
