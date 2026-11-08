import { createHash } from "node:crypto";

/**
 * Matches Android `UUID.nameUUIDFromBytes` (RFC 4122 version 3 / MD5).
 * Used for deterministic expense-category IDs across client and server.
 */
export function nameUuidFromBytes(name: string): string {
  const md5 = createHash("md5").update(name, "utf8").digest();
  md5[6] = (md5[6]! & 0x0f) | 0x30;
  md5[8] = (md5[8]! & 0x3f) | 0x80;
  const hex = md5.toString("hex");
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

/** Stable default category id for a farm + slug (e.g. feed_fodder). */
export function stableExpenseCategoryId(farmId: string, slug: string): string {
  return nameUuidFromBytes(`dairyfarm.v2.expense_category.${farmId}.${slug}`);
}

/** Deterministic consumption movement id for a care activity line. */
export function stableCareConsumptionMovementId(
  activityId: string,
  lineId: string,
): string {
  return nameUuidFromBytes(
    `dairyfarm.v2.care_consumption_movement.${activityId}.${lineId}`,
  );
}

/** Deterministic operation id for nested consumption movement. */
export function stableCareConsumptionOperationId(
  parentOperationId: string,
  lineId: string,
): string {
  return nameUuidFromBytes(
    `dairyfarm.v2.care_consumption_op.${parentOperationId}.${lineId}`,
  );
}

/** Stable default inventory category id for a farm + slug (e.g. feed). */
export function stableInventoryCategoryId(farmId: string, slug: string): string {
  return nameUuidFromBytes(`dairyfarm.v2.inventory_category.${farmId}.${slug}`);
}
