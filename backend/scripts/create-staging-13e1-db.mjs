import "dotenv/config";
import postgres from "postgres";

const url = process.env.DATABASE_URL;
if (!url) {
  console.error("DATABASE_URL missing");
  process.exit(1);
}

const parsed = new URL(url);
console.log(`role=${parsed.username} host=${parsed.hostname} source_db=${parsed.pathname.slice(1)}`);

const adminUrl = url.replace(/\/[^/?]+(\?|$)/, "/postgres$1");
const sql = postgres(adminUrl, { max: 1 });

try {
  const me = await sql`
    SELECT current_user AS user, rolcreatedb
    FROM pg_roles
    WHERE rolname = current_user
  `;
  console.log(JSON.stringify(me[0]));

  const exists = await sql`
    SELECT 1 AS ok FROM pg_database WHERE datname = 'dairyfarm_staging_13e1'
  `;
  if (exists.length > 0) {
    console.log("STAGING_DB=exists");
  } else {
    try {
      await sql.unsafe("CREATE DATABASE dairyfarm_staging_13e1");
      console.log("STAGING_DB=created");
    } catch (e) {
      console.log("STAGING_DB_CREATE_ERR=" + String(e.message).split("\n")[0]);
      process.exitCode = 2;
    }
  }
} finally {
  await sql.end({ timeout: 2 });
}
