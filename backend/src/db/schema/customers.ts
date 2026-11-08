import {
  bigint,
  index,
  numeric,
  pgTable,
  text,
  timestamp,
  uuid,
  varchar,
} from "drizzle-orm/pg-core";
import { customerStatusEnum } from "./enums.js";
import { farms } from "./farms.js";
import { users } from "./users.js";

export const customers = pgTable(
  "customers",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    name: varchar("name", { length: 200 }).notNull(),
    phone: varchar("phone", { length: 32 }),
    address: text("address"),
    notes: text("notes"),
    status: customerStatusEnum("status").notNull().default("ACTIVE"),
    /** Customer-specific default rate; null → farm.default_milk_rate. */
    defaultMilkRate: numeric("default_milk_rate", { precision: 12, scale: 2 }),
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
    index("customers_farm_idx").on(table.farmId),
    index("customers_farm_status_idx").on(table.farmId, table.status),
    index("customers_farm_name_idx").on(table.farmId, table.name),
    index("customers_farm_updated_idx").on(table.farmId, table.updatedAt),
  ],
);

export type Customer = typeof customers.$inferSelect;
export type NewCustomer = typeof customers.$inferInsert;
