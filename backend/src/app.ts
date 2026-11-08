import Fastify from "fastify";
import cors from "@fastify/cors";
import rateLimit from "@fastify/rate-limit";
import type { AppEnv } from "./config/env.js";
import { corsAllowsCredentials, parseCorsOrigins } from "./config/env.js";
import { createDb, type Database } from "./db/client.js";
import { registerAuthPlugin } from "./plugins/auth.js";
import { registerErrorHandler } from "./plugins/error-handler.js";
import { registerSecurityHeaders } from "./plugins/security-headers.js";
import { registerAuthRoutes } from "./routes/auth.js";
import { registerCareRoutes } from "./routes/care.js";
import { registerCattleRoutes } from "./routes/cattle.js";
import { registerFarmActivityRoutes } from "./routes/farm-activity.js";
import { registerCustomerRoutes } from "./routes/customers.js";
import { registerExpenseRoutes } from "./routes/expenses.js";
import { registerInventoryRoutes } from "./routes/inventory.js";
import { registerFinanceRoutes } from "./routes/finance.js";
import { registerReportsRoutes } from "./routes/reports.js";
import { registerHealthRoutes } from "./routes/health.js";
import { registerMeRoutes } from "./routes/me.js";
import { registerMilkSaleRoutes } from "./routes/milk-sales.js";
import { registerPaymentRoutes } from "./routes/payments.js";
import { registerRestWriteRoutes } from "./routes/rest-writes.js";
import { registerSyncRoutes } from "./routes/sync.js";
import { registerTeamRoutes } from "./routes/team.js";
import { registerMonthClosingRoutes } from "./routes/month-closing.js";
import { registerWebStatic } from "./plugins/web-static.js";

export type AppContext = {
  app: ReturnType<typeof Fastify>;
  db: Database;
  client: ReturnType<typeof createDb>["client"];
  env: AppEnv;
};

export async function buildApp(env: AppEnv): Promise<AppContext> {
  const { db, client } = createDb(env);

  const app = Fastify({
    trustProxy: env.TRUST_PROXY,
    logger: {
      level: env.LOG_LEVEL,
      transport:
        env.NODE_ENV === "development"
          ? { target: "pino-pretty", options: { colorize: true } }
          : undefined,
      redact: {
        paths: [
          "req.headers.authorization",
          "body.password",
          "body.currentPassword",
          "body.newPassword",
          "body.refreshToken",
          "body.token",
          "body.invitationToken",
        ],
        censor: "[Redacted]",
      },
    },
    genReqId: () => crypto.randomUUID(),
  });

  // Production: explicit allow-list only (wildcard refused at env load).
  // Development/test: reflect request origin so local web tooling works.
  const corsOrigin =
    env.NODE_ENV === "production"
      ? parseCorsOrigins(env.CORS_ORIGINS)
      : true;
  const allowCredentials =
    env.NODE_ENV === "production"
      ? corsAllowsCredentials(corsOrigin)
      : true;
  await app.register(cors, {
    origin: corsOrigin,
    credentials: allowCredentials,
    // Never combine credentials:true with origin:* — production boot blocks *.
  });

  await app.register(rateLimit, {
    global: true,
    max: env.GLOBAL_RATE_LIMIT_MAX,
    timeWindow: env.GLOBAL_RATE_LIMIT_WINDOW,
  });

  app.decorate("env", env);

  await registerSecurityHeaders(app, env);
  await registerErrorHandler(app);
  await registerAuthPlugin(app, db, env);
  await registerHealthRoutes(app, db);
  await registerAuthRoutes(app);
  await registerMeRoutes(app, db);
  await registerSyncRoutes(app, db);
  await registerCustomerRoutes(app, db);
  await registerMilkSaleRoutes(app, db);
  await registerPaymentRoutes(app, db);
  await registerExpenseRoutes(app, db);
  await registerInventoryRoutes(app, db);
  await registerFinanceRoutes(app, db);
  await registerCattleRoutes(app, db);
  await registerCareRoutes(app, db);
  await registerFarmActivityRoutes(app, db);
  await registerReportsRoutes(app, db);
  await registerTeamRoutes(app, db, env);
  await registerMonthClosingRoutes(app, db, env);
  // REST write façades after read routes (same path prefixes; method-distinct).
  await registerRestWriteRoutes(app, db);

  const servingWeb = await registerWebStatic(
    app,
    env.WEB_STATIC_ROOT.trim() || undefined,
  );
  if (!servingWeb) {
    app.get("/", async () => ({
      name: "DairyFarm API",
      phase: 13,
      version: "0.14.0",
      docs: "See backend/openapi/openapi.yaml and docs/DEPLOYMENT_GUIDE.md.",
    }));
  }

  return { app, db, client, env };
}
