/**
 * Phase 13E.1 — migrate + synthetic owner seed against isolated staging DB.
 * Does not touch dairyfarm_dev / dairyfarm_demo.
 */
import { spawnSync } from "node:child_process";
import { randomBytes } from "node:crypto";
import { writeFileSync, mkdirSync } from "node:fs";
import { resolve } from "node:path";

const root = resolve(import.meta.dirname, "..");
const secureDir = resolve(root, ".local-staging-13e1");
mkdirSync(secureDir, { recursive: true });

const jwtAccess = randomBytes(32).toString("hex");
const jwtRefresh = randomBytes(32).toString("hex");
const ownerPassword = `Stg13E1_${randomBytes(9).toString("base64url")}!`;
const ownerEmail = `staging.owner.${Date.now()}@dairyfarm.staging.local`;

const envPath = resolve(secureDir, ".env");
const loginPath = resolve(secureDir, "STAGING_LOGIN.json");

const envBody = [
  "NODE_ENV=development",
  "HOST=127.0.0.1",
  "PORT=3011",
  "LOG_LEVEL=info",
  // Isolated staging DB: dairyfarm_restore_test reset for 13E.1 (role lacks CREATEDB).
  // Not dairyfarm_dev / dairyfarm_demo.
  "DATABASE_URL=postgresql://dairyfarm:dairyfarm_dev_local@127.0.0.1:5432/dairyfarm_restore_test",
  `JWT_ACCESS_SECRET=${jwtAccess}`,
  `JWT_REFRESH_SECRET=${jwtRefresh}`,
  "ACCESS_TOKEN_TTL_SECONDS=900",
  "REFRESH_TOKEN_TTL_SECONDS=2592000",
  "PASSWORD_RESET_TTL_SECONDS=900",
  "DEV_EXPOSE_RESET_TOKEN=false",
  "ALLOW_PUBLIC_REGISTRATION=true",
  "CORS_ORIGINS=",
  "EMAIL_PROVIDER=none",
  "UPLOAD_ROOT=uploads-staging-13e1",
  "DB_POOL_MAX=5",
  "GLOBAL_RATE_LIMIT_MAX=120",
  "GLOBAL_RATE_LIMIT_WINDOW=1 minute",
  "TRUST_PROXY=true",
  "",
].join("\n");

writeFileSync(envPath, envBody, { encoding: "utf8", mode: 0o600 });
console.log(`ENV_FILE=${envPath}`);

function run(cmd, args, extraEnv = {}) {
  const res = spawnSync(cmd, args, {
    cwd: root,
    env: { ...process.env, ...extraEnv, DAIRYFARM_ENV_FILE: envPath },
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

writeFileSync(
  loginPath,
  JSON.stringify(
    {
      email: ownerEmail,
      password: ownerPassword,
      note: "Synthetic staging only — not demo credentials",
      createdAt: new Date().toISOString(),
    },
    null,
    2,
  ),
  { encoding: "utf8", mode: 0o600 },
);
console.log(`LOGIN_CARD=${loginPath}`);
console.log("BOOTSTRAP_READY");
