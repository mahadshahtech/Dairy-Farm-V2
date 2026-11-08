/**
 * RC1 isolated restore verification.
 * Loads backend/.env DATABASE_URL as SOURCE only.
 * Requires TARGET_DATABASE_URL (name must contain "restore").
 * Never writes to the source database.
 */
import "dotenv/config";
import { spawnSync } from "child_process";
import fs from "fs";
import path from "path";

function dbName(url) {
  const m = url.match(/\/([^/?]+)(\?|$)/);
  if (!m) throw new Error("Cannot parse DB name");
  return m[1];
}

function normalize(url) {
  return url.trim().replace(/\/$/, "");
}

const source = process.env.DATABASE_URL;
const target = process.env.TARGET_DATABASE_URL;

if (!source) {
  console.error("DATABASE_URL missing");
  process.exit(1);
}
if (!target) {
  console.log(
    "RESTORE VERIFICATION: BLOCKED — set TARGET_DATABASE_URL to an empty DB named like dairyfarm_restore_test",
  );
  console.log(
    "As postgres superuser once: CREATE DATABASE dairyfarm_restore_test OWNER <app_role>;",
  );
  process.exit(2);
}

if (normalize(source) === normalize(target)) {
  console.error("REFUSED: target equals source");
  process.exit(1);
}

const tName = dbName(target);
if (!/restore/i.test(tName)) {
  console.error(`REFUSED: target name '${tName}' must contain 'restore'`);
  process.exit(1);
}

const dir = path.resolve("../backups");
fs.mkdirSync(dir, { recursive: true });
const dump = path.join(dir, `rc1_verify_${Date.now()}.sql`);

console.log("1) pg_dump source...");
const dumpRes = spawnSync(
  "pg_dump",
  [`--dbname=${source}`, "--no-owner", "--format=plain", `--file=${dump}`],
  { encoding: "utf8" },
);
if (dumpRes.status !== 0) {
  console.error(dumpRes.stderr || "pg_dump failed");
  process.exit(1);
}
console.log("   bytes", fs.statSync(dump).size);

console.log("2) validate target emptiness...");
const countRes = spawnSync(
  "psql",
  [
    `--dbname=${target}`,
    "-t",
    "-A",
    "-c",
    "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public';",
  ],
  { encoding: "utf8" },
);
if (countRes.status !== 0) {
  console.error(
    "Cannot connect to TARGET_DATABASE_URL. Create the DB first, then retry.",
  );
  console.error((countRes.stderr || "").slice(0, 400));
  fs.unlinkSync(dump);
  process.exit(2);
}
const tables = Number((countRes.stdout || "0").trim());
console.log("   public tables =", tables);
if (tables > 0) {
  if (process.env.YES_WIPE_TARGET !== "YES_WIPE_TARGET") {
    console.error(
      "REFUSED: target not empty. Recreate empty DB or set YES_WIPE_TARGET=YES_WIPE_TARGET",
    );
    fs.unlinkSync(dump);
    process.exit(1);
  }
  const wipe = spawnSync(
    "psql",
    [
      `--dbname=${target}`,
      "-v",
      "ON_ERROR_STOP=1",
      "-c",
      "DROP SCHEMA public CASCADE; CREATE SCHEMA public;",
    ],
    { encoding: "utf8" },
  );
  if (wipe.status !== 0) {
    console.error("wipe failed");
    fs.unlinkSync(dump);
    process.exit(1);
  }
}

console.log("3) restore...");
const restore = spawnSync(
  "psql",
  [`--dbname=${target}`, "-v", "ON_ERROR_STOP=1", "-f", dump],
  { encoding: "utf8" },
);
fs.unlinkSync(dump);
if (restore.status !== 0) {
  console.error((restore.stderr || "").slice(0, 800));
  process.exit(1);
}

console.log("4) counts...");
for (const q of [
  "SELECT count(*) FROM farms",
  "SELECT count(*) FROM users",
  "SELECT count(*) FROM milk_sales",
]) {
  const r = spawnSync(
    "psql",
    [`--dbname=${target}`, "-t", "-A", "-c", q + ";"],
    { encoding: "utf8" },
  );
  console.log("  ", q, "=>", (r.stdout || "").trim());
}

console.log("RESTORE VERIFICATION: PASS");
process.exit(0);
