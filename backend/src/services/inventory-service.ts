import { and, asc, desc, eq, inArray, isNull, sql } from "drizzle-orm";
import type { Database } from "../db/client.js";
import {
  inventoryCategories,
  inventoryItems,
  inventoryMovements,
  syncChangeLog,
} from "../db/schema/index.js";
import { DEFAULT_INVENTORY_CATEGORIES } from "../lib/inventory-category-defaults.js";
import { d } from "../lib/money.js";
import { stableInventoryCategoryId } from "../lib/stable-uuid.js";
import { requireActiveMembership } from "./membership-guard.js";
import { assertCanViewInventory } from "./permissions.js";
import {
  serializeInventoryCategory,
  serializeInventoryItem,
  serializeInventoryMovement,
} from "./sync-serializers.js";

export class InventoryService {
  constructor(private readonly db: Database) {}

  async ensureDefaultCategories(farmId: string, userId: string | null) {
    const now = new Date();

    for (const [index, def] of DEFAULT_INVENTORY_CATEGORIES.entries()) {
      const id = stableInventoryCategoryId(farmId, def.slug);
      const [existing] = await this.db
        .select()
        .from(inventoryCategories)
        .where(
          and(
            eq(inventoryCategories.id, id),
            eq(inventoryCategories.farmId, farmId),
          ),
        )
        .limit(1);

      if (!existing) {
        const row = {
          id,
          farmId,
          name: def.name,
          slug: def.slug,
          sortOrder: index,
          isSystemDefault: true,
          status: "ACTIVE" as const,
          version: 1,
          createdBy: userId,
          updatedBy: userId,
          createdAt: now,
          updatedAt: now,
        };
        await this.db
          .insert(inventoryCategories)
          .values(row)
          .onConflictDoNothing();
        await this.db.insert(syncChangeLog).values({
          farmId,
          entityType: "inventory_category",
          entityId: id,
          operation: "upsert",
          version: 1,
          payload: serializeInventoryCategory({ ...row, deletedAt: null }),
        });
      }
    }
  }

  async listCategories(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    includeInactive?: boolean;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewInventory(membership);
    await this.ensureDefaultCategories(membership.farmId, membership.userId);

    const conditions = [
      eq(inventoryCategories.farmId, membership.farmId),
      isNull(inventoryCategories.deletedAt),
    ];
    if (!params.includeInactive) {
      conditions.push(eq(inventoryCategories.status, "ACTIVE"));
    }
    const rows = await this.db
      .select()
      .from(inventoryCategories)
      .where(and(...conditions))
      .orderBy(asc(inventoryCategories.sortOrder), asc(inventoryCategories.name));

    return {
      categories: rows.map(serializeInventoryCategory),
    };
  }

  async listItems(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    categoryId?: string;
    includeInactive?: boolean;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewInventory(membership);
    await this.ensureDefaultCategories(membership.farmId, membership.userId);

    const conditions = [
      eq(inventoryItems.farmId, membership.farmId),
      isNull(inventoryItems.deletedAt),
    ];
    if (!params.includeInactive) {
      conditions.push(eq(inventoryItems.status, "ACTIVE"));
    }
    if (params.categoryId) {
      conditions.push(eq(inventoryItems.categoryId, params.categoryId));
    }

    const rows = await this.db
      .select()
      .from(inventoryItems)
      .where(and(...conditions))
      .orderBy(asc(inventoryItems.name));

    const itemIds = rows.map((row) => row.id);
    const onHandByItem = new Map<string, string>();
    if (itemIds.length > 0) {
      const totals = await this.db
        .select({
          itemId: inventoryMovements.itemId,
          total: sql<string>`coalesce(sum(${inventoryMovements.qtyDeltaBase}), 0)`,
        })
        .from(inventoryMovements)
        .where(
          and(
            eq(inventoryMovements.farmId, membership.farmId),
            isNull(inventoryMovements.voidedAt),
            isNull(inventoryMovements.deletedAt),
            inArray(inventoryMovements.itemId, itemIds),
          ),
        )
        .groupBy(inventoryMovements.itemId);
      for (const row of totals) {
        onHandByItem.set(row.itemId, d(row.total).toFixed(6));
      }
    }

    return {
      items: rows.map((item) => {
        const onHandStr = onHandByItem.get(item.id) ?? "0.000000";
        const reorder = d(item.reorderLevel);
        const lowStock =
          reorder.gt(0) && d(onHandStr).lte(reorder);
        return {
          ...serializeInventoryItem(item),
          onHand: onHandStr,
          lowStock,
        };
      }),
    };
  }

  async listItemMovements(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    itemId: string;
    includeVoided?: boolean;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewInventory(membership);

    const [item] = await this.db
      .select()
      .from(inventoryItems)
      .where(
        and(
          eq(inventoryItems.id, params.itemId),
          eq(inventoryItems.farmId, membership.farmId),
        ),
      )
      .limit(1);
    if (!item) {
      return { movements: [] as ReturnType<typeof serializeInventoryMovement>[] };
    }

    const conditions = [
      eq(inventoryMovements.farmId, membership.farmId),
      eq(inventoryMovements.itemId, params.itemId),
    ];
    if (!params.includeVoided) {
      conditions.push(isNull(inventoryMovements.voidedAt));
      conditions.push(isNull(inventoryMovements.deletedAt));
    }

    const rows = await this.db
      .select()
      .from(inventoryMovements)
      .where(and(...conditions))
      .orderBy(
        desc(inventoryMovements.businessDate),
        desc(inventoryMovements.createdAt),
      );

    return {
      movements: rows.map(serializeInventoryMovement),
    };
  }

  async listLowStockAlerts(params: {
    userId: string;
    farmId: string;
    membershipId: string;
  }) {
    const listed = await this.listItems({
      ...params,
      includeInactive: false,
    });
    return {
      alerts: listed.items
        .filter((item) => item.lowStock)
        .map((item) => ({
          itemId: item.id,
          name: item.name,
          baseUnit: item.baseUnit,
          onHand: item.onHand,
          reorderLevel: item.reorderLevel,
        })),
    };
  }
}
