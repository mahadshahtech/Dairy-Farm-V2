import { config as loadEnv } from "dotenv";
import { z } from "zod";

// Prefer DAIRYFARM_ENV_FILE (e.g. D:\secure\dairyfarm-demo\.env) so demo secrets
// stay outside the repository. Falls back to backend/.env for local development.
// When an explicit profile file is set, override any ambient shell DATABASE_URL/etc.
const envFile = process.env.DAIRYFARM_ENV_FILE ?? ".env";
loadEnv({
  path: envFile,
  override: Boolean(process.env.DAIRYFARM_ENV_FILE),
});

const WEAK_SECRET_MARKERS = [
  "replace_with",
  "changeme",
  "secret_secret",
  "test_access_secret",
  "test_refresh_secret",
  // Use trailing underscore so "dairyfarm_phase12" is not a false positive.
  "dairyfarm_phase1_",
];

const envSchema = z.object({
  NODE_ENV: z
    .enum(["development", "test", "production"])
    .default("development"),
  HOST: z.string().default("0.0.0.0"),
  PORT: z.coerce.number().int().positive().default(3010),
  LOG_LEVEL: z
    .enum(["fatal", "error", "warn", "info", "debug", "trace", "silent"])
    .default("info"),
  DATABASE_URL: z
    .string()
    .min(1, "DATABASE_URL is required")
    .refine(
      (value) => value.startsWith("postgres"),
      "DATABASE_URL must be a PostgreSQL connection string",
    ),
  /**
   * Signs access JWTs only. Refresh tokens are opaque DB-backed tokens;
   * JWT_REFRESH_SECRET is retained for config symmetry / future use and must
   * still be set to a strong unique value in production.
   */
  JWT_ACCESS_SECRET: z
    .string()
    .min(32, "JWT_ACCESS_SECRET must be at least 32 characters"),
  JWT_REFRESH_SECRET: z
    .string()
    .min(32, "JWT_REFRESH_SECRET must be at least 32 characters"),
  ACCESS_TOKEN_TTL_SECONDS: z.coerce.number().int().positive().default(900),
  REFRESH_TOKEN_TTL_SECONDS: z.coerce
    .number()
    .int()
    .positive()
    .default(60 * 60 * 24 * 30),
  PASSWORD_RESET_TTL_SECONDS: z.coerce.number().int().positive().default(900),
  /**
   * When true (default only safe in development/test), forgot-password and
   * invitation responses may include one-time tokens for local testing.
   * NEVER enable in production.
   */
  DEV_EXPOSE_RESET_TOKEN: z
    .enum(["true", "false"])
    .default("false")
    .transform((v) => v === "true"),
  /**
   * When false, `POST /v1/auth/register-farm` returns 403.
   * Unset defaults: enabled in development/test (local onboarding), disabled in production.
   * Remote demo / tunnel profiles must set ALLOW_PUBLIC_REGISTRATION=false explicitly.
   */
  ALLOW_PUBLIC_REGISTRATION: z.enum(["true", "false"]).optional(),
  /** Comma-separated browser origins. Empty/false means CORS disabled (mobile-first). */
  CORS_ORIGINS: z.string().default(""),
  /** Absolute or relative directory for cattle photos and expense receipts. */
  UPLOAD_ROOT: z.string().default("uploads"),
  /**
   * Optional absolute/relative path to Vite `web/dist` for same-origin staging/prod.
   * Empty = API-only (JSON `GET /`).
   */
  WEB_STATIC_ROOT: z.string().default(""),
  /** Keep low on Neon Free / small managed Postgres (connection caps). */
  DB_POOL_MAX: z.coerce.number().int().positive().default(10),
  GLOBAL_RATE_LIMIT_MAX: z.coerce.number().int().positive().default(600),
  GLOBAL_RATE_LIMIT_WINDOW: z.string().default("1 minute"),
  TRUST_PROXY: z
    .enum(["true", "false"])
    .default("false")
    .transform((v) => v === "true"),
  /**
   * Optional shared secret for /v1/month-closing/process-auto-close.
   * When set, callers must send header X-DairyFarm-Cron-Secret matching this value
   * in addition to an Owner JWT. Empty = Owner JWT only (dev/test).
   */
  CRON_SECRET: z.string().default(""),
  /**
   * Email delivery adapter for password reset + invitations.
   * `none` = no outbound send (default). `console` = log locally (dev/test only).
   * Paid providers are not wired in Phase 13B.
   */
  EMAIL_PROVIDER: z.enum(["none", "console"]).default("none"),
  /**
   * Force Secure on auth cookies. Unset: Secure in production, optional in dev/test.
   */
  COOKIE_SECURE: z
    .enum(["true", "false"])
    .optional()
    .transform((v) => (v === undefined ? undefined : v === "true")),
});

type EnvParsed = z.infer<typeof envSchema>;

export type AppEnv = Omit<
  EnvParsed,
  "ALLOW_PUBLIC_REGISTRATION" | "COOKIE_SECURE"
> & {
  /** Resolved boolean — see ALLOW_PUBLIC_REGISTRATION env docs. */
  ALLOW_PUBLIC_REGISTRATION: boolean;
  /** Resolved Secure flag for browser auth cookies. */
  COOKIE_SECURE: boolean;
};

function looksWeak(secret: string): boolean {
  const lower = secret.toLowerCase();
  return WEAK_SECRET_MARKERS.some((m) => lower.includes(m));
}

function resolveAllowPublicRegistration(
  raw: EnvParsed["ALLOW_PUBLIC_REGISTRATION"],
  nodeEnv: EnvParsed["NODE_ENV"],
): boolean {
  if (raw === "true") return true;
  if (raw === "false") return false;
  // Unset: allow local onboarding; deny in production.
  return nodeEnv !== "production";
}

export function loadAppEnv(
  source: NodeJS.ProcessEnv = process.env,
): AppEnv {
  const parsed = envSchema.safeParse(source);
  if (!parsed.success) {
    const details = parsed.error.issues
      .map((issue) => `${issue.path.join(".")}: ${issue.message}`)
      .join("; ");
    throw new Error(`Invalid environment configuration: ${details}`);
  }

  const raw = parsed.data;
  const env: AppEnv = {
    ...raw,
    ALLOW_PUBLIC_REGISTRATION: resolveAllowPublicRegistration(
      raw.ALLOW_PUBLIC_REGISTRATION,
      raw.NODE_ENV,
    ),
    COOKIE_SECURE:
      raw.COOKIE_SECURE !== undefined
        ? raw.COOKIE_SECURE
        : raw.NODE_ENV === "production",
  };

  if (env.NODE_ENV === "production") {
    if (env.DEV_EXPOSE_RESET_TOKEN) {
      throw new Error("DEV_EXPOSE_RESET_TOKEN must be false in production");
    }
    if (env.ALLOW_PUBLIC_REGISTRATION) {
      throw new Error(
        "ALLOW_PUBLIC_REGISTRATION must be false in production",
      );
    }
    if (looksWeak(env.JWT_ACCESS_SECRET) || looksWeak(env.JWT_REFRESH_SECRET)) {
      throw new Error(
        "JWT secrets appear to be development placeholders; refuse to start in production",
      );
    }
    if (env.JWT_ACCESS_SECRET === env.JWT_REFRESH_SECRET) {
      throw new Error(
        "JWT_ACCESS_SECRET and JWT_REFRESH_SECRET must be distinct in production",
      );
    }
    if (
      env.DATABASE_URL.includes("127.0.0.1") ||
      env.DATABASE_URL.includes("localhost")
    ) {
      throw new Error(
        "DATABASE_URL points at localhost; refuse production start without an explicit remote database",
      );
    }
    // Credentialed browser CORS must never use wildcard.
    const cors = env.CORS_ORIGINS.trim();
    if (cors === "*" || cors === "true") {
      throw new Error(
        "CORS_ORIGINS must be an explicit comma-separated origin list in production (wildcard forbidden with credentialed web auth)",
      );
    }
    if (env.EMAIL_PROVIDER === "console") {
      throw new Error(
        "EMAIL_PROVIDER=console is not allowed in production; use none or a real provider later",
      );
    }
  }
  return env;
}

/**
 * Parse CORS_ORIGINS.
 * - empty / false → CORS disabled
 * - true / * → allow all (development only; production boot refuses *)
 * - comma list → explicit origins (required for credentialed web)
 */
export function parseCorsOrigins(corsOrigins: string): boolean | string[] {
  const trimmed = corsOrigins.trim();
  if (!trimmed || trimmed === "false") return false;
  if (trimmed === "true" || trimmed === "*") return true;
  return trimmed
    .split(",")
    .map((o) => o.trim())
    .filter(Boolean);
}

/** True when CORS is an explicit allow-list (safe for Access-Control-Allow-Credentials). */
export function corsAllowsCredentials(
  corsOrigin: boolean | string[] | false,
): boolean {
  return Array.isArray(corsOrigin) && corsOrigin.length > 0;
}
