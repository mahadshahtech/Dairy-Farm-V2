import {
  index,
  jsonb,
  pgEnum,
  pgTable,
  text,
  timestamp,
  uuid,
  varchar,
} from "drizzle-orm/pg-core";
import { farmRoleEnum } from "./enums.js";
import { farms } from "./farms.js";
import { farmMemberships, type MembershipPermissions } from "./memberships.js";
import { users } from "./users.js";

export const invitationStatusEnum = pgEnum("invitation_status", [
  "PENDING",
  "ACCEPTED",
  "EXPIRED",
  "CANCELLED",
  "REVOKED",
]);

/**
 * Farm team invitations — membership is created only on successful accept.
 * Token stored hashed; raw token shown once (dev link or out-of-band delivery).
 */
export const farmInvitations = pgTable(
  "farm_invitations",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    invitedByUserId: uuid("invited_by_user_id")
      .notNull()
      .references(() => users.id, { onDelete: "restrict" }),
    invitedByMembershipId: uuid("invited_by_membership_id")
      .notNull()
      .references(() => farmMemberships.id, { onDelete: "restrict" }),
    email: varchar("email", { length: 320 }),
    phone: varchar("phone", { length: 32 }),
    role: farmRoleEnum("role").notNull(),
    permissions: jsonb("permissions").$type<MembershipPermissions>().notNull(),
    tokenHash: varchar("token_hash", { length: 64 }).notNull(),
    status: invitationStatusEnum("status").notNull().default("PENDING"),
    expiresAt: timestamp("expires_at", { withTimezone: true }).notNull(),
    acceptedAt: timestamp("accepted_at", { withTimezone: true }),
    acceptedByUserId: uuid("accepted_by_user_id").references(() => users.id, {
      onDelete: "set null",
    }),
    acceptedMembershipId: uuid("accepted_membership_id").references(
      () => farmMemberships.id,
      { onDelete: "set null" },
    ),
    cancelledAt: timestamp("cancelled_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
  },
  (table) => [
    index("farm_invitations_farm_idx").on(table.farmId),
    index("farm_invitations_token_idx").on(table.tokenHash),
    index("farm_invitations_farm_status_idx").on(table.farmId, table.status),
  ],
);

/**
 * Immutable farm audit log — never update or delete rows in application code.
 * Do not store passwords, tokens, or secrets in before/after.
 */
export const farmAuditEvents = pgTable(
  "farm_audit_events",
  {
    id: uuid("id").primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    actorUserId: uuid("actor_user_id").references(() => users.id, {
      onDelete: "set null",
    }),
    actorMembershipId: uuid("actor_membership_id"),
    action: varchar("action", { length: 80 }).notNull(),
    entityType: varchar("entity_type", { length: 64 }).notNull(),
    entityId: uuid("entity_id"),
    before: jsonb("before").$type<Record<string, unknown> | null>(),
    after: jsonb("after").$type<Record<string, unknown> | null>(),
    operationId: uuid("operation_id"),
    requestId: text("request_id"),
    createdAt: timestamp("created_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
  },
  (table) => [
    index("farm_audit_events_farm_idx").on(table.farmId),
    index("farm_audit_events_farm_created_idx").on(table.farmId, table.createdAt),
    index("farm_audit_events_entity_idx").on(
      table.farmId,
      table.entityType,
      table.entityId,
    ),
  ],
);

export type FarmInvitation = typeof farmInvitations.$inferSelect;
export type FarmAuditEvent = typeof farmAuditEvents.$inferSelect;
