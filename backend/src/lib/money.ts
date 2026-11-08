import { Decimal } from "decimal.js";

/** Exact money/volume arithmetic — never use binary floats for PKR amounts. */
Decimal.set({ precision: 28, rounding: Decimal.ROUND_HALF_UP });

export type DecimalInput = string | number | Decimal;

export function d(value: DecimalInput): Decimal {
  return value instanceof Decimal ? value : new Decimal(value);
}

export function money2(value: DecimalInput): string {
  return d(value).toFixed(2);
}

export function volume3(value: DecimalInput): string {
  return d(value).toFixed(3);
}

/**
 * Display-only volume: up to 3 dp, trailing zeros removed.
 * Does not change API/storage helpers ([volume3]).
 */
export function displayVolume(value: DecimalInput): string {
  return d(value)
    .toDecimalPlaces(3, Decimal.ROUND_HALF_UP)
    .toFixed(3)
    .replace(/\.?0+$/, "");
}

/**
 * Display-only money: whole amounts have no decimals; otherwise exactly 2 dp.
 * Does not change API/storage helpers ([money2]).
 */
export function displayMoney(value: DecimalInput): string {
  const scaled = d(value).toDecimalPlaces(2, Decimal.ROUND_HALF_UP);
  if (scaled.equals(scaled.toDecimalPlaces(0, Decimal.ROUND_HALF_UP))) {
    return scaled.toFixed(0);
  }
  return scaled.toFixed(2);
}

/** Numeric value for Excel cells (money, 2 dp). */
export function excelMoneyNumber(value: DecimalInput): number {
  return d(value).toDecimalPlaces(2, Decimal.ROUND_HALF_UP).toNumber();
}

/** Numeric value for Excel cells (volume, 3 dp). */
export function excelVolumeNumber(value: DecimalInput): number {
  return d(value).toDecimalPlaces(3, Decimal.ROUND_HALF_UP).toNumber();
}

export function computeSaleAmount(litres: DecimalInput, rate: DecimalInput): string {
  return money2(d(litres).times(d(rate)));
}

/** Quantity × rate for expenses (same exact decimal rules as milk sales). */
export function computeLineAmount(quantity: DecimalInput, rate: DecimalInput): string {
  return money2(d(quantity).times(d(rate)));
}

export function isPositiveMoney(value: DecimalInput): boolean {
  return d(value).gt(0);
}

export function isNonNegativeMoney(value: DecimalInput): boolean {
  return d(value).gte(0);
}

export function sumMoney(values: DecimalInput[]): string {
  return money2(values.reduce<Decimal>((acc, v) => acc.plus(d(v)), new Decimal(0)));
}

export function subtractMoney(a: DecimalInput, b: DecimalInput): string {
  return money2(d(a).minus(d(b)));
}

export function compareMoney(a: DecimalInput, b: DecimalInput): number {
  return d(a).comparedTo(d(b));
}

export function parseMoneyString(value: unknown, field: string): string {
  if (typeof value !== "string" && typeof value !== "number") {
    throw new Error(`${field} must be a decimal string`);
  }
  try {
    const parsed = d(value);
    if (!parsed.isFinite()) {
      throw new Error("not finite");
    }
    return money2(parsed);
  } catch {
    throw new Error(`${field} is not a valid decimal amount`);
  }
}

export function parseVolumeString(value: unknown, field: string): string {
  if (typeof value !== "string" && typeof value !== "number") {
    throw new Error(`${field} must be a decimal string`);
  }
  try {
    const parsed = d(value);
    if (!parsed.isFinite() || parsed.lte(0)) {
      throw new Error("must be > 0");
    }
    return volume3(parsed);
  } catch {
    throw new Error(`${field} is not a valid positive volume`);
  }
}

/** Volume ≥ 0 (e.g. inventory reorderLevel where 0 disables low-stock alerts). */
export function parseNonNegativeVolumeString(
  value: unknown,
  field: string,
): string {
  if (typeof value !== "string" && typeof value !== "number") {
    throw new Error(`${field} must be a decimal string`);
  }
  try {
    const parsed = d(value);
    if (!parsed.isFinite() || parsed.lt(0)) {
      throw new Error("must be >= 0");
    }
    return volume3(parsed);
  } catch {
    throw new Error(`${field} is not a valid non-negative volume`);
  }
}
