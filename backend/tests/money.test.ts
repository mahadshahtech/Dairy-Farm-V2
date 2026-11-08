import { describe, expect, it } from "vitest";
import {
  compareMoney,
  computeSaleAmount,
  displayMoney,
  displayVolume,
  excelMoneyNumber,
  excelVolumeNumber,
  money2,
  subtractMoney,
  sumMoney,
  volume3,
} from "../src/lib/money.js";

describe("money helpers", () => {
  it("computes litres × rate with exact decimals", () => {
    expect(computeSaleAmount("10.5", "170.00")).toBe("1785.00");
    expect(computeSaleAmount("0.333", "200")).toBe("66.60");
  });

  it("avoids binary float drift", () => {
    // 0.1 + 0.2 in float is 0.30000000000000004
    expect(sumMoney(["0.10", "0.20"])).toBe("0.30");
    expect(money2("170.1")).toBe("170.10");
  });

  it("formats volume to 3dp", () => {
    expect(volume3("12.5")).toBe("12.500");
  });

  it("display helpers strip unnecessary zeros without changing storage helpers", () => {
    expect(displayVolume("123.000")).toBe("123");
    expect(displayVolume("8.250")).toBe("8.25");
    expect(displayVolume("12.500")).toBe("12.5");
    expect(displayMoney("2125.00")).toBe("2125");
    expect(displayMoney("500.50")).toBe("500.50");
    expect(money2("2125")).toBe("2125.00");
    expect(volume3("12.5")).toBe("12.500");
    expect(excelMoneyNumber("500.50")).toBe(500.5);
    expect(excelVolumeNumber("8.250")).toBe(8.25);
  });

  it("compares and subtracts outstanding correctly", () => {
    expect(subtractMoney("1000.00", "250.50")).toBe("749.50");
    expect(compareMoney("100.00", "100.00")).toBe(0);
    expect(compareMoney("100.01", "100.00")).toBe(1);
  });
});
