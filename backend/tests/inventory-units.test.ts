import { describe, expect, it } from "vitest";
import { toBaseQuantity } from "../src/lib/inventory-units.js";

describe("inventory unit conversion", () => {
  it("converts g to kg", () => {
    expect(
      toBaseQuantity({
        entryQty: "1000",
        entryUnit: "g",
        baseUnit: "kg",
      }),
    ).toBe("1.000000");
  });

  it("uses item conversion factors for bag → kg", () => {
    expect(
      toBaseQuantity({
        entryQty: "2",
        entryUnit: "bag",
        baseUnit: "kg",
        conversionFactors: { bag: "50" },
      }),
    ).toBe("100.000000");
  });

  it("rejects cross-family without factor", () => {
    expect(() =>
      toBaseQuantity({
        entryQty: "1",
        entryUnit: "kg",
        baseUnit: "L",
      }),
    ).toThrow("missing_conversion_factor");
  });
});
