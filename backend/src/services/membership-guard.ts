import { and, eq, isNull } from "drizzle-orm";
import type { Database } from "../db/client.js";
import { farmMemberships, farms } from "../db/schema/index.js";
import { forbidden, unauthorized } from "../lib/http-error.js";
import {
  assertCanEditBreeding,
  assertCanEditCattle,
  assertCanEditCustomers,
  assertCanEditExpenseCategories,
  assertCanEditExpenses,
  assertCanEditFeed,
  assertCanEditHealth,
  assertCanEditMilkSales,
  assertCanEditPayments,
  assertCanEditProduction,
  assertCanAdjustInventory,
  assertCanEditInventory,
} from "./permissions.js";
import type { SyncPushOperation } from "./sync-types.js";

export type ActiveMembership = {
  id: string;
  farmId: string;
  userId: string;
  role: "OWNER" | "MANAGER" | "EMPLOYEE";
  permissions: Record<string, boolean>;
};

/**
 * Always re-check membership on the server. Cached JWT role is not enough
 * when a member is disabled or removed.
 */
export async function requireActiveMembership(
  db: Database,
  params: { userId: string; farmId: string; membershipId: string },
): Promise<ActiveMembership> {
  const [row] = await db
    .select({
      membership: farmMemberships,
      farmDeletedAt: farms.deletedAt,
    })
    .from(farmMemberships)
    .innerJoin(farms, eq(farms.id, farmMemberships.farmId))
    .where(
      and(
        eq(farmMemberships.id, params.membershipId),
        eq(farmMemberships.userId, params.userId),
        eq(farmMemberships.farmId, params.farmId),
        eq(farmMemberships.status, "ACTIVE"),
        isNull(farms.deletedAt),
      ),
    )
    .limit(1);

  if (!row) {
    throw unauthorized("Membership is no longer active");
  }

  const raw = (row.membership.permissions ?? {}) as Record<string, boolean>;
  // Phase 11B: older membership JSON may omit inventory flags — fill role defaults
  // without rewriting the database row (non-destructive).
  const permissions = { ...raw };
  if (row.membership.role === "OWNER") {
    permissions.inventoryView = true;
    permissions.inventoryEdit = true;
    permissions.inventoryAdjust = true;
  } else {
    if (permissions.inventoryView === undefined) permissions.inventoryView = true;
    if (permissions.inventoryEdit === undefined) permissions.inventoryEdit = true;
    if (permissions.inventoryAdjust === undefined) {
      permissions.inventoryAdjust = row.membership.role === "MANAGER";
    }
  }

  return {
    id: row.membership.id,
    farmId: row.membership.farmId,
    userId: row.membership.userId,
    role: row.membership.role,
    permissions,
  };
}

/** Sync probe mutations: any ACTIVE farm member may sync probe notes. */
export function assertCanMutateSyncProbe(membership: ActiveMembership): void {
  if (!membership.role) {
    throw forbidden("Insufficient permissions");
  }
}

export function assertCanMutateEntity(
  membership: ActiveMembership,
  entityType: string,
  op: "upsert" | "delete",
  operation?: Pick<SyncPushOperation, "payload">,
): void {
  switch (entityType) {
    case "sync_probe":
      assertCanMutateSyncProbe(membership);
      return;
    case "customer":
      assertCanEditCustomers(membership);
      return;
    case "milk_sale":
      assertCanEditMilkSales(membership);
      return;
    case "customer_payment":
      assertCanEditPayments(membership);
      return;
    case "expense_category":
      assertCanEditExpenseCategories(membership);
      return;
    case "expense":
      assertCanEditExpenses(membership);
      return;
    case "cattle":
      assertCanEditCattle(membership);
      return;
    case "milk_production":
      assertCanEditProduction(membership);
      return;
    case "feed_type":
    case "feed_consumption":
      assertCanEditFeed(membership);
      return;
    case "health_event":
      assertCanEditHealth(membership);
      return;
    case "breeding_event":
      assertCanEditBreeding(membership);
      return;
    case "inventory_category":
    case "inventory_item":
      assertCanEditInventory(membership);
      return;
    case "care_activity": {
      if (op === "delete") {
        if (
          membership.role === "OWNER" ||
          membership.permissions.feedEdit ||
          membership.permissions.healthEdit
        ) {
          return;
        }
        throw forbidden("Missing care activity permission");
      }
      const activityType = String(
        operation?.payload?.activityType ?? "",
      ).toUpperCase();
      if (activityType === "MEDICATION") {
        assertCanEditHealth(membership);
        return;
      }
      if (activityType === "FEED") {
        assertCanEditFeed(membership);
        return;
      }
      if (membership.permissions.feedEdit || membership.permissions.healthEdit) {
        return;
      }
      throw forbidden("Missing care activity permission");
    }
    case "inventory_movement": {
      if (op === "delete") {
        if (
          membership.role !== "OWNER" &&
          !membership.permissions.inventoryEdit &&
          !membership.permissions.inventoryAdjust &&
          !membership.permissions.feedEdit &&
          !membership.permissions.healthEdit
        ) {
          throw forbidden("Missing inventory movement permission");
        }
        return;
      }
      const movementType = operation?.payload?.movementType;
      if (
        movementType === "WASTE" ||
        movementType === "ADJUSTMENT" ||
        movementType === "CORRECTION"
      ) {
        assertCanAdjustInventory(membership);
      } else {
        assertCanEditInventory(membership);
      }
      return;
    }
    default:
      throw forbidden("Unsupported entity");
  }
}

// Re-export permission asserts for sync-service convenience
export {
  assertCanEditBreeding,
  assertCanEditCattle,
  assertCanEditCustomers,
  assertCanEditExpenseCategories,
  assertCanEditExpenses,
  assertCanEditFeed,
  assertCanEditHealth,
  assertCanEditMilkSales,
  assertCanEditPayments,
  assertCanEditProduction,
};
