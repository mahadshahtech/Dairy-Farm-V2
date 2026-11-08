/**
 * Phase 8: inspect current DB role capabilities (no privilege grants).
 * Loads backend/.env DATABASE_URL only.
 */
import "dotenv/config";
import { spawnSync } from "child_process";

const url = process.env.DATABASE_URL;
if (!url) {
  console.error("DATABASE_URL missing");
  process.exit(1);
}

function q(sql) {
  const r = spawnSync(
    "psql",
    [`--dbname=${url}`, "-t", "-A", "-F", "|", "-c", sql],
    { encoding: "utf8" },
  );
  return {
    code: r.status,
    out: (r.stdout || "").trim(),
    err: (r.stderr || "").trim(),
  };
}

const who = q(`
SELECT current_user, session_user, current_database(),
       r.rolsuper::text, r.rolcreatedb::text, r.rolcreaterole::text
FROM pg_roles r WHERE r.rolname = current_user
`);
console.log("CURRENT_ROLE|" + (who.out || who.err));

const canCreate = q(`SELECT has_database_privilege(current_user, 'CREATE')`);
console.log("HAS_CREATE_ON_CLUSTER|" + (canCreate.out || canCreate.err));

const loginRoles = q(`
SELECT rolname || '|super=' || rolsuper::text || '|createdb=' || rolcreatedb::text
FROM pg_roles WHERE rolcanlogin ORDER BY rolname
`);
console.log("LOGIN_ROLES_BEGIN");
console.log(loginRoles.out || loginRoles.err);
console.log("LOGIN_ROLES_END");

const dbs = q(`
SELECT datname || '|owner=' || pg_catalog.pg_get_userbyid(datdba)
FROM pg_database WHERE NOT datistemplate ORDER BY 1
`);
console.log("DATABASES_BEGIN");
console.log(dbs.out || dbs.err);
console.log("DATABASES_END");

const createTry = spawnSync(
  "psql",
  [
    `--dbname=${url.replace(/\/[^/?]+(\?|$)/, "/postgres$1")}`,
    "-c",
    "SELECT 1",
  ],
  { encoding: "utf8" },
);
console.log(
  "CONNECT_POSTGRES_DB|" +
    (createTry.status === 0 ? "ok" : (createTry.stderr || "").slice(0, 200)),
);

const mk = spawnSync(
  "psql",
  [
    `--dbname=${url.replace(/\/[^/?]+(\?|$)/, "/postgres$1")}`,
    "-c",
    "CREATE DATABASE dairyfarm_restore_test OWNER CURRENT_USER",
  ],
  { encoding: "utf8" },
);
console.log(
  "CREATE_RESTORE_DB|" +
    (mk.status === 0 ? "ok" : (mk.stderr || mk.stdout || "").trim().slice(0, 300)),
);
