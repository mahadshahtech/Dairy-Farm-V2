import { describe, expect, it, beforeEach } from "vitest";
import { readCsrfToken } from "./csrf";

describe("readCsrfToken", () => {
  beforeEach(() => {
    document.cookie = "df_csrf=; Max-Age=0; path=/";
  });

  it("returns undefined when cookie missing", () => {
    expect(readCsrfToken()).toBeUndefined();
  });

  it("reads df_csrf cookie and never uses localStorage", () => {
    document.cookie = "df_csrf=test-token%2B1; path=/";
    expect(readCsrfToken()).toBe("test-token+1");
    expect(localStorage.getItem("accessToken")).toBeNull();
    expect(localStorage.getItem("df_csrf")).toBeNull();
  });
});
