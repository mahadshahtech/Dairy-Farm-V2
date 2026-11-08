import { describe, expect, it } from "vitest";
import { mustNeverCachePath } from "./sw-policy";

describe("mustNeverCachePath", () => {
  it("blocks authenticated API and probes", () => {
    expect(mustNeverCachePath("/v1/me")).toBe(true);
    expect(mustNeverCachePath("/v1/finance/dashboard")).toBe(true);
    expect(mustNeverCachePath("/health")).toBe(true);
    expect(mustNeverCachePath("/ready")).toBe(true);
  });

  it("allows app shell assets", () => {
    expect(mustNeverCachePath("/")).toBe(false);
    expect(mustNeverCachePath("/index.html")).toBe(false);
    expect(mustNeverCachePath("/icons/icon-192.png")).toBe(false);
  });
});
