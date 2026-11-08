/**
 * Phase 8.5: restore Phase 7 dump into dairyfarm_restore_test only.
 * Never targets dairyfarm_dev. Does not print connection secrets.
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

const sourceName = (source.match(/\/([^/?]+)(\?|$)/) || [])[1];
if (sourceName !== "dairyfarm_dev") {
  console.error(`REFUSED: expected source dairyfarm_dev, got ${sourceName}`);
  process.exit(1);
}

const target = source.replace(/\/([^/?]+)(\?|$)/, "/dairyfarm_restore_test$2");
const targetName = (target.match(/\/([^/?]+)(\?|$)/) || [])[1];
if (targetName !== "dairyfarm_restore_test") {
  console.error("REFUSED: target derivation failed");
  process.exit(1);
}

const dir = path.resolve("../backups");
const dump =
  process.env.DUMP_FILE ||
  fs
    .readdirSync(dir)
    .filter((f) => f.startsWith("dairyfarm_phase7_") && f.endsWith(".sql"))
    .map((f) => ({ f, t: fs.statSync(path.join(dir, f)).mtimeMs }))
    .sort((a, b) => b.t - a.t)
    .map((x) => path.join(dir, x.f))[0];

if (!dump || !fs.existsSync(dump)) {
  console.error("Phase 7 dump not found");
  process.exit(1);
}

console.log(`SOURCE_DB=${sourceName}`);
console.log(`TARGET_DB=${targetName}`);
console.log(`DUMP=${path.basename(dump)}`);
console.log("SOURCE_EQ_TARGET=" + (source === target));

const env = {
  ...process.env,
  DATABASE_URL: source,
  TARGET_DATABASE_URL: target,
  DUMP_FILE: dump,
};
delete env.ALLOW_SCRATCH_TARGET;
delete env.YES_WIPE_TARGET;

const r = spawnSync("node", ["scripts/phase8-restore-verify.mjs"], {
  env,
  encoding: "utf8",
});
process.stdout.write(r.stdout || "");
process.stderr.write(r.stderr || "");
process.exit(r.status ?? 1);
