/**
 * Creates an isolated DEMO farm with labeled sample data via the running API.
 * Does not modify other farms.
 *
 * Credentials:
 *   DEMO_OWNER_PASSWORD  (required) — strong password; never hardcoded
 *   DEMO_OWNER_EMAIL     (optional) — defaults to a unique @dairyfarm.demo address
 *   DEMO_CREDENTIALS_DIR (optional) — write login card here (default: D:\secure\dairyfarm-demo)
 *   DEMO_API_BASE        (optional) — default http://127.0.0.1:3010
 *
 * Usage (API must be up; ALLOW_PUBLIC_REGISTRATION=true only for this seed window):
 *   node backend/scripts/seed-client-demo-farm.mjs
 *
 * Never prints the password. Never writes credentials under the git repo.
 */
import crypto, { createHash, randomBytes } from "crypto";
import fs from "fs";
import path from "path";

/** Matches backend nameUuidFromBytes / Android UUID.nameUUIDFromBytes (MD5 v3). */
function nameUuidFromBytes(name) {
  const md5 = createHash("md5").update(name, "utf8").digest();
  md5[6] = (md5[6] & 0x0f) | 0x30;
  md5[8] = (md5[8] & 0x3f) | 0x80;
  const hex = md5.toString("hex");
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

function stableExpenseCategoryId(farmId, slug) {
  return nameUuidFromBytes(`dairyfarm.v2.expense_category.${farmId}.${slug}`);
}

const API = process.env.DEMO_API_BASE || "http://127.0.0.1:3010";
const today = new Date().toISOString().slice(0, 10);
const yesterday = new Date(Date.now() - 86400000).toISOString().slice(0, 10);
const nextDuePast = new Date(Date.now() - 5 * 86400000).toISOString().slice(0, 10);

const password = process.env.DEMO_OWNER_PASSWORD;
if (!password || password.length < 12) {
  console.error(
    "DEMO_OWNER_PASSWORD is required (min 12 chars). Generate offline and pass via env — do not hardcode.",
  );
  process.exit(1);
}
if (password === "DemoFarm2026!") {
  console.error(
    "Refusing previously published password DemoFarm2026!. Generate a new strong password.",
  );
  process.exit(1);
}

const email =
  process.env.DEMO_OWNER_EMAIL ||
  `demo.owner.${Date.now()}@dairyfarm.demo`;

const credentialsDir =
  process.env.DEMO_CREDENTIALS_DIR ||
  path.join("D:", "secure", "dairyfarm-demo");

async function api(method, urlPath, body, token) {
  const res = await fetch(`${API}${urlPath}`, {
    method,
    headers: {
      "content-type": "application/json",
      ...(token ? { authorization: `Bearer ${token}` } : {}),
      "x-device-id": "demo-seed-script",
      "x-device-label": "Phase12BDemoSeed",
    },
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  let json;
  try {
    json = JSON.parse(text);
  } catch {
    json = { raw: text };
  }
  if (!res.ok) {
    throw new Error(`${method} ${urlPath} → ${res.status} ${text.slice(0, 400)}`);
  }
  return json;
}

function op(entityType, entityId, payload) {
  return {
    operationId: crypto.randomUUID(),
    entityType,
    op: "upsert",
    entityId,
    expectedVersion: 0,
    payload,
  };
}

async function main() {
  const health = await fetch(`${API}/health`);
  if (!health.ok) throw new Error("API /health failed — start backend first");

  const session = await api("POST", "/v1/auth/register-farm", {
    farmName: "DEMO — Akora Sample Dairy",
    address: "DEMO DATA ONLY — not a live farm",
    farmType: "dairy",
    herdSizeEstimate: 5,
    currencyCode: "PKR",
    volumeUnit: "L",
    defaultMilkRate: "180.00",
    ownerFullName: "Demo Farm Owner",
    email,
    password,
  });

  const token = session.accessToken;
  const farmId = session.farm.id;
  const feedCat = stableExpenseCategoryId(farmId, "feed_fodder");
  const vetCat = stableExpenseCategoryId(farmId, "medication_veterinary");

  await api("GET", "/v1/expense-categories", null, token);

  const cow1 = crypto.randomUUID();
  const cow2 = crypto.randomUUID();
  const buffalo = crypto.randomUUID();
  const cust1 = crypto.randomUUID();
  const cust2 = crypto.randomUUID();
  const sale1 = crypto.randomUUID();
  const sale2 = crypto.randomUUID();
  const pay1 = crypto.randomUUID();
  const exp1 = crypto.randomUUID();
  const exp2 = crypto.randomUUID();
  const prod1 = crypto.randomUUID();
  const prod2 = crypto.randomUUID();
  const health1 = crypto.randomUUID();
  const breed1 = crypto.randomUUID();

  const operations = [
    op("cattle", cow1, {
      tag: "DEMO-C01",
      name: "Sample Sahiwal",
      animalType: "COW",
      breed: "Sahiwal",
      gender: "FEMALE",
      status: "ACTIVE",
      lactationStatus: "LACTATING",
      notes: "DEMO animal — sample only",
    }),
    op("cattle", cow2, {
      tag: "DEMO-C02",
      name: "Sample Holstein Cross",
      animalType: "COW",
      breed: "HF Cross",
      gender: "FEMALE",
      status: "ACTIVE",
      lactationStatus: "LACTATING",
      notes: "DEMO animal — sample only",
    }),
    op("cattle", buffalo, {
      tag: "DEMO-B01",
      name: "Sample Nili-Ravi",
      animalType: "BUFFALO",
      breed: "Nili-Ravi",
      gender: "FEMALE",
      status: "ACTIVE",
      lactationStatus: "LACTATING",
      notes: "DEMO animal — sample only",
    }),
    op("milk_production", prod1, {
      cattleId: cow1,
      productionDate: today,
      session: "MORNING",
      litres: "14.500",
      notes: "DEMO production",
    }),
    op("milk_production", prod2, {
      cattleId: buffalo,
      productionDate: today,
      session: "MORNING",
      litres: "9.250",
      notes: "DEMO production",
    }),
    op("customer", cust1, {
      name: "DEMO Buyer — Tea Shop",
      phone: "0300-0000001",
      status: "ACTIVE",
      defaultMilkRate: "180.00",
      notes: "DEMO customer",
    }),
    op("customer", cust2, {
      name: "DEMO Buyer — Household",
      phone: "0300-0000002",
      status: "ACTIVE",
      defaultMilkRate: "190.00",
      notes: "DEMO customer",
    }),
    op("milk_sale", sale1, {
      customerId: cust1,
      saleDate: today,
      litres: "20.000",
      rate: "180.00",
      saleType: "CREDIT",
      notes: "DEMO sale",
    }),
    op("milk_sale", sale2, {
      customerId: cust2,
      saleDate: yesterday,
      litres: "5.000",
      rate: "190.00",
      saleType: "CASH",
      notes: "DEMO cash sale",
    }),
    op("customer_payment", pay1, {
      customerId: cust1,
      amount: "1500.00",
      paidOn: today,
      method: "CASH",
      notes: "DEMO partial payment",
    }),
    op("expense", exp1, {
      categoryId: feedCat,
      expenseDate: yesterday,
      description: "DEMO — Green fodder purchase",
      quantity: "2",
      unit: "load",
      rate: "2500.00",
    }),
    op("expense", exp2, {
      categoryId: vetCat,
      expenseDate: today,
      description: "DEMO — Deworming medicine",
      quantity: "1",
      unit: "pack",
      rate: "800.00",
    }),
    op("health_event", health1, {
      cattleId: cow1,
      eventType: "VACCINATION",
      eventDate: yesterday,
      title: "DEMO — FMD sample shot",
      nextDueDate: nextDuePast,
      notes: "DEMO overdue next-due to populate alerts",
    }),
    op("breeding_event", breed1, {
      cattleId: cow2,
      eventType: "INSEMINATION",
      eventDate: yesterday,
      notes: "DEMO breeding record",
    }),
  ];

  const push = await api("POST", "/v1/sync/push", { operations }, token);
  const results = push.results || [];
  const failed = results.filter(
    (r) => r.status !== "applied" && r.status !== "duplicate",
  );
  if (failed.length) {
    console.error("Some ops failed:", JSON.stringify(failed, null, 2));
    process.exit(1);
  }

  fs.mkdirSync(credentialsDir, { recursive: true });
  const cardPath = path.join(credentialsDir, "DEMO_LOGIN.json");
  const mdPath = path.join(credentialsDir, "DEMO_LOGIN.md");
  const card = {
    createdAt: new Date().toISOString(),
    phase: "12B",
    apiBaseHint: "Set at tunnel time (HTTPS trycloudflare URL). Never commit.",
    farmName: session.farm.name || "DEMO — Akora Sample Dairy",
    farmId,
    ownerEmail: email,
    ownerPassword: password,
    note: "Isolated demo farm on dairyfarm_demo. Labels contain DEMO. Revoke by disabling user / stopping tunnel.",
    appliedOperations: results.length,
    revokeHint:
      "Stop cloudflared; set user status INACTIVE or change password; keep ALLOW_PUBLIC_REGISTRATION=false.",
  };
  fs.writeFileSync(cardPath, JSON.stringify(card, null, 2), { mode: 0o600 });
  fs.writeFileSync(
    mdPath,
    `# Client demo login (Phase 12B — keep OFF repository)\n\n` +
      `- **Farm:** ${card.farmName}\n` +
      `- **Farm ID:** \`${farmId}\`\n` +
      `- **Email:** \`${email}\`\n` +
      `- **Password:** (stored in DEMO_LOGIN.json next to this file)\n` +
      `- **API:** tunnel HTTPS URL (filled by operator at handoff)\n\n` +
      `All sample records are prefixed **DEMO**. Database: dairyfarm_demo only.\n`,
    { mode: 0o600 },
  );

  const marker = randomBytes(4).toString("hex");
  console.log("DEMO_FARM_SEEDED=ok");
  console.log("FARM_ID=" + farmId);
  console.log("EMAIL=" + email);
  console.log("CREDENTIALS_DIR=" + credentialsDir);
  console.log("CREDENTIALS_WRITTEN=yes");
  console.log("OPS=" + results.length);
  console.log("SEED_MARKER=" + marker);
  console.log("PASSWORD_PRINTED=no");
}

main().catch((e) => {
  console.error(e instanceof Error ? e.message : e);
  process.exit(1);
});
