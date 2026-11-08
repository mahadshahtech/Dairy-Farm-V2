import "dotenv/config";
import postgres from "postgres";

const url = process.env.DATABASE_URL;
if (!url) {
  console.error("DATABASE_URL missing");
  process.exit(1);
}

const adminUrl = url.replace(/\/[^/?]+(\?|$)/, "/postgres$1");
const sql = postgres(adminUrl, { max: 1 });

try {
  await sql`SELECT 1 AS ok`;
  console.log("connected_to_postgres_db: ok");
  try {
    await sql.unsafe("CREATE DATABASE dairyfarm_restore_test");
    console.log("CREATE_DB: OK");
  } catch (e) {
    console.log("CREATE_DB:", String(e.message).split("\n")[0]);
  }
  const exists = await sql`
    SELECT 1 AS ok FROM pg_database WHERE datname = 'dairyfarm_restore_test'
  `;
  console.log(
    "dairyfarm_restore_test_exists:",
    exists.length > 0 ? "yes" : "no",
  );
} catch (e) {
  console.log("connect_fail:", String(e.message).split("\n")[0]);
} finally {
  await sql.end({ timeout: 2 });
}
