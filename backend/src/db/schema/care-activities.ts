import {
  bigint,
  date,
  index,
  integer,
  numeric,
  pgTable,
  text,
  timestamp,
  uniqueIndex,
  uuid,
} from "drizzle-orm/pg-core";
import { cattle } from "./cattle.js";
import { farms } from "./farms.js";
import { inventoryItems } from "./inventory.js";
import { users } from "./users.js";

/**
 * Phase 11C — care activities that deduct inventory (FEED / MEDICATION).
 * businessDate/businessAt = farm event time; createdAt = system record time.
 * Stock movements are CONSUMPTION rows linked via activity_id / activity_line_id.
 */

export const careActivities = pgTable(
  "care_activities",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    /** FEED | MEDICATION */
    activityType: text("activity_type").notNull(),
    businessDate: date("business_date").notNull(),
    /** Optional precise activity timestamp (farm-local intent); nullable. */
    businessAt: timestamp("business_at", { withTimezone: true }),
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
    index("care_activities_farm_idx").on(table.farmId),
    index("care_activities_farm_date_idx").on(table.farmId, table.businessDate),
    index("care_activities_farm_updated_idx").on(table.farmId, table.updatedAt),
  ],
);

export const careActivityLines = pgTable(
  "care_activity_lines",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    activityId: uuid("activity_id")
      .notNull()
      .references(() => careActivities.id, { onDelete: "cascade" }),
    cattleId: uuid("cattle_id")
      .notNull()
      .references(() => cattle.id, { onDelete: "restrict" }),
    itemId: uuid("item_id")
      .notNull()
      .references(() => inventoryItems.id, { onDelete: "restrict" }),
    /** Quantity given to this animal (always > 0) in entryUnit. */
    entryQty: numeric("entry_qty", { precision: 14, scale: 6 }).notNull(),
    entryUnit: text("entry_unit").notNull(),
    /** Positive magnitude in item baseUnit (stock deduct uses −qtyBase). */
    qtyBase: numeric("qty_base", { precision: 14, scale: 6 }).notNull(),
    /** Medication dosage note (e.g. "10 ml IM"); does not imply bottle count. */
    dosageNote: text("dosage_note"),
    sortOrder: integer("sort_order").notNull().default(0),
    version: bigint("version", { mode: "number" }).notNull().default(1),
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
    index("care_activity_lines_farm_idx").on(table.farmId),
    index("care_activity_lines_activity_idx").on(table.activityId),
    index("care_activity_lines_cattle_idx").on(table.farmId, table.cattleId),
    uniqueIndex("care_activity_lines_activity_line_uidx").on(
      table.activityId,
      table.id,
    ),
  ],
);

export type CareActivity = typeof careActivities.$inferSelect;
export type CareActivityLine = typeof careActivityLines.$inferSelect;
