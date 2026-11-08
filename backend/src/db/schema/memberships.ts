import {
  jsonb,
  pgTable,
  timestamp,
  uniqueIndex,
  uuid,
} from "drizzle-orm/pg-core";
import { farmRoleEnum, membershipStatusEnum } from "./enums.js";
import { farms } from "./farms.js";
import { users } from "./users.js";

/**
 * Permission flags granted within a farm membership.
 * OWNER implicitly has all capabilities; MANAGER/EMPLOYEE use these flags.
 * Server must enforce — never trust client-only checks.
 */
export type MembershipPermissions = {
  customersView: boolean;
  customersEdit: boolean;
  milkSalesView: boolean;
  milkSalesEdit: boolean;
  expensesView: boolean;
  expensesEdit: boolean;
  /** Owner or explicitly authorized Manager — category admin. */
  expenseCategoriesEdit: boolean;
  cattleView: boolean;
  cattleEdit: boolean;
  productionEdit: boolean;
  healthEdit: boolean;
  breedingEdit: boolean;
  feedEdit: boolean;
  financeView: boolean;
  reportsExport: boolean;
  paymentsEdit: boolean;
  settingsFarm: boolean;
  teamManage: boolean;
  inventoryView: boolean;
  inventoryEdit: boolean;
  /** WASTE / ADJUSTMENT / CORRECTION movements (and voids thereof). */
  inventoryAdjust: boolean;
};

export const defaultEmployeePermissions = (): MembershipPermissions => ({
  customersView: true,
  customersEdit: false,
  milkSalesView: true,
  milkSalesEdit: true,
  expensesView: true,
  expensesEdit: true,
  expenseCategoriesEdit: false,
  cattleView: true,
  cattleEdit: true,
  productionEdit: true,
  healthEdit: true,
  breedingEdit: true,
  feedEdit: true,
  financeView: false,
  reportsExport: false,
  paymentsEdit: false,
  settingsFarm: false,
  teamManage: false,
  inventoryView: true,
  inventoryEdit: true,
  inventoryAdjust: false,
});

/** Manager defaults: broader ops than Employee, still no team/security Owner powers. */
export const defaultManagerPermissions = (): MembershipPermissions => ({
  ...defaultEmployeePermissions(),
  customersEdit: true,
  paymentsEdit: true,
  expenseCategoriesEdit: true,
  financeView: true,
  reportsExport: true,
  settingsFarm: false,
  teamManage: false,
  inventoryAdjust: true,
});

export const farmMemberships = pgTable(
  "farm_memberships",
  {
    id: uuid("id").defaultRandom().primaryKey(),
    farmId: uuid("farm_id")
      .notNull()
      .references(() => farms.id, { onDelete: "cascade" }),
    userId: uuid("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    role: farmRoleEnum("role").notNull(),
    status: membershipStatusEnum("status").notNull().default("ACTIVE"),
    permissions: jsonb("permissions")
      .$type<MembershipPermissions>()
      .notNull()
      .default(defaultEmployeePermissions()),
    createdAt: timestamp("created_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true })
      .notNull()
      .defaultNow(),
    disabledAt: timestamp("disabled_at", { withTimezone: true }),
  },
  (table) => [
    uniqueIndex("farm_memberships_farm_user_uidx").on(
      table.farmId,
      table.userId,
    ),
  ],
);

export type FarmMembership = typeof farmMemberships.$inferSelect;
export type NewFarmMembership = typeof farmMemberships.$inferInsert;
