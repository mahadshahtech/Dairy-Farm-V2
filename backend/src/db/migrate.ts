import { migrate } from "drizzle-orm/postgres-js/migrator";
import { loadAppEnv } from "../config/env.js";
import { createDb } from "./client.js";

async function main() {
  const env = loadAppEnv();
  const { db, client } = createDb(env);
  try {
    await migrate(db, { migrationsFolder: "./drizzle" });
    console.log("Migrations applied successfully.");
  } finally {
    await client.end({ timeout: 5 });
  }
}

main().catch((error: unknown) => {
  console.error("Migration failed:", error);
  process.exit(1);
});
