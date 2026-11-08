import {
  boolean,
  date,
  integer,
  jsonb,
  numeric,
  pgEnum,
  pgTable,
  primaryKey,
  text,
  timestamp,
  uniqueIndex,
  uuid,
  varchar,
  index,
} from "drizzle-orm/pg-core";
import { farms } from "./farms.js";
import { farmMemberships } from "./memberships.js";
import { users } from "./users.js";

export const financialPeriodStatusEnum = pgEnum("financial_period_status", [
  "OPEN",
  "CLOSED",
]);

export const monthClosureModeEnum = pgEnum("month_closure_mode", [
  "MANUAL",
  "AUTOMATIC",
]);

export const periodEventActionEnum = pgEnum("period_event_action", [
  "CLOSE",
  "REOPEN",
  "AUTO_CLOSE_SKIPPED",
]);

export const farmFinancialPeriods = pgTable(
  "farm_financial_periods",
  {
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    yearMonth: varchar("year_month", { length: 7 }).notNull(),
    status: financialPeriodStatusEnum("status").notNull().default("OPEN"),
    currentSnapshotVersion: integer("current_snapshot_version")
      .notNull()
      .default(0),
    closedAt: timestamp("closed_at", { withTimezone: true }),
    closedByUserId: uuid("closed_by_user_id").references(() => users.id, {
      onDelete: "set null",
    }),
    closedByMembershipId: uuid("closed_by_membership_id").references(
      () => farmMemberships.id,
      { onDelete: "set null" },
    ),
    lastReopenedAt: timestamp("last_reopened_at", { withTimezone: true }),
    lastReopenedByUserId: uuid("last_reopened_by_user_id").references(
      () => users.id,
      { onDelete: "set null" },
    ),
    createdAt: timestamp("created_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
  },
  (table) => [primaryKey({ columns: [table.farmId, table.yearMonth] })],
);

export type MonthSnapshotAssumptions = {
  notes: string[];
  outstandingReceivablesAsOf: string;
};

export type MonthSnapshotRecordCounts = {
  milkSales: number;
  customerPayments: number;
  expenses: number;
  milkProductionEntries: number;
};

export type MonthSnapshotReconciliation = {
  previousSnapshotVersion: number | null;
  deltas: Record<string, string> | null;
};

export const farmMonthSnapshots = pgTable(
  "farm_month_snapshots",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    yearMonth: varchar("year_month", { length: 7 }).notNull(),
    snapshotVersion: integer("snapshot_version").notNull(),
    closureMode: monthClosureModeEnum("closure_mode").notNull().default("MANUAL"),
    closedAt: timestamp("closed_at", { withTimezone: true }).notNull(),
    closedByUserId: uuid("closed_by_user_id")
      .notNull()
      .references(() => users.id, { onDelete: "restrict" }),
    closedByMembershipId: uuid("closed_by_membership_id")
      .notNull()
      .references(() => farmMemberships.id, { onDelete: "restrict" }),
    timezone: varchar("timezone", { length: 64 }).notNull(),
    periodFrom: date("period_from").notNull(),
    periodTo: date("period_to").notNull(),
    billedRevenue: numeric("billed_revenue", { precision: 14, scale: 2 }).notNull(),
    paymentsCollected: numeric("payments_collected", {
      precision: 14,
      scale: 2,
    }).notNull(),
    operatingExpenses: numeric("operating_expenses", {
      precision: 14,
      scale: 2,
    }).notNull(),
    operatingProfit: numeric("operating_profit", {
      precision: 14,
      scale: 2,
    }).notNull(),
    litresSold: numeric("litres_sold", { precision: 14, scale: 3 }).notNull(),
    litresProduced: numeric("litres_produced", {
      precision: 14,
      scale: 3,
    }).notNull(),
    costPerLitreSold: numeric("cost_per_litre_sold", {
      precision: 14,
      scale: 2,
    }),
    costPerLitreProduced: numeric("cost_per_litre_produced", {
      precision: 14,
      scale: 2,
    }),
    outstandingReceivables: numeric("outstanding_receivables", {
      precision: 14,
      scale: 2,
    }).notNull(),
    assumptions: jsonb("assumptions").$type<MonthSnapshotAssumptions>().notNull(),
    recordCounts: jsonb("record_counts")
      .$type<MonthSnapshotRecordCounts>()
      .notNull(),
    reconciliation: jsonb("reconciliation").$type<MonthSnapshotReconciliation | null>(),
    createdAt: timestamp("created_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
  },
  (table) => [
    uniqueIndex("farm_month_snapshots_farm_ym_ver_uidx").on(
      table.farmId,
      table.yearMonth,
      table.snapshotVersion,
    ),
    index("farm_month_snapshots_farm_ym_idx").on(table.farmId, table.yearMonth),
  ],
);

export const farmPeriodEvents = pgTable(
  "farm_period_events",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    yearMonth: varchar("year_month", { length: 7 }).notNull(),
    action: periodEventActionEnum("action").notNull(),
    actorUserId: uuid("actor_user_id").references(() => users.id, {
      onDelete: "set null",
    }),
    actorMembershipId: uuid("actor_membership_id").references(
      () => farmMemberships.id,
      { onDelete: "set null" },
    ),
    reason: text("reason"),
    snapshotVersion: integer("snapshot_version"),
    overrideAcks: boolean("override_acks").notNull().default(false),
    metadata: jsonb("metadata").$type<Record<string, unknown> | null>(),
    requestId: text("request_id"),
    createdAt: timestamp("created_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
  },
  (table) => [
    index("farm_period_events_farm_ym_idx").on(
      table.farmId,
      table.yearMonth,
      table.createdAt,
    ),
  ],
);

export const farmDeviceHeartbeats = pgTable(
  "farm_device_heartbeats",
  {
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    deviceId: varchar("device_id", { length: 64 }).notNull(),
    membershipId: uuid("membership_id").references(() => farmMemberships.id, {
      onDelete: "set null",
    }),
    userId: uuid("user_id").references(() => users.id, { onDelete: "set null" }),
    label: varchar("label", { length: 120 }),
    lastSeenAt: timestamp("last_seen_at", { withTimezone: true }).notNull(),
    createdAt: timestamp("created_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
  },
  (table) => [primaryKey({ columns: [table.farmId, table.deviceId] })],
);

export const farmDeviceSyncAcks = pgTable(
  "farm_device_sync_acks",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    deviceId: varchar("device_id", { length: 64 }).notNull(),
    yearMonth: varchar("year_month", { length: 7 }).notNull(),
    membershipId: uuid("membership_id").references(() => farmMemberships.id, {
      onDelete: "set null",
    }),
    userId: uuid("user_id").references(() => users.id, { onDelete: "set null" }),
    pendingOpsCount: integer("pending_ops_count").notNull().default(0),
    unresolvedConflicts: integer("unresolved_conflicts").notNull().default(0),
    acknowledgedAt: timestamp("acknowledged_at", { withTimezone: true }).notNull(),
    label: varchar("label", { length: 120 }),
    createdAt: timestamp("created_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
  },
  (table) => [
    uniqueIndex("farm_device_sync_acks_farm_dev_ym_uidx").on(
      table.farmId,
      table.deviceId,
      table.yearMonth,
    ),
    index("farm_device_sync_acks_farm_ym_idx").on(table.farmId, table.yearMonth),
  ],
);

export const farmMonthCloseSettings = pgTable("farm_month_close_settings", {
  farmId: uuid("farm_id")
    .primaryKey()
    .references(() => farms.id, { onDelete: "cascade" }),
  autoCloseEnabled: boolean("auto_close_enabled").notNull().default(false),
  graceDays: integer("grace_days").notNull().default(3),
  requireDeviceAcks: boolean("require_device_acks").notNull().default(true),
  /** Hours after last heartbeat before a device is considered stale (default 14 days). */
  deviceStalenessHours: integer("device_staleness_hours").notNull().default(336),
  updatedAt: timestamp("updated_at", { withTimezone: true })
    .notNull()
    .defaultNow(),
  updatedByUserId: uuid("updated_by_user_id").references(() => users.id, {
    onDelete: "set null",
  }),
});

export type FarmFinancialPeriod = typeof farmFinancialPeriods.$inferSelect;
export type FarmMonthSnapshot = typeof farmMonthSnapshots.$inferSelect;
