import {
  integer,
  jsonb,
  numeric,
  pgTable,
  text,
  timestamp,
  uuid,
  varchar,
} from "drizzle-orm/pg-core";

/**
 * farms — tenant root.
 * Multi-farm switcher is NOT in V1 UI, but farm_id isolation supports future multi-farm ownership.
 */
export const farms = pgTable("farms", {
  id: uuid("id").defaultRandom().primaryKey(),
  name: varchar("name", { length: 200 }).notNull(),
  address: text("address"),
  timezone: varchar("timezone", { length: 64 }).notNull().default("Asia/Karachi"),
  currencyCode: varchar("currency_code", { length: 3 }).notNull().default("PKR"),
  volumeUnit: varchar("volume_unit", { length: 16 }).notNull().default("L"),
  /** Default milk sale rate; NUMERIC for exact decimal arithmetic (never float). */
  defaultMilkRate: numeric("default_milk_rate", { precision: 12, scale: 2 }),
  herdSizeEstimate: integer("herd_size_estimate"),
  farmType: varchar("farm_type", { length: 64 }),
  /** Extensible settings without schema churn (theme prefs live on device). */
  settings: jsonb("settings").$type<Record<string, unknown>>().notNull().default({}),
  createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow(),
  deletedAt: timestamp("deleted_at", { withTimezone: true }),
});

export type Farm = typeof farms.$inferSelect;
export type NewFarm = typeof farms.$inferInsert;
