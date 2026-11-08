import "dotenv/config";
import { spawnSync } from "child_process";
import fs from "fs";
import path from "path";

const url = process.env.DATABASE_URL;
if (!url) {
  console.error("DATABASE_URL missing");
  process.exit(1);
}

const dir = path.resolve("../backups");
fs.mkdirSync(dir, { recursive: true });
const dump = path.join(dir, "phase12_restore_probe.sql");
const dumpRes = spawnSync(
  "pg_dump",
  [`--dbname=${url}`, "--no-owner", "--format=plain", `--file=${dump}`],
  { encoding: "utf8" },
);
console.log("pg_dump_exit", dumpRes.status);
const size = fs.existsSync(dump) ? fs.statSync(dump).size : 0;
console.log("dump_bytes", size);
const smoke = spawnSync(
  "psql",
  [`--dbname=${url}`, "-t", "-A", "-c", "SELECT count(*) FROM farms;"],
  { encoding: "utf8" },
);
console.log("farms_count", (smoke.stdout || "").trim());
const ok = dumpRes.status === 0 && size > 0;
console.log("DUMP_PROBE", ok ? "PASS" : "FAIL");
if (fs.existsSync(dump)) fs.unlinkSync(dump);
process.exit(ok ? 0 : 1);
