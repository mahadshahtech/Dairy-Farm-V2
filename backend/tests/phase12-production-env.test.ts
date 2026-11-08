import { describe, expect, it } from "vitest";
import { loadAppEnv } from "../src/config/env.js";

const base = {
  HOST: "0.0.0.0",
  PORT: "3010",
  LOG_LEVEL: "silent",
  DATABASE_URL: "postgresql://u:p@db.example.com:5432/dairyfarm",
  JWT_ACCESS_SECRET: "prod_access_Kx9mQ2vL7nR4wP8sT1uY6zA3bC5dE0fH",
  JWT_REFRESH_SECRET: "prod_refresh_Jn8pL3wK6mQ1vR9sT2uY5zA4bC7dE0fG",
  DEV_EXPOSE_RESET_TOKEN: "false",
} as NodeJS.ProcessEnv;

describe("Phase 12 production env guards", () => {
  it("allows a well-formed production config", () => {
    const env = loadAppEnv({ ...base, NODE_ENV: "production" });
    expect(env.NODE_ENV).toBe("production");
    expect(env.DEV_EXPOSE_RESET_TOKEN).toBe(false);
    expect(env.ALLOW_PUBLIC_REGISTRATION).toBe(false);
  });

  it("rejects DEV_EXPOSE_RESET_TOKEN in production", () => {
    expect(() =>
      loadAppEnv({
        ...base,
        NODE_ENV: "production",
        DEV_EXPOSE_RESET_TOKEN: "true",
      }),
    ).toThrow(/DEV_EXPOSE_RESET_TOKEN/);
  });

  it("rejects ALLOW_PUBLIC_REGISTRATION in production", () => {
    expect(() =>
      loadAppEnv({
        ...base,
        NODE_ENV: "production",
        ALLOW_PUBLIC_REGISTRATION: "true",
      }),
    ).toThrow(/ALLOW_PUBLIC_REGISTRATION/);
  });

  it("defaults ALLOW_PUBLIC_REGISTRATION true in development when unset", () => {
    const env = loadAppEnv({
      ...base,
      NODE_ENV: "development",
      DATABASE_URL: "postgresql://u:p@127.0.0.1:5432/dairyfarm_dev",
    });
    expect(env.ALLOW_PUBLIC_REGISTRATION).toBe(true);
  });

  it("rejects weak JWT placeholders in production", () => {
    expect(() =>
      loadAppEnv({
        ...base,
        NODE_ENV: "production",
        JWT_ACCESS_SECRET: "test_access_secret_dairyfarm_phase1_32chars",
        JWT_REFRESH_SECRET: "prod_refresh_Jn8pL3wK6mQ1vR9sT2uY5zA4bC7dE0fG",
      }),
    ).toThrow(/development placeholders/);
  });

  it("rejects identical access/refresh secrets in production", () => {
    const same = "identical_secret_Kx9mQ2vL7nR4wP8sT1uY6zA3bC5dE0fH";
    expect(() =>
      loadAppEnv({
        ...base,
        NODE_ENV: "production",
        JWT_ACCESS_SECRET: same,
        JWT_REFRESH_SECRET: same,
      }),
    ).toThrow(/must be distinct/);
  });

  it("rejects localhost DATABASE_URL in production", () => {
    expect(() =>
      loadAppEnv({
        ...base,
        NODE_ENV: "production",
        DATABASE_URL: "postgresql://u:p@127.0.0.1:5432/dairyfarm",
      }),
    ).toThrow(/localhost/);
  });
});
