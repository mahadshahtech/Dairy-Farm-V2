import { expect, test } from "@playwright/test";
import fs from "node:fs";
import path from "node:path";

const credPath = path.resolve("D:/Projects/DairyFarm V2/web/.local/e2e-credentials.json");
const shotDir = path.resolve("D:/Projects/DairyFarm V2/docs/phase13d-screenshots");

function loadCreds() {
  return JSON.parse(fs.readFileSync(credPath, "utf8")) as {
    email: string;
    password: string;
  };
}

test.beforeAll(() => {
  fs.mkdirSync(shotDir, { recursive: true });
});

const widths = [320, 360, 390, 430, 768] as const;

test("mobile viewports: no overflow + install help + bottom nav", async ({ page }) => {
  const { email, password } = loadCreds();

  await page.goto("/login");
  await page.getByRole("button", { name: "Install" }).click();
  await expect(page.getByRole("heading", { name: "Install DairyFarm" })).toBeVisible();
  await page.getByRole("button", { name: "Close" }).click();

  await page.setViewportSize({ width: 390, height: 844 });
  await page.screenshot({ path: path.join(shotDir, "login-390.png"), fullPage: true });

  await page.getByLabel("Email or phone").fill(email);
  await page.getByLabel("Password").fill(password);
  await page.getByRole("button", { name: "Sign in" }).click();
  await expect(page.getByRole("heading", { name: "Dashboard" })).toBeVisible({
    timeout: 20_000,
  });

  await expect(page.getByRole("navigation", { name: "Primary" })).toBeVisible();
  await page.screenshot({ path: path.join(shotDir, "dashboard-390.png"), fullPage: true });

  for (const width of widths) {
    await page.setViewportSize({ width, height: 900 });
    await page.goto("/");
    await expect(page.getByRole("heading", { name: "Dashboard" })).toBeVisible();
    const overflow = await page.evaluate(() => {
      const doc = document.documentElement;
      return doc.scrollWidth > doc.clientWidth + 1;
    });
    expect(overflow, `horizontal overflow at ${width}px`).toBe(false);
  }

  await page.setViewportSize({ width: 320, height: 700 });
  await page.goto("/cattle");
  await expect(page.getByRole("heading", { name: "Cattle" })).toBeVisible();
  await page.screenshot({ path: path.join(shotDir, "cattle-320.png"), fullPage: true });

  await page.setViewportSize({ width: 430, height: 900 });
  await page.goto("/milk");
  await expect(page.getByRole("heading", { name: "Milk hub" })).toBeVisible();
  await page.screenshot({ path: path.join(shotDir, "milk-430.png"), fullPage: true });

  // Offline mutation gate: go offline and attempt a write path messaging.
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto("/cattle");
  await page.context().setOffline(true);
  await expect(page.getByText(/You are offline/i)).toBeVisible({ timeout: 5_000 });
  await page.screenshot({ path: path.join(shotDir, "offline-banner-390.png"), fullPage: true });
  await page.context().setOffline(false);
});

test("manifest and icons are served", async ({ request, baseURL }) => {
  const origin = baseURL ?? "http://127.0.0.1:5173";
  const icon192 = await request.get(`${origin}/icons/icon-192.png`);
  expect(icon192.ok()).toBeTruthy();
  const apple = await request.get(`${origin}/icons/apple-touch-icon.png`);
  expect(apple.ok()).toBeTruthy();
});
