import { describe, expect, it } from "vitest";
import { DEFAULT_EXPENSE_CATEGORIES } from "../src/lib/expense-category-defaults.js";
import {
  nameUuidFromBytes,
  stableExpenseCategoryId,
} from "../src/lib/stable-uuid.js";

describe("stable category IDs", () => {
  it("matches Java UUID.nameUUIDFromBytes for a known vector", () => {
    // Precomputed with Java UUID.nameUUIDFromBytes("hello".getBytes(UTF_8))
    expect(nameUuidFromBytes("hello")).toBe("5d41402a-bc4b-3a76-b971-9d911017c592");
  });

  it("is deterministic per farm and slug", () => {
    const farm = "11111111-1111-1111-1111-111111111111";
    const a = stableExpenseCategoryId(farm, "feed_fodder");
    const b = stableExpenseCategoryId(farm, "feed_fodder");
    const otherFarm = stableExpenseCategoryId(
      "22222222-2222-2222-2222-222222222222",
      "feed_fodder",
    );
    expect(a).toBe(b);
    expect(a).not.toBe(otherFarm);
    expect(DEFAULT_EXPENSE_CATEGORIES).toHaveLength(9);
  });
});
