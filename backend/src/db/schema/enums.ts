import { pgEnum } from "drizzle-orm/pg-core";

/**
 * Farm membership roles (V1).
 * OWNER — full control
 * MANAGER — operational supervisor with Owner-granted permissions (never Owner security privileges by default)
 * EMPLOYEE — daily operational entry within granted permissions
 */
export const farmRoleEnum = pgEnum("farm_role", [
  "OWNER",
  "MANAGER",
  "EMPLOYEE",
]);

export const membershipStatusEnum = pgEnum("membership_status", [
  "ACTIVE",
  "DISABLED",
]);

export const userStatusEnum = pgEnum("user_status", [
  "ACTIVE",
  "DISABLED",
]);

export const customerStatusEnum = pgEnum("customer_status", [
  "ACTIVE",
  "INACTIVE",
]);

export const milkSaleTypeEnum = pgEnum("milk_sale_type", ["CASH", "CREDIT"]);

export const paymentMethodEnum = pgEnum("payment_method", [
  "CASH",
  "BANK",
  "OTHER",
]);

export const expenseCategoryStatusEnum = pgEnum("expense_category_status", [
  "ACTIVE",
  "INACTIVE",
]);

/** Operational status for cattle — historical production is never hard-deleted. */
export const cattleStatusEnum = pgEnum("cattle_status", [
  "ACTIVE",
  "DRY",
  "SOLD",
  "DECEASED",
  "ARCHIVED",
]);

export const cattleGenderEnum = pgEnum("cattle_gender", [
  "FEMALE",
  "MALE",
  "UNKNOWN",
]);

/** Three daily milk sessions per blueprint. */
export const milkProductionSessionEnum = pgEnum("milk_production_session", [
  "MORNING",
  "AFTERNOON",
  "EVENING",
]);
