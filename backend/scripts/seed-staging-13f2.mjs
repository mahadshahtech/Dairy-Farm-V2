/**
 * Phase 13F.2 — migrate + synthetic owner seed against Neon staging DB only.
 *
 * Usage (from backend/):
 *   set DAIRYFARM_ENV_FILE=.local-staging-13f2/.env
 *   node --import tsx scripts/seed-staging-13f2.mjs
 *
 * Does NOT touch dairyfarm_dev / dairyfarm_demo.
 * Bypasses HTTP registration gate (ALLOW_PUBLIC_REGISTRATION stays false in deploy).
 */
import { randomBytes } from "node:crypto";
import { mkdirSync, writeFileSync, readFileSync, existsSync } from "node:fs";
import { resolve, dirname } from "node:path";
import { fileURLToPath } from "node:url";
import { spawnSync } from "node:child_process";

const __dirname = dirname(fileURLToPath(import.meta.url));
const root = resolve(__dirname, "..");
const secureDir = resolve(root, ".local-staging-13f2");
mkdirSync(secureDir, { recursive: true });

const databaseUrl = process.env.DATABASE_URL?.trim();
if (!databaseUrl || !databaseUrl.startsWith("postgres")) {
  console.error(
    "BLOCKED: set DATABASE_URL to the Neon staging connection string (sslmode=require).",
  );
  console.error(
    "Do not paste it into chat. Export it in your local shell only.",
  );
  process.exit(2);
}

if (
  /dairyfarm_dev|dairyfarm_demo|127\.0\.0\.1|localhost/i.test(databaseUrl)
) {
  console.error(
    "REFUSED: DATABASE_URL looks like local demo/dev. Use a dedicated Neon staging database.",
  );
  process.exit(2);
}

const jwtAccess = randomBytes(32).toString("hex");
const jwtRefresh = randomBytes(32).toString("hex");
const cronSecret = randomBytes(24).toString("hex");
const ownerPassword = `Stg13F2_${randomBytes(9).toString("base64url")}!`;
const ownerEmail = `staging.owner.13f2.${Date.now()}@dairyfarm.staging.local`;

const envPath = resolve(secureDir, ".env");
const loginPath = resolve(secureDir, "STAGING_LOGIN.json");
const renderEnvPath = resolve(secureDir, "render-env.checklist.txt");

const envBody = [
  "NODE_ENV=production",
  "HOST=0.0.0.0",
  "PORT=3010",
  "LOG_LEVEL=info",
  `DATABASE_URL=${databaseUrl}`,
  `JWT_ACCESS_SECRET=${jwtAccess}`,
  `JWT_REFRESH_SECRET=${jwtRefresh}`,
  "ACCESS_TOKEN_TTL_SECONDS=900",
  "REFRESH_TOKEN_TTL_SECONDS=2592000",
  "PASSWORD_RESET_TTL_SECONDS=900",
  "DEV_EXPOSE_RESET_TOKEN=false",
  "ALLOW_PUBLIC_REGISTRATION=false",
  "CORS_ORIGINS=",
  "COOKIE_SECURE=true",
  "EMAIL_PROVIDER=none",
  "UPLOAD_ROOT=uploads-staging-13f2",
  "WEB_STATIC_ROOT=",
  "DB_POOL_MAX=5",
  "GLOBAL_RATE_LIMIT_MAX=120",
  "GLOBAL_RATE_LIMIT_WINDOW=1 minute",
  "TRUST_PROXY=true",
  `CRON_SECRET=${cronSecret}`,
  "",
].join("\n");

writeFileSync(envPath, envBody, { encoding: "utf8", mode: 0o600 });
console.log(`ENV_FILE=${envPath}`);

function run(cmd, args) {
  const res = spawnSync(cmd, args, {
    cwd: root,
    env: { ...process.env, DAIRYFARM_ENV_FILE: envPath },
    encoding: "utf8",
    shell: process.platform === "win32",
  });
  if (res.stdout) process.stdout.write(res.stdout);
  if (res.stderr) process.stderr.write(res.stderr);
  if (res.status !== 0) {
    throw new Error(`${cmd} ${args.join(" ")} failed with ${res.status}`);
  }
}

run("npx", ["tsx", "src/db/migrate.ts"]);

// Seed via AuthService (HTTP registration remains disabled).
const seedTs = `
import { loadAppEnv } from "../src/config/env.js";
import { createDb } from "../src/db/client.js";
import { AuthService } from "../src/services/auth-service.js";

const env = loadAppEnv();
const { db, client } = createDb(env);
const auth = new AuthService(db, env);
try {
  const session = await auth.registerFarm({
    farmName: "13F2 Staging Synthetic Farm",
    ownerFullName: "Staging Owner",
    email: ${JSON.stringify(ownerEmail)},
    password: ${JSON.stringify(ownerPassword)},
    audience: "dairyfarm-android",
  });
  console.log(JSON.stringify({
    farmId: session.farm.id,
    userId: session.user.id,
    membershipId: session.membership.id,
  }));
} finally {
  await client.end({ timeout: 5 });
}
`;

const seedFile = resolve(secureDir, "seed-once.mts");
writeFileSync(seedFile, seedTs, "utf8");
run("npx", ["tsx", seedFile]);

writeFileSync(
  loginPath,
  JSON.stringify(
    {
      email: ownerEmail,
      password: ownerPassword,
      farmName: "13F2 Staging Synthetic Farm",
      note: "Synthetic staging only — not demo credentials. Do not commit.",
      createdAt: new Date().toISOString(),
    },
    null,
    2,
  ),
  { encoding: "utf8", mode: 0o600 },
);

writeFileSync(
  renderEnvPath,
  [
    "# Paste into Render Dashboard → Environment (never commit real values).",
    "NODE_ENV=production",
    "HOST=0.0.0.0",
    "TRUST_PROXY=true",
    "COOKIE_SECURE=true",
    "DEV_EXPOSE_RESET_TOKEN=false",
    "ALLOW_PUBLIC_REGISTRATION=false",
    "EMAIL_PROVIDER=none",
    "CORS_ORIGINS=",
    "WEB_STATIC_ROOT=/app/public",
    "UPLOAD_ROOT=/app/uploads",
    "DB_POOL_MAX=5",
    "DATABASE_URL=<Neon pooled URI with sslmode=require>",
    `JWT_ACCESS_SECRET=${jwtAccess}`,
    `JWT_REFRESH_SECRET=${jwtRefresh}`,
    `CRON_SECRET=${cronSecret}`,
    "",
  ].join("\n"),
  { encoding: "utf8", mode: 0o600 },
);

console.log(`LOGIN_CARD=${loginPath}`);
console.log(`RENDER_ENV_CHECKLIST=${renderEnvPath}`);
console.log("SEED_COMPLETE");
