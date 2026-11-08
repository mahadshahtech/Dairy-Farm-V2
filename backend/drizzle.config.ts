import { defineConfig } from "drizzle-kit";
import { config as loadEnv } from "dotenv";

loadEnv();

export default defineConfig({
  schema: "./src/db/schema/index.ts",
  out: "./drizzle",
  dialect: "postgresql",
  dbCredentials: {
    url:
      process.env.DATABASE_URL ??
      "postgresql://dairyfarm:dairyfarm_dev_local@127.0.0.1:5432/dairyfarm_dev",
  },
  strict: true,
  verbose: true,
});
