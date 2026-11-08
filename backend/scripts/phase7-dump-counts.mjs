/**
 * Phase 7: non-destructive pg_dump of DATABASE_URL + read-only row counts.
 * Does not create/restore databases.
 */
import "dotenv/config";
import { spawnSync } from "child_process";
import fs from "fs";
import path from "path";

const source = process.env.DATABASE_URL;
if (!source) {
  console.error("DATABASE_URL missing");
  process.exit(1);
}

const dir = path.resolve("../backups");
fs.mkdirSync(dir, { recursive: true });
const stamp = new Date().toISOString().replace(/[-:TZ.]/g, "").slice(0, 15);
const file = path.join(dir, `dairyfarm_phase7_${stamp}.sql`);

console.log("1) pg_dump...");
const dumpRes = spawnSync(
  "pg_dump",
  [`--dbname=${source}`, "--no-owner", "--format=plain", `--file=${file}`],
  { encoding: "utf8" },
);
if (dumpRes.status !== 0) {
  console.error(dumpRes.stderr || "pg_dump failed");
  process.exit(1);
}
console.log("DUMP_OK bytes=" + fs.statSync(file).size + " file=" + path.basename(file));

const sql = `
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

console.log("2) source counts...");
const q = spawnSync(
  "psql",
  [`--dbname=${source}`, "-t", "-A", "-c", sql],
  { encoding: "utf8" },
);
if (q.status !== 0) {
  console.error(q.stderr || "count query failed");
  process.exit(1);
}
console.log((q.stdout || "").trim());
console.log("SOURCE_COUNTS_OK");
