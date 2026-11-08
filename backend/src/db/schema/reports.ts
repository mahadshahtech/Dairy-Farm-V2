import {
  bigint,
  date,
  index,
  numeric,
  pgTable,
  text,
  timestamp,
  uniqueIndex,
  uuid,
  varchar,
} from "drizzle-orm/pg-core";
import { customers } from "./customers.js";
import { farms } from "./farms.js";
import { milkSales } from "./milk-sales.js";
import { users } from "./users.js";

/**
 * Milk-sale invoices — unique invoice_number per farm.
 * Number format: INV-YYYYMM-#### (farm timezone month).
 */
export const salesInvoices = pgTable(
  "sales_invoices",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    milkSaleId: uuid("milk_sale_id")
      .notNull()
      .references(() => milkSales.id, { onDelete: "restrict" }),
    customerId: uuid("customer_id")
      .notNull()
      .references(() => customers.id, { onDelete: "restrict" }),
    invoiceNumber: varchar("invoice_number", { length: 32 }).notNull(),
    issueDate: date("issue_date").notNull(),
    saleDate: date("sale_date").notNull(),
    litres: numeric("litres", { precision: 12, scale: 3 }).notNull(),
    rate: numeric("rate", { precision: 12, scale: 2 }).notNull(),
    totalAmount: numeric("total_amount", { precision: 14, scale: 2 }).notNull(),
    paidAmount: numeric("paid_amount", { precision: 14, scale: 2 })
      .notNull()
      .default("0.00"),
    remainingBalance: numeric("remaining_balance", {
      precision: 14,
      scale: 2,
    }).notNull(),
    /** UNPAID | PARTIAL | PAID | VOID */
    paymentStatus: text("payment_status").notNull().default("UNPAID"),
    notes: text("notes"),
    version: bigint("version", { mode: "number" }).notNull().default(1),
    createdBy: uuid("created_by").references(() => users.id, {
      onDelete: "set null",
    }),
    createdAt: timestamp("created_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
    voidedAt: timestamp("voided_at", { withTimezone: true }),
  },
  (table) => [
    uniqueIndex("sales_invoices_farm_number_uidx").on(
      table.farmId,
      table.invoiceNumber,
    ),
    uniqueIndex("sales_invoices_farm_sale_uidx").on(
      table.farmId,
      table.milkSaleId,
    ),
    index("sales_invoices_farm_idx").on(table.farmId),
    index("sales_invoices_customer_idx").on(table.farmId, table.customerId),
  ],
);

/** Per-farm monthly invoice sequence for INV-YYYYMM-####. */
export const farmInvoiceSequences = pgTable(
  "farm_invoice_sequences",
  {
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    yearMonth: varchar("year_month", { length: 7 }).notNull(),
    nextSeq: bigint("next_seq", { mode: "number" }).notNull().default(1),
  },
  (table) => [
    uniqueIndex("farm_invoice_sequences_farm_ym_uidx").on(
      table.farmId,
      table.yearMonth,
    ),
  ],
);

export type SalesInvoice = typeof salesInvoices.$inferSelect;
