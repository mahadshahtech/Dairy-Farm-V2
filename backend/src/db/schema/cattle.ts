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
} from "drizzle-orm/pg-core";
import { sql } from "drizzle-orm";
import {
  cattleGenderEnum,
  cattleStatusEnum,
  milkProductionSessionEnum,
} from "./enums.js";
import { farms } from "./farms.js";
import { users } from "./users.js";

export const cattle = pgTable(
  "cattle",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    /** Farm-unique among non-deleted active-tag animals (see partial unique index). */
    tag: text("tag").notNull(),
    name: text("name"),
    animalType: text("animal_type").notNull().default("COW"),
    breed: text("breed"),
    dateOfBirth: date("date_of_birth"),
    estimatedAgeYears: numeric("estimated_age_years", {
      precision: 5,
      scale: 1,
    }),
    acquisitionDate: date("acquisition_date"),
    acquisitionCost: numeric("acquisition_cost", {
      precision: 14,
      scale: 2,
    }),
    gender: cattleGenderEnum("gender").notNull().default("FEMALE"),
    lactationStatus: text("lactation_status"),
    productionStatus: text("production_status"),
    weightKg: numeric("weight_kg", { precision: 8, scale: 2 }),
    notes: text("notes"),
    identificationDetails: text("identification_details"),
    status: cattleStatusEnum("status").notNull().default("ACTIVE"),
    photoObjectKey: text("photo_object_key"),
    photoContentType: text("photo_content_type"),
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
    archivedAt: timestamp("archived_at", { withTimezone: true }),
    deletedAt: timestamp("deleted_at", { withTimezone: true }),
  },
  (table) => [
    index("cattle_farm_idx").on(table.farmId),
    index("cattle_farm_status_idx").on(table.farmId, table.status),
    index("cattle_farm_tag_idx").on(table.farmId, table.tag),
    index("cattle_farm_updated_idx").on(table.farmId, table.updatedAt),
    /** Duplicate active tags forbidden; sold/deceased/archived may reuse tags. */
    uniqueIndex("cattle_farm_tag_active_uidx")
      .on(table.farmId, table.tag)
      .where(
        sql`${table.deletedAt} is null and ${table.status} in ('ACTIVE', 'DRY')`,
      ),
  ],
);

export const milkProductions = pgTable(
  "milk_productions",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    cattleId: uuid("cattle_id")
      .notNull()
      .references(() => cattle.id, { onDelete: "restrict" }),
    productionDate: date("production_date").notNull(),
    session: milkProductionSessionEnum("session").notNull(),
    litres: numeric("litres", { precision: 12, scale: 3 }).notNull(),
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
    index("milk_productions_farm_idx").on(table.farmId),
    index("milk_productions_farm_date_idx").on(
      table.farmId,
      table.productionDate,
    ),
    index("milk_productions_cattle_idx").on(table.farmId, table.cattleId),
    index("milk_productions_farm_updated_idx").on(table.farmId, table.updatedAt),
    uniqueIndex("milk_productions_unique_session_uidx")
      .on(table.farmId, table.cattleId, table.productionDate, table.session)
      .where(sql`${table.voidedAt} is null and ${table.deletedAt} is null`),
  ],
);

export type Cattle = typeof cattle.$inferSelect;
export type NewCattle = typeof cattle.$inferInsert;
export type MilkProduction = typeof milkProductions.$inferSelect;
export type NewMilkProduction = typeof milkProductions.$inferInsert;

/** Sensible upper bound per animal per session (litres). */
export const MAX_PRODUCTION_LITRES_PER_SESSION = 100;
