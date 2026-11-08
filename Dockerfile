# DairyFarm V2 — free-tier staging image (Render Free).
# Builds web/dist + backend; serves both from one HTTPS origin.

FROM node:20-bookworm AS web-build
WORKDIR /src/web
COPY web/package.json web/package-lock.json ./
RUN npm ci
COPY web/ ./
RUN npm run build

FROM node:20-bookworm AS api-build
WORKDIR /src/backend
COPY backend/package.json backend/package-lock.json ./
RUN npm ci
COPY backend/ ./
RUN npm run build

FROM node:20-bookworm-slim AS runtime
RUN apt-get update \
  && apt-get install -y --no-install-recommends ca-certificates \
  && rm -rf /var/lib/apt/lists/*
WORKDIR /app
ENV NODE_ENV=production \
    HOST=0.0.0.0 \
    WEB_STATIC_ROOT=/app/public \
    UPLOAD_ROOT=/app/uploads
COPY backend/package.json backend/package-lock.json ./
RUN npm ci --omit=dev
COPY --from=api-build /src/backend/dist ./dist
COPY --from=api-build /src/backend/drizzle ./drizzle
COPY --from=web-build /src/web/dist ./public
RUN mkdir -p /app/uploads && chown -R node:node /app
USER node
EXPOSE 3010
CMD ["node", "dist/index.js"]
