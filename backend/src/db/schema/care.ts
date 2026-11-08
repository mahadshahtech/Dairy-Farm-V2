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
  uniqueIndex,
  uuid,
} from "drizzle-orm/pg-core";
import { cattle } from "./cattle.js";
import { expenses } from "./expenses.js";
import { farms } from "./farms.js";
import { users } from "./users.js";

/**
 * Breeding date assumptions (documented, configurable via farm_alert_preferences):
 * - gestationDays default 280 (cattle)
 * - pregnancyCheckDaysAfterBreeding default 30
 * - heatCycleDays default 21
 */

export const feedTypes = pgTable(
  "feed_types",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    name: text("name").notNull(),
    category: text("category").notNull().default("GENERAL"),
    unit: text("unit").notNull().default("kg"),
    /** Optional catalog unit cost — not an expense posting. */
    unitCost: numeric("unit_cost", { precision: 14, scale: 2 }),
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
    index("feed_types_farm_idx").on(table.farmId),
    index("feed_types_farm_updated_idx").on(table.farmId, table.updatedAt),
  ],
);

export const feedConsumptions = pgTable(
  "feed_consumptions",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    feedTypeId: uuid("feed_type_id")
      .notNull()
      .references(() => feedTypes.id, { onDelete: "restrict" }),
    cattleId: uuid("cattle_id").references(() => cattle.id, {
      onDelete: "set null",
    }),
    /** Optional group label when not tied to one animal. */
    groupLabel: text("group_label"),
    consumedOn: date("consumed_on").notNull(),
    quantity: numeric("quantity", { precision: 12, scale: 3 }).notNull(),
    /** Snapshot cost estimate = quantity × catalog unitCost; never posts to expenses. */
    estimatedCost: numeric("estimated_cost", { precision: 14, scale: 2 }),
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
    index("feed_consumptions_farm_idx").on(table.farmId),
    index("feed_consumptions_farm_date_idx").on(table.farmId, table.consumedOn),
    index("feed_consumptions_cattle_idx").on(table.farmId, table.cattleId),
    index("feed_consumptions_farm_updated_idx").on(table.farmId, table.updatedAt),
  ],
);

/**
 * Unified health event: VISIT | ILLNESS | TREATMENT | VACCINATION | DEWORMING | FOLLOW_UP
 * Optional linkedExpenseId references an existing expense without creating a duplicate.
 */
export const healthEvents = pgTable(
  "health_events",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    cattleId: uuid("cattle_id")
      .notNull()
      .references(() => cattle.id, { onDelete: "restrict" }),
    eventType: text("event_type").notNull(),
    eventDate: date("event_date").notNull(),
    title: text("title").notNull(),
    diagnosis: text("diagnosis"),
    medication: text("medication"),
    dosage: text("dosage"),
    veterinarian: text("veterinarian"),
    notes: text("notes"),
    /** Optional treatment cost note — does not post an expense. */
    treatmentCost: numeric("treatment_cost", { precision: 14, scale: 2 }),
    /** Stable reference to an existing expense if costs were recorded separately. */
    linkedExpenseId: uuid("linked_expense_id").references(() => expenses.id, {
      onDelete: "set null",
    }),
    followUpDate: date("follow_up_date"),
    nextDueDate: date("next_due_date"),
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
    index("health_events_farm_idx").on(table.farmId),
    index("health_events_cattle_idx").on(table.farmId, table.cattleId),
    index("health_events_farm_date_idx").on(table.farmId, table.eventDate),
    index("health_events_next_due_idx").on(table.farmId, table.nextDueDate),
    index("health_events_farm_updated_idx").on(table.farmId, table.updatedAt),
  ],
);

/**
 * Breeding event: HEAT | INSEMINATION | MATING | PREGNANCY_CHECK | CALVING
 */
export const breedingEvents = pgTable(
  "breeding_events",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    cattleId: uuid("cattle_id")
      .notNull()
      .references(() => cattle.id, { onDelete: "restrict" }),
    eventType: text("event_type").notNull(),
    eventDate: date("event_date").notNull(),
    method: text("method"),
    sireOrSemenId: text("sire_or_semen_id"),
    result: text("result"),
    /** Expected calving = breeding/insemination date + gestationDays (from preferences). */
    expectedCalvingDate: date("expected_calving_date"),
    /** Scheduled pregnancy check = breeding date + pregnancyCheckDaysAfterBreeding. */
    pregnancyCheckDueDate: date("pregnancy_check_due_date"),
    calfTag: text("calf_tag"),
    calfGender: text("calf_gender"),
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
    index("breeding_events_farm_idx").on(table.farmId),
    index("breeding_events_cattle_idx").on(table.farmId, table.cattleId),
    index("breeding_events_farm_date_idx").on(table.farmId, table.eventDate),
    index("breeding_events_expected_calving_idx").on(
      table.farmId,
      table.expectedCalvingDate,
    ),
    index("breeding_events_farm_updated_idx").on(table.farmId, table.updatedAt),
  ],
);

export const farmAlertPreferences = pgTable(
  "farm_alert_preferences",
  {
    farmId: uuid("farm_id")
      .primaryKey()
      .references(() => farms.id, { onDelete: "cascade" }),
    gestationDays: integer("gestation_days").notNull().default(280),
    pregnancyCheckDaysAfterBreeding: integer(
      "pregnancy_check_days_after_breeding",
    )
      .notNull()
      .default(30),
    heatCycleDays: integer("heat_cycle_days").notNull().default(21),
    vaccinationLeadDays: integer("vaccination_lead_days").notNull().default(7),
    followUpLeadDays: integer("follow_up_lead_days").notNull().default(3),
    calvingLeadDays: integer("calving_lead_days").notNull().default(14),
    /** Fraction 0–1; e.g. 0.30 = 30% drop vs trailing average. */
    productionDropThreshold: numeric("production_drop_threshold", {
      precision: 5,
      scale: 2,
    })
      .notNull()
      .default("0.30"),
    missingProductionLookbackDays: integer("missing_production_lookback_days")
      .notNull()
      .default(2),
    alertsEnabled: boolean("alerts_enabled").notNull().default(true),
    updatedAt: timestamp("updated_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
    updatedBy: uuid("updated_by").references(() => users.id, {
      onDelete: "set null",
    }),
  },
);

/** Persistent read/dismiss state for computed alerts (dedupe by alertKey). */
export const farmAlertStates = pgTable(
  "farm_alert_states",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    alertKey: text("alert_key").notNull(),
    status: text("status").notNull().default("UNREAD"),
    dismissedAt: timestamp("dismissed_at", { withTimezone: true }),
    readAt: timestamp("read_at", { withTimezone: true }),
    version: bigint("version", { mode: "number" }).notNull().default(1),
    updatedAt: timestamp("updated_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
  },
  (table) => [
    uniqueIndex("farm_alert_states_farm_key_uidx").on(
      table.farmId,
      table.alertKey,
    ),
    index("farm_alert_states_farm_idx").on(table.farmId),
  ],
);

export type FeedType = typeof feedTypes.$inferSelect;
export type FeedConsumption = typeof feedConsumptions.$inferSelect;
export type HealthEvent = typeof healthEvents.$inferSelect;
export type BreedingEvent = typeof breedingEvents.$inferSelect;
export type FarmAlertPreferences = typeof farmAlertPreferences.$inferSelect;
export type FarmAlertState = typeof farmAlertStates.$inferSelect;

export const DEFAULT_GESTATION_DAYS = 280;
export const DEFAULT_PREGNANCY_CHECK_DAYS = 30;
