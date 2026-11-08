import { describe, expect, it } from "vitest";
import { can, isOwner } from "./permissions";

describe("permissions", () => {
  it("gates actions on membership flags", () => {
    expect(can({ cattleEdit: true }, "cattleEdit")).toBe(true);
    expect(can({ cattleEdit: false }, "cattleEdit")).toBe(false);
    expect(can(undefined, "cattleEdit")).toBe(false);
  });

  it("detects owner role", () => {
    expect(isOwner("OWNER")).toBe(true);
    expect(isOwner("EMPLOYEE")).toBe(false);
  });
});
