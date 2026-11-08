import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { AppContext } from "../src/app.js";
import { farmMemberships } from "../src/db/schema/index.js";
import { defaultEmployeePermissions } from "../src/db/schema/memberships.js";
import { eq } from "drizzle-orm";
import { sanitizeSpreadsheetCell } from "../src/lib/spreadsheet-safe.js";
import { createTestApp, uniqueSuffix } from "./helpers.js";

type Session = {
  accessToken: string;
  farm: { id: string };
  membership: { id: string };
};

async function registerOwner(ctx: AppContext, label: string): Promise<Session> {
  const suffix = uniqueSuffix();
  const response = await ctx.app.inject({
    method: "POST",
    url: "/v1/auth/register-farm",
    payload: {
      farmName: `${label} ${suffix}`,
      ownerFullName: `${label} Owner`,
      email: `${label}_${suffix}@example.com`,
      password: "SecurePass1",
    },
  });
  expect(response.statusCode).toBe(201);
  return response.json() as Session;
}

async function push(ctx: AppContext, token: string, operations: unknown[]) {
  return ctx.app.inject({
    method: "POST",
    url: "/v1/sync/push",
    headers: { authorization: `Bearer ${token}` },
    payload: { operations },
  });
}

describe("Phase 8 reports / statements / invoices", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp();
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  it("sanitizes spreadsheet formula injection", () => {
    expect(sanitizeSpreadsheetCell("=CMD()")).toBe("'=CMD()");
    expect(sanitizeSpreadsheetCell("+1+1")).toBe("'+1+1");
    expect(sanitizeSpreadsheetCell("-1")).toBe("'-1");
    expect(sanitizeSpreadsheetCell("@SUM(A1)")).toBe("'@SUM(A1)");
    expect(sanitizeSpreadsheetCell("Normal")).toBe("Normal");
    expect(sanitizeSpreadsheetCell(12.5)).toBe(12.5);
  });

  it("reconciles customer statement opening/closing with partial payments and voids", async () => {
    const session = await registerOwner(ctx, "p8_stmt");
    const customerId = crypto.randomUUID();
    const sale1 = crypto.randomUUID();
    const sale2 = crypto.randomUUID();
    const pay1 = crypto.randomUUID();
    const voidSale = crypto.randomUUID();

    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "customer",
        op: "upsert",
        entityId: customerId,
        expectedVersion: 0,
        payload: { name: "Ali Dairy", phone: "0300", status: "ACTIVE" },
      },
    ]);

    // Prior period sale → opening balance
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "upsert",
        entityId: sale1,
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate: "2026-09-15",
          litres: "10",
          rate: "100",
          saleType: "CREDIT",
        },
      },
    ]);
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "customer_payment",
        op: "upsert",
        entityId: pay1,
        expectedVersion: 0,
        payload: {
          customerId,
          paidOn: "2026-09-20",
          amount: "400.00",
          method: "CASH",
        },
      },
    ]);

    // Period sales + void
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "upsert",
        entityId: sale2,
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate: "2026-10-05",
          litres: "20",
          rate: "100",
          saleType: "CREDIT",
        },
      },
    ]);
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "upsert",
        entityId: voidSale,
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate: "2026-10-06",
          litres: "5",
          rate: "100",
          saleType: "CREDIT",
        },
      },
    ]);
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "delete",
        entityId: voidSale,
        expectedVersion: 1,
        payload: {},
      },
    ]);

    const stmt = await ctx.app.inject({
      method: "GET",
      url: `/v1/reports/statement?customerId=${customerId}&yearMonth=2026-10`,
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(stmt.statusCode).toBe(200);
    const body = stmt.json() as {
      openingBalance: string;
      closingBalance: string;
      totalBilled: string;
      totalCollected: string;
      reconciliationCheck: string;
      totalLitresSupplied: string;
    };
    // Opening: 1000 billed − 400 paid = 600
    expect(body.openingBalance).toBe("600.00");
    expect(body.totalBilled).toBe("2000.00");
    expect(body.totalCollected).toBe("0.00");
    expect(body.totalLitresSupplied).toBe("20.000");
    expect(body.closingBalance).toBe("2600.00");
    expect(body.reconciliationCheck).toBe(body.closingBalance);
  });

  it("assigns unique invoice numbers and returns valid PDF/XLSX", async () => {
    const session = await registerOwner(ctx, "p8_inv");
    const customerId = crypto.randomUUID();
    const saleId = crypto.randomUUID();
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "customer",
        op: "upsert",
        entityId: customerId,
        expectedVersion: 0,
        payload: { name: "Buyer", status: "ACTIVE" },
      },
    ]);
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "upsert",
        entityId: saleId,
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate: "2026-10-10",
          litres: "12.5",
          rate: "180",
          saleType: "CREDIT",
        },
      },
    ]);

    const inv1 = await ctx.app.inject({
      method: "POST",
      url: "/v1/reports/invoices",
      headers: { authorization: `Bearer ${session.accessToken}` },
      payload: { milkSaleId: saleId },
    });
    expect(inv1.statusCode).toBe(200);
    const invoice = inv1.json().invoice as {
      id: string;
      invoiceNumber: string;
      totalAmount: string;
    };
    expect(invoice.invoiceNumber).toMatch(/^INV-\d{6}-\d{4}$/);
    expect(invoice.totalAmount).toBe("2250.00");

    const inv2 = await ctx.app.inject({
      method: "POST",
      url: "/v1/reports/invoices",
      headers: { authorization: `Bearer ${session.accessToken}` },
      payload: { milkSaleId: saleId },
    });
    expect(inv2.json().invoice.invoiceNumber).toBe(invoice.invoiceNumber);

    const pdf = await ctx.app.inject({
      method: "GET",
      url: `/v1/reports/invoices/${invoice.id}/pdf`,
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(pdf.statusCode).toBe(200);
    expect(pdf.headers["content-type"]).toMatch(/pdf/);
    expect(pdf.rawPayload.length).toBeGreaterThan(100);
    expect(pdf.rawPayload.subarray(0, 4).toString()).toBe("%PDF");

    const xlsx = await ctx.app.inject({
      method: "GET",
      url: "/v1/reports/export.xlsx?reportType=milk_sales&yearMonth=2026-10",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(xlsx.statusCode).toBe(200);
    expect(xlsx.headers["content-type"]).toMatch(/spreadsheet|octet/);
    // ZIP/XLSX magic
    expect(xlsx.rawPayload[0]).toBe(0x50);
    expect(xlsx.rawPayload[1]).toBe(0x4b);
  });

  it("enforces reportsExport and farm isolation", async () => {
    const a = await registerOwner(ctx, "p8_iso_a");
    const b = await registerOwner(ctx, "p8_iso_b");

    await ctx.db
      .update(farmMemberships)
      .set({
        role: "EMPLOYEE",
        permissions: {
          ...defaultEmployeePermissions(),
          reportsExport: false,
        },
      })
      .where(eq(farmMemberships.id, a.membership.id));

    const denied = await ctx.app.inject({
      method: "GET",
      url: "/v1/reports/export.xlsx?reportType=expenses&yearMonth=2026-10",
      headers: { authorization: `Bearer ${a.accessToken}` },
    });
    expect(denied.statusCode).toBe(403);

    const ok = await ctx.app.inject({
      method: "GET",
      url: "/v1/reports/types",
      headers: { authorization: `Bearer ${b.accessToken}` },
    });
    expect(ok.statusCode).toBe(200);
  });
});
