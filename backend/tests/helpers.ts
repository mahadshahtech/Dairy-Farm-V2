import type { AppEnv } from "../src/config/env.js";
import { loadAppEnv } from "../src/config/env.js";
import { buildApp, type AppContext } from "../src/app.js";

export function testEnv(
  overrides: Partial<NodeJS.ProcessEnv> = {},
): AppEnv {
  return loadAppEnv({
    ...process.env,
    NODE_ENV: "test",
    LOG_LEVEL: "silent",
    JWT_ACCESS_SECRET:
      process.env.JWT_ACCESS_SECRET ??
      "test_access_secret_dairyfarm_phase1_32chars",
    JWT_REFRESH_SECRET:
      process.env.JWT_REFRESH_SECRET ??
      "test_refresh_secret_dairyfarm_phase1_32chars",
    DEV_EXPOSE_RESET_TOKEN: "true",
    ACCESS_TOKEN_TTL_SECONDS: "60",
    ...overrides,
  });
}

export async function createTestApp(
  overrides: Partial<NodeJS.ProcessEnv> = {},
): Promise<AppContext> {
  return buildApp(testEnv(overrides));
}

export function uniqueSuffix(): string {
  return `${Date.now()}_${Math.random().toString(36).slice(2, 8)}`;
}
