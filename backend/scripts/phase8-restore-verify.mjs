/**
 * Phase 8 isolated restore verification.
 *
 * SAFETY:
 * - Never writes to DATABASE_URL (source).
 * - Target must differ from source.
 * - Target name must contain "restore" OR be an explicitly allow-listed empty
 *   scratch DB via ALLOW_SCRATCH_TARGET=dairyfarm_test (Phase 8 only).
 * - Target must have zero public tables unless YES_WIPE_TARGET=YES_WIPE_TARGET
 *   (still never the source DB).
 * - Does not GRANT CREATEDB or alter the dairyfarm role.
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

function withDbName(url, name) {
  return url.replace(/\/([^/?]+)(\?|$)/, `/${name}$2`);
}

function run(cmd, args) {
  return spawnSync(cmd, args, { encoding: "utf8" });
}

const source = process.env.DATABASE_URL;
if (!source) {
  console.error("DATABASE_URL missing");
  process.exit(1);
}

const sourceName = dbName(source);
let target = process.env.TARGET_DATABASE_URL;
const scratchAllow = process.env.ALLOW_SCRATCH_TARGET; // e.g. dairyfarm_test
const dumpArg = process.env.DUMP_FILE;

if (!target && scratchAllow) {
  target = withDbName(source, scratchAllow);
  console.log(
    `Using ALLOW_SCRATCH_TARGET=${scratchAllow} → target DB name only (credentials from DATABASE_URL host/user).`,
  );
}

if (!target) {
  console.log(
    "RESTORE VERIFICATION: BLOCKED — set TARGET_DATABASE_URL or ALLOW_SCRATCH_TARGET=dairyfarm_test",
  );
  console.log(
    "As postgres superuser once: CREATE DATABASE dairyfarm_restore_test OWNER dairyfarm;",
  );
  process.exit(2);
}

if (normalize(source) === normalize(target)) {
  console.error("REFUSED: target equals source");
  process.exit(1);
}

const tName = dbName(target);
const sName = sourceName;
if (tName === sName) {
  console.error("REFUSED: target name equals source name");
  process.exit(1);
}

const allowedScratch = scratchAllow && tName === scratchAllow;
if (!/restore/i.test(tName) && !allowedScratch) {
  console.error(
    `REFUSED: target name '${tName}' must contain 'restore' (or match ALLOW_SCRATCH_TARGET)`,
  );
  process.exit(1);
}

console.log(`SOURCE_DB=${sName}`);
console.log(`TARGET_DB=${tName}`);

// Connectivity
const ping = run("psql", [
  `--dbname=${target}`,
  "-t",
  "-A",
  "-c",
  "SELECT current_user || '|' || current_database()",
]);
if (ping.status !== 0) {
  console.error("Cannot connect to target:");
  console.error((ping.stderr || "").slice(0, 400));
  console.log("RESTORE VERIFICATION: BLOCKED — target unreachable with app credentials");
  process.exit(2);
}
console.log("TARGET_SESSION|" + (ping.stdout || "").trim());

const tablesRes = run("psql", [
  `--dbname=${target}`,
  "-t",
  "-A",
  "-c",
  "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public'",
]);
const tableCount = Number((tablesRes.stdout || "0").trim());
console.log("TARGET_PUBLIC_TABLES|" + tableCount);

if (tableCount > 0) {
  if (process.env.YES_WIPE_TARGET !== "YES_WIPE_TARGET") {
    console.error(
      "REFUSED: target not empty. Recreate empty DB or set YES_WIPE_TARGET=YES_WIPE_TARGET (never source).",
    );
    process.exit(1);
  }
  console.log("Wiping public schema on TARGET only...");
  const wipe = run("psql", [
    `--dbname=${target}`,
    "-v",
    "ON_ERROR_STOP=1",
    "-c",
    "DROP SCHEMA public CASCADE; CREATE SCHEMA public; GRANT ALL ON SCHEMA public TO CURRENT_USER; GRANT ALL ON SCHEMA public TO public;",
  ]);
  if (wipe.status !== 0) {
    console.error(wipe.stderr || "wipe failed");
    process.exit(1);
  }
}

let dump = dumpArg;
if (!dump) {
  const dir = path.resolve("../backups");
  const candidates = fs
    .readdirSync(dir)
    .filter((f) => f.startsWith("dairyfarm_phase7_") && f.endsWith(".sql"))
    .map((f) => ({ f, t: fs.statSync(path.join(dir, f)).mtimeMs }))
    .sort((a, b) => b.t - a.t);
  if (!candidates.length) {
    console.error("No Phase 7 dump found under backups/");
    process.exit(1);
  }
  dump = path.join(dir, candidates[0].f);
}
if (!fs.existsSync(dump)) {
  console.error("Dump missing: " + dump);
  process.exit(1);
}
console.log("DUMP|" + path.basename(dump) + "|bytes=" + fs.statSync(dump).size);

console.log("Restoring dump into TARGET only...");
const restore = run("psql", [
  `--dbname=${target}`,
  "-v",
  "ON_ERROR_STOP=1",
  "-f",
  dump,
]);
if (restore.status !== 0) {
  console.error((restore.stderr || restore.stdout || "").slice(0, 800));
  console.error("RESTORE FAILED");
  process.exit(1);
}
console.log("RESTORE_APPLY|ok");

const countSql = `
SELECT 'farms=' || count(*)::text FROM farms
UNION ALL SELECT 'users=' || count(*)::text FROM users
UNION ALL SELECT 'farm_memberships=' || count(*)::text FROM farm_memberships
UNION ALL SELECT 'customers=' || count(*)::text FROM customers
UNION ALL SELECT 'milk_sales=' || count(*)::text FROM milk_sales
UNION ALL SELECT 'customer_payments=' || count(*)::text FROM customer_payments
UNION ALL SELECT 'expenses=' || count(*)::text FROM expenses
UNION ALL SELECT 'cattle=' || count(*)::text FROM cattle
UNION ALL SELECT 'milk_productions=' || count(*)::text FROM milk_productions
UNION ALL SELECT 'health_events=' || count(*)::text FROM health_events;
`;

const srcCounts = run("psql", [`--dbname=${source}`, "-t", "-A", "-c", countSql]);
const tgtCounts = run("psql", [`--dbname=${target}`, "-t", "-A", "-c", countSql]);
console.log("SOURCE_COUNTS");
console.log((srcCounts.stdout || "").trim());
console.log("TARGET_COUNTS");
console.log((tgtCounts.stdout || "").trim());

const srcLines = (srcCounts.stdout || "").trim().split(/\r?\n/);
const tgtLines = (tgtCounts.stdout || "").trim().split(/\r?\n/);
const countsMatch =
  srcLines.length === tgtLines.length &&
  srcLines.every((l, i) => l === tgtLines[i]);
console.log("COUNTS_MATCH|" + countsMatch);

// Schema: required tables exist
const schema = run("psql", [
  `--dbname=${target}`,
  "-t",
  "-A",
  "-c",
  `SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_name IN
   ('farms','users','farm_memberships','customers','milk_sales','customer_payments','expenses','cattle','milk_productions','health_events','refresh_tokens','sync_change_log')`,
]);
const required = Number((schema.stdout || "0").trim());
console.log("REQUIRED_TABLES_PRESENT|" + required + "/12");

// FK sample: memberships reference farms/users
const fk = run("psql", [
  `--dbname=${target}`,
  "-t",
  "-A",
  "-c",
  `SELECT
    (SELECT count(*) FROM farm_memberships m LEFT JOIN farms f ON f.id=m.farm_id WHERE f.id IS NULL) AS orphan_farm,
    (SELECT count(*) FROM farm_memberships m LEFT JOIN users u ON u.id=m.user_id WHERE u.id IS NULL) AS orphan_user,
    (SELECT count(*) FROM milk_sales s LEFT JOIN customers c ON c.id=s.customer_id WHERE c.id IS NULL) AS orphan_sale_customer
  `,
]);
console.log("ORPHAN_CHECKS|" + (fk.stdout || fk.err || "").trim());

// Financial totals
const finSql = `
SELECT
  'sales_amount=' || coalesce(sum(amount::numeric),0)::text FROM milk_sales WHERE voided_at IS NULL
UNION ALL
SELECT 'payments_amount=' || coalesce(sum(amount::numeric),0)::text FROM customer_payments WHERE voided_at IS NULL
UNION ALL
SELECT 'expenses_amount=' || coalesce(sum(amount::numeric),0)::text FROM expenses WHERE voided_at IS NULL
`;
const srcFin = run("psql", [`--dbname=${source}`, "-t", "-A", "-c", finSql]);
const tgtFin = run("psql", [`--dbname=${target}`, "-t", "-A", "-c", finSql]);
console.log("SOURCE_FINANCIALS");
console.log((srcFin.stdout || srcFin.stderr || "").trim());
console.log("TARGET_FINANCIALS");
console.log((tgtFin.stdout || tgtFin.stderr || "").trim());

const srcFinLines = (srcFin.stdout || "").trim().split(/\r?\n/).filter(Boolean);
const tgtFinLines = (tgtFin.stdout || "").trim().split(/\r?\n/).filter(Boolean);
const finMatch =
  srcFin.status === 0 &&
  tgtFin.status === 0 &&
  srcFinLines.length === tgtFinLines.length &&
  srcFinLines.every((l, i) => l === tgtFinLines[i]);
console.log("FINANCIALS_MATCH|" + finMatch);

const pass =
  countsMatch && required >= 12 && finMatch && (fk.stdout || "").includes("0|0|0");
console.log(pass ? "RESTORE VERIFICATION: PASS" : "RESTORE VERIFICATION: FAIL");
process.exit(pass ? 0 : 1);
