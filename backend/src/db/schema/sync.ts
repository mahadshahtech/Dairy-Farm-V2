import {
  bigint,
  bigserial,
  index,
  jsonb,
  pgTable,
  primaryKey,
  text,
  timestamp,
  uuid,
  varchar,
} from "drizzle-orm/pg-core";
import { farms } from "./farms.js";
import { users } from "./users.js";

/**
 * Infrastructure-only probe entity for proving offline sync.
 * NOT a production farm business feature (milk/customers/etc.).
 */
export const syncProbes = pgTable(
  "sync_probes",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    title: varchar("title", { length: 200 }).notNull(),
    body: text("body").notNull().default(""),
    /** Server-assigned monotonic version for optimistic concurrency. */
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
    index("sync_probes_farm_idx").on(table.farmId),
    index("sync_probes_farm_updated_idx").on(table.farmId, table.updatedAt),
  ],
);

/** Monotonic farm-scoped change cursor source. */
export const syncChangeLog = pgTable(
  "sync_change_log",
  {
    seq: bigserial("seq", { mode: "number" }).primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    entityType: varchar("entity_type", { length: 64 }).notNull(),
    entityId: uuid("entity_id").notNull(),
    operation: varchar("operation", { length: 16 }).notNull(),
    version: bigint("version", { mode: "number" }).notNull(),
    payload: jsonb("payload").$type<Record<string, unknown> | null>(),
    changedAt: timestamp("changed_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
  },
  (table) => [index("sync_change_log_farm_seq_idx").on(table.farmId, table.seq)],
);

/** Idempotent push receipts keyed by client operationId. */
export const syncOperationReceipts = pgTable(
  "sync_operation_receipts",
  {
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    operationId: uuid("operation_id").notNull(),
    entityType: varchar("entity_type", { length: 64 }).notNull(),
    entityId: uuid("entity_id").notNull(),
    result: jsonb("result").$type<Record<string, unknown>>().notNull(),
    createdAt: timestamp("created_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
  },
  (table) => [
    primaryKey({ columns: [table.farmId, table.operationId] }),
    index("sync_operation_receipts_farm_idx").on(table.farmId),
  ],
);

export type SyncProbe = typeof syncProbes.$inferSelect;
export type SyncChangeLogRow = typeof syncChangeLog.$inferSelect;
