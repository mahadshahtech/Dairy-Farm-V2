import { drizzle } from "drizzle-orm/postgres-js";
import postgres from "postgres";
import type { AppEnv } from "../config/env.js";
import * as schema from "./schema/index.js";

export type Database = ReturnType<typeof createDb>["db"];

export function createDb(env: AppEnv) {
  const client = postgres(env.DATABASE_URL, {
    max: env.DB_POOL_MAX,
    idle_timeout: 20,
    connect_timeout: 10,
  });
  const db = drizzle(client, { schema });
  return { db, client };
}
