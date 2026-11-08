import { describe, expect, it, vi, afterEach } from "vitest";
import { ApiError, apiRequest } from "./client";

describe("apiRequest offline gate", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("refuses mutations when navigator is offline", async () => {
    vi.stubGlobal("navigator", { onLine: false, cookieEnabled: true });
    await expect(apiRequest("/v1/cattle", { method: "POST", body: {} })).rejects.toMatchObject({
      status: 503,
      body: { error: "offline" },
    } satisfies Partial<ApiError>);
  });

  it("allows GET when offline (network may still fail)", async () => {
    vi.stubGlobal("navigator", { onLine: false, cookieEnabled: true });
    vi.stubGlobal(
      "fetch",
      vi.fn().mockRejectedValue(new TypeError("Failed to fetch")),
    );
    await expect(apiRequest("/v1/me", { method: "GET" })).rejects.toMatchObject({
      status: 503,
      body: { error: "network_unavailable" },
    });
  });
});
