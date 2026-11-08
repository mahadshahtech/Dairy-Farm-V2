import { Decimal } from "decimal.js";
import { d, type DecimalInput } from "./money.js";

/** Supported stock units. Cross-family conversion requires item-level factors. */
export const INVENTORY_UNITS = [
  "kg",
  "g",
  "L",
  "ml",
  "tablet",
  "bottle",
  "bag",
  "piece",
] as const;

export type InventoryUnit = (typeof INVENTORY_UNITS)[number];

export function isInventoryUnit(value: string): value is InventoryUnit {
  return (INVENTORY_UNITS as readonly string[]).includes(value);
}

type Family = "mass" | "volume" | "count";

function familyOf(unit: InventoryUnit): Family {
  if (unit === "kg" || unit === "g") return "mass";
  if (unit === "L" || unit === "ml") return "volume";
  return "count";
}

/** Built-in factors: multiply qty in `unit` by factor to get kg or L. */
const TO_BASE: Record<"kg" | "g" | "L" | "ml", Decimal> = {
  kg: d(1),
  g: d("0.001"),
  L: d(1),
  ml: d("0.001"),
};

/**
 * Convert entry quantity into the item's base unit.
 * - Same unit: identity.
 * - Mass/volume family: use SI scale (g↔kg, ml↔L).
 * - Otherwise: require `conversionFactors[entryUnit]` = how many base units per 1 entry unit.
 */
export function toBaseQuantity(params: {
  entryQty: DecimalInput;
  entryUnit: string;
  baseUnit: string;
  conversionFactors?: Record<string, string> | null;
}): string {
  const entryUnit = params.entryUnit.trim();
  const baseUnit = params.baseUnit.trim();
  if (!isInventoryUnit(entryUnit) || !isInventoryUnit(baseUnit)) {
    throw new Error("unsupported_unit");
  }
  const qty = d(params.entryQty);
  if (!qty.isFinite() || qty.lte(0)) {
    throw new Error("quantity_must_be_positive");
  }
  if (entryUnit === baseUnit) {
    return normalizeQty(qty);
  }

  const ef = familyOf(entryUnit);
  const bf = familyOf(baseUnit);
  if (ef === bf && (ef === "mass" || ef === "volume")) {
    const entryAsCanonical =
      ef === "mass"
        ? qty.times(TO_BASE[entryUnit as "kg" | "g"])
        : qty.times(TO_BASE[entryUnit as "L" | "ml"]);
    const baseFactor =
      bf === "mass"
        ? TO_BASE[baseUnit as "kg" | "g"]
        : TO_BASE[baseUnit as "L" | "ml"];
    return normalizeQty(entryAsCanonical.div(baseFactor));
  }

  const factors = params.conversionFactors ?? {};
  const factorRaw = factors[entryUnit];
  if (factorRaw == null || factorRaw === "") {
    throw new Error("missing_conversion_factor");
  }
  const factor = d(factorRaw);
  if (!factor.isFinite() || factor.lte(0)) {
    throw new Error("invalid_conversion_factor");
  }
  // 1 entryUnit = factor baseUnits
  return normalizeQty(qty.times(factor));
}

function normalizeQty(value: Decimal): string {
  return value.toDecimalPlaces(6, Decimal.ROUND_HALF_UP).toFixed(6);
}

export function signedBaseDelta(params: {
  movementType: "RECEIPT" | "WASTE" | "ADJUSTMENT" | "CORRECTION";
  baseQty: DecimalInput;
}): string {
  const q = d(params.baseQty);
  if (!q.isFinite() || q.lte(0)) {
    throw new Error("quantity_must_be_positive");
  }
  switch (params.movementType) {
    case "RECEIPT":
      return normalizeQty(q);
    case "WASTE":
      return normalizeQty(q.neg());
    case "ADJUSTMENT":
    case "CORRECTION":
      // Signed adjustments use separate sign flag in ops; here magnitude only.
      return normalizeQty(q);
    default:
      throw new Error("invalid_movement_type");
  }
}
