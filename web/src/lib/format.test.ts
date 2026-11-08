import { describe, expect, it } from "vitest";
import { formatMoney, formatQty, formatDate } from "./format";

describe("formatMoney", () => {
  it("formats finite amounts without trailing noise", () => {
    expect(formatMoney(1200, "PKR")).toMatch(/1,?200/);
    expect(formatMoney("45.5", "PKR")).toMatch(/45\.5/);
  });

  it("handles empty values", () => {
    expect(formatMoney(null)).toBe("—");
    expect(formatMoney(undefined)).toBe("—");
    expect(formatMoney("")).toBe("—");
  });
});

describe("formatQty", () => {
  it("trims excess decimals and appends unit", () => {
    expect(formatQty(12.5, "L")).toBe("12.5 L");
    expect(formatQty("10.00")).toBe("10");
  });
});

describe("formatDate", () => {
  it("formats ISO dates", () => {
    expect(formatDate("2026-03-15")).toMatch(/15/);
  });
});
