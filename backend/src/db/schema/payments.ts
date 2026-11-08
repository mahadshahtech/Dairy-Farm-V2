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
import { paymentMethodEnum } from "./enums.js";
import { farms } from "./farms.js";
import { milkSales } from "./milk-sales.js";
import { users } from "./users.js";

/**
 * Customer-level payment ledger (Phase 3 minimum).
 * Outstanding = sum(active sale amounts) − sum(active payment amounts).
 * Optional milkSaleId links a cash/partial payment to the sale that triggered it.
 */
export const customerPayments = pgTable(
  "customer_payments",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    customerId: uuid("customer_id")
      .notNull()
      .references(() => customers.id, { onDelete: "restrict" }),
    milkSaleId: uuid("milk_sale_id").references(() => milkSales.id, {
      onDelete: "set null",
    }),
    paidOn: date("paid_on").notNull(),
    amount: numeric("amount", { precision: 14, scale: 2 }).notNull(),
    method: paymentMethodEnum("method").notNull().default("CASH"),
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
    voidedAt: timestamp("voided_at", { withTimezone: true }),
    deletedAt: timestamp("deleted_at", { withTimezone: true }),
  },
  (table) => [
    index("customer_payments_farm_idx").on(table.farmId),
    index("customer_payments_customer_idx").on(table.farmId, table.customerId),
    index("customer_payments_sale_idx").on(table.milkSaleId),
    index("customer_payments_farm_updated_idx").on(table.farmId, table.updatedAt),
  ],
);

export type CustomerPayment = typeof customerPayments.$inferSelect;
export type NewCustomerPayment = typeof customerPayments.$inferInsert;
