import { loadAppEnv } from "./config/env.js";
import { buildApp } from "./app.js";

async function main() {
  const env = loadAppEnv();
  const { app, client } = await buildApp(env);

  const shutdown = async (signal: string) => {
    app.log.info({ signal }, "Shutting down");
    try {
      await app.close();
      await client.end({ timeout: 5 });
    } finally {
      process.exit(0);
    }
  };

  process.on("SIGINT", () => void shutdown("SIGINT"));
  process.on("SIGTERM", () => void shutdown("SIGTERM"));

  await app.listen({ host: env.HOST, port: env.PORT });
  app.log.info(
    {
      host: env.HOST,
      port: env.PORT,
      nodeEnv: env.NODE_ENV,
      phase: 12,
    },
    "DairyFarm API listening",
  );
}

main().catch((error: unknown) => {
  console.error(error);
  process.exit(1);
});
