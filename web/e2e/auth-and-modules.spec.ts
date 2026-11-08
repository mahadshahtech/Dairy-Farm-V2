import { expect, test } from "@playwright/test";
import fs from "node:fs";
import path from "node:path";

const credPath = path.resolve("D:/Projects/DairyFarm V2/web/.local/e2e-credentials.json");
const shotDir = path.resolve("D:/Projects/DairyFarm V2/docs/phase13c-screenshots");

function loadCreds() {
  const raw = JSON.parse(fs.readFileSync(credPath, "utf8")) as {
    email: string;
    password: string;
  };
  return raw;
}

test.beforeAll(() => {
  fs.mkdirSync(shotDir, { recursive: true });
});

test("login, dashboard, cattle create persist via real API", async ({ page }) => {
  const { email, password } = loadCreds();

  await page.goto("/login");
  await expect(page.getByText("DairyFarm")).toBeVisible();
  await page.screenshot({ path: path.join(shotDir, "login-desktop-1366.png"), fullPage: true });

  await page.setViewportSize({ width: 360, height: 740 });
  await page.screenshot({ path: path.join(shotDir, "login-mobile-360.png"), fullPage: true });

  await page.setViewportSize({ width: 1366, height: 900 });
  await page.getByLabel("Email or phone").fill(email);
  await page.getByLabel("Password").fill(password);
  await page.getByRole("button", { name: "Sign in" }).click();

  await expect(page.getByRole("heading", { name: "Dashboard" })).toBeVisible({
    timeout: 20_000,
  });
  await expect(page.getByText("Billed revenue")).toBeVisible();

  // Cookies present; no localStorage auth tokens.
  const storage = await page.evaluate(() => ({
    access: localStorage.getItem("accessToken"),
    refresh: localStorage.getItem("refreshToken"),
    csrf: localStorage.getItem("df_csrf"),
    cookies: document.cookie,
  }));
  expect(storage.access).toBeNull();
  expect(storage.refresh).toBeNull();
  expect(storage.csrf).toBeNull();
  expect(storage.cookies).toContain("df_csrf=");

  await page.screenshot({ path: path.join(shotDir, "dashboard-desktop-1366.png"), fullPage: true });

  await page.setViewportSize({ width: 390, height: 844 });
  await page.screenshot({ path: path.join(shotDir, "dashboard-mobile-390.png"), fullPage: true });

  await page.setViewportSize({ width: 768, height: 1024 });
  await page.screenshot({ path: path.join(shotDir, "dashboard-tablet-768.png"), fullPage: true });

  await page.setViewportSize({ width: 1920, height: 1080 });
  await page.screenshot({ path: path.join(shotDir, "dashboard-desktop-1920.png"), fullPage: true });

  // Cattle create
  await page.setViewportSize({ width: 1366, height: 900 });
  await page.getByRole("link", { name: /Cattle/i }).first().click();
  await expect(page.getByRole("heading", { name: "Cattle" })).toBeVisible();

  const tag = `W13C-${Date.now().toString().slice(-6)}`;
  await page.getByRole("button", { name: "Add cattle" }).first().click();
  await page.getByLabel("Tag").fill(tag);
  await page.getByLabel("Name").fill("Web Phase13C Cow");
  await page.getByRole("button", { name: "Save" }).click();
  await expect(page.getByText(tag)).toBeVisible({ timeout: 15_000 });
  await page.screenshot({ path: path.join(shotDir, "cattle-desktop-1366.png"), fullPage: true });

  // Milk / inventory / finance smoke navigation
  for (const [route, heading] of [
    ["/milk", "Milk hub"],
    ["/inventory", "Inventory"],
    ["/expenses", "Expenses"],
    ["/finance", "Finance"],
    ["/activity", "Farm activity"],
    ["/care", "Care"],
    ["/reports", "Reports"],
    ["/team", "Team"],
    ["/settings", "Farm settings"],
    ["/month-closing", "Month closing"],
  ] as const) {
    await page.goto(route);
    await expect(page.getByRole("heading").first()).toContainText(heading, {
      timeout: 15_000,
    });
  }

  await page.goto("/milk");
  await page.screenshot({ path: path.join(shotDir, "milk-desktop-1366.png"), fullPage: true });
  await page.goto("/finance");
  await page.screenshot({ path: path.join(shotDir, "finance-desktop-1366.png"), fullPage: true });

  // Responsive overflow checks at required widths
  for (const width of [360, 390, 768, 1366, 1920]) {
    await page.setViewportSize({ width, height: 900 });
    await page.goto("/");
    await expect(page.getByRole("heading", { name: "Dashboard" })).toBeVisible();
    const overflow = await page.evaluate(() => {
      const doc = document.documentElement;
      return doc.scrollWidth > doc.clientWidth + 1;
    });
    expect(overflow, `horizontal overflow at ${width}px`).toBe(false);
  }
});
