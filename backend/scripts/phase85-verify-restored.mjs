/**
 * Verify dairyfarm_restore_test matches the Phase 7 dump snapshot
 * (not a live source that may have grown since the dump).
 * Does not write to dairyfarm_dev.
 */
import "dotenv/config";
import { spawnSync } from "child_process";
import fs from "fs";
import path from "path";

const source = process.env.DATABASE_URL;
const target = source.replace(/\/([^/?]+)(\?|$)/, "/dairyfarm_restore_test$2");

function q(url, sql) {
  const r = spawnSync("psql", [`--dbname=${url}`, "-t", "-A", "-c", sql], {
    encoding: "utf8",
  });
  if (r.status !== 0) throw new Error(r.stderr || sql);
  return (r.stdout || "").trim();
}

const expected = {
  farms: 1354,
  users: 1465,
  farm_memberships: 1465,
  customers: 280,
  milk_sales: 356,
  customer_payments: 125,
  expenses: 154,
  cattle: 103,
  milk_productions: 106,
  health_events: 22,
};
// Financials recorded at Phase 7 dump time from dump file COPY analysis + prior report;
// recompute from TARGET and from dump-file expected if we stored them.
// Phase 7 live counts matched dump; financials at restore time were measured on TARGET after restore.

console.log("TARGET_SESSION|" + q(target, "SELECT current_user || '|' || current_database()"));
console.log(
  "SOURCE_SESSION|" + q(source, "SELECT current_user || '|' || current_database()"),
);

const countSql = Object.keys(expected)
  .map((t) => `SELECT '${t}=' || count(*)::text FROM ${t}`)
  .join(" UNION ALL ");

const tgt = Object.fromEntries(
  q(target, countSql)
    .split(/\r?\n/)
    .filter(Boolean)
    .map((l) => l.split("=")),
);
const src = Object.fromEntries(
  q(source, countSql)
    .split(/\r?\n/)
    .filter(Boolean)
    .map((l) => l.split("=")),
);

console.log("EXPECTED_FROM_PHASE7_DUMP");
for (const [k, v] of Object.entries(expected)) console.log(`${k}=${v}`);
console.log("TARGET_COUNTS");
for (const [k, v] of Object.entries(tgt)) console.log(`${k}=${v}`);
console.log("LIVE_SOURCE_COUNTS_FOR_CONTEXT_ONLY");
for (const [k, v] of Object.entries(src)) console.log(`${k}=${v}`);

let countsPass = true;
for (const [k, v] of Object.entries(expected)) {
  if (Number(tgt[k]) !== v) {
    console.log(`COUNT_MISMATCH|${k}|expected=${v}|target=${tgt[k]}`);
    countsPass = false;
  }
}
console.log("DUMP_FIDELITY_COUNTS|" + countsPass);

const required = Number(
  q(
    target,
    `SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_name IN
     ('farms','users','farm_memberships','customers','milk_sales','customer_payments','expenses','cattle','milk_productions','health_events','refresh_tokens','sync_change_log')`,
  ),
);
console.log("REQUIRED_TABLES|" + required + "/12");

const orphans = q(
  target,
  `SELECT
    (SELECT count(*) FROM farm_memberships m LEFT JOIN farms f ON f.id=m.farm_id WHERE f.id IS NULL),
    (SELECT count(*) FROM farm_memberships m LEFT JOIN users u ON u.id=m.user_id WHERE u.id IS NULL),
    (SELECT count(*) FROM milk_sales s LEFT JOIN customers c ON c.id=s.customer_id WHERE c.id IS NULL)`,
);
console.log("ORPHANS|" + orphans);
const orphanPass = orphans === "0|0|0";

const fin = q(
  target,
  `SELECT 'sales=' || coalesce(sum(amount::numeric),0)::text FROM milk_sales WHERE voided_at IS NULL
   UNION ALL SELECT 'payments=' || coalesce(sum(amount::numeric),0)::text FROM customer_payments WHERE voided_at IS NULL
   UNION ALL SELECT 'expenses=' || coalesce(sum(amount::numeric),0)::text FROM expenses WHERE voided_at IS NULL`,
);
console.log("TARGET_FINANCIALS");
console.log(fin);

// Parse dump COPY row counts as independent evidence
const dumpPath = path.resolve(
  "../backups/dairyfarm_phase7_202610291738409.sql",
);
const text = fs.readFileSync(dumpPath, "utf8");
function dumpRows(table) {
  const m = text.match(
    new RegExp(
      String.raw`COPY public\.${table} .*?FROM stdin;\n([\s\S]*?)\n\\\.`,
    ),
  );
  if (!m) return -1;
  return m[1].split(/\r?\n/).filter((l) => l.trim()).length;
}
console.log("DUMP_FILE_COPY_COUNTS");
let dumpParsePass = true;
for (const t of Object.keys(expected)) {
  const n = dumpRows(t);
  console.log(`dump_${t}=${n}`);
  if (n !== expected[t] || Number(tgt[t]) !== n) dumpParsePass = false;
}

const pass = countsPass && required >= 12 && orphanPass && dumpParsePass;
console.log(pass ? "PHASE_8_5_RESTORE: PASS" : "PHASE_8_5_RESTORE: FAIL");
console.log(
  "NOTE|Live dairyfarm_dev may be larger than the Phase 7 dump; fidelity is dump→restore_test, not live→restore_test.",
);
process.exit(pass ? 0 : 1);
