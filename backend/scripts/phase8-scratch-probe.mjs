import "dotenv/config";
import { spawnSync } from "child_process";

const src = process.env.DATABASE_URL;
const tgt = src.replace(/\/([^/?]+)(\?|$)/, "/dairyfarm_test$2");

function q(url, sql) {
  const r = spawnSync("psql", [`--dbname=${url}`, "-t", "-A", "-c", sql], {
    encoding: "utf8",
  });
  return { c: r.status, o: (r.stdout || "").trim(), e: (r.stderr || "").trim() };
}

const p = q(tgt, "SELECT current_user || chr(124) || current_database()");
console.log("PING", JSON.stringify(p));
const t = q(
  tgt,
  "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public'",
);
console.log("TABLES", JSON.stringify(t));
const names = q(
  tgt,
  "SELECT coalesce(string_agg(table_name, ',' ORDER BY table_name), '') FROM information_schema.tables WHERE table_schema = 'public'",
);
console.log("NAMES", names.o.slice(0, 800), names.e.slice(0, 200));
