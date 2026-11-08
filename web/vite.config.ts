import tailwindcss from "@tailwindcss/vite";
import react from "@vitejs/plugin-react";
import path from "node:path";
import { defineConfig } from "vitest/config";
import { VitePWA } from "vite-plugin-pwa";

export default defineConfig({
  plugins: [
    react(),
    tailwindcss(),
    VitePWA({
      registerType: "prompt",
      includeAssets: [
        "favicon.svg",
        "favicon-32.png",
        "icons/apple-touch-icon.png",
        "icons/icon-192.png",
        "icons/icon-512.png",
      ],
      manifest: {
        name: "DairyFarm",
        short_name: "DairyFarm",
        description: "Farm management for milk, cattle, inventory, and finance.",
        theme_color: "#1B4332",
        background_color: "#F7F4EF",
        display: "standalone",
        orientation: "portrait-primary",
        start_url: "/",
        scope: "/",
        lang: "en",
        categories: ["business", "productivity"],
        icons: [
          {
            src: "/icons/icon-192.png",
            sizes: "192x192",
            type: "image/png",
            purpose: "any",
          },
          {
            src: "/icons/icon-512.png",
            sizes: "512x512",
            type: "image/png",
            purpose: "any",
          },
          {
            src: "/icons/icon-512.png",
            sizes: "512x512",
            type: "image/png",
            purpose: "maskable",
          },
        ],
      },
      workbox: {
        // Versioned precache of app shell only.
        globPatterns: ["**/*.{js,css,html,svg,png,ico,woff2}"],
        navigateFallback: "/index.html",
        navigateFallbackDenylist: [/^\/v1\//, /^\/health/, /^\/live/, /^\/ready/],
        runtimeCaching: [
          {
            // Never cache authenticated API or health probes.
            urlPattern: ({ url }: { url: URL }) =>
              url.pathname.startsWith("/v1/") ||
              url.pathname === "/health" ||
              url.pathname === "/live" ||
              url.pathname === "/ready",
            handler: "NetworkOnly",
          },
          {
            // Same-origin static assets only — never JSON API bodies.
            urlPattern: ({ request, sameOrigin }: { request: Request; sameOrigin?: boolean }) =>
              Boolean(sameOrigin) &&
              (request.destination === "image" ||
                request.destination === "font" ||
                request.destination === "style" ||
                request.destination === "script"),
            handler: "CacheFirst",
            options: {
              cacheName: "df-static-v1",
              expiration: {
                maxEntries: 80,
                maxAgeSeconds: 60 * 60 * 24 * 30,
              },
            },
          },
        ],
      },
      devOptions: {
        enabled: false,
      },
    }),
  ],
  resolve: {
    alias: {
      "@": path.resolve(import.meta.dirname, "./src"),
    },
  },
  server: {
    host: "127.0.0.1",
    port: 5173,
    proxy: {
      "/v1": {
        target: "http://127.0.0.1:3010",
        changeOrigin: true,
      },
      "/health": {
        target: "http://127.0.0.1:3010",
        changeOrigin: true,
      },
      "/live": {
        target: "http://127.0.0.1:3010",
        changeOrigin: true,
      },
      "/ready": {
        target: "http://127.0.0.1:3010",
        changeOrigin: true,
      },
    },
  },
  preview: {
    host: "127.0.0.1",
    port: 4173,
    proxy: {
      "/v1": {
        target: "http://127.0.0.1:3010",
        changeOrigin: true,
      },
      "/health": {
        target: "http://127.0.0.1:3010",
        changeOrigin: true,
      },
    },
  },
  test: {
    environment: "jsdom",
    setupFiles: ["./src/test/setup.ts"],
    globals: true,
    include: ["src/**/*.{test,spec}.{ts,tsx}"],
    exclude: ["e2e/**", "node_modules/**", "dist/**"],
  },
});
