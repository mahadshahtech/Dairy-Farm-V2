import { and, eq } from "drizzle-orm";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { AppContext } from "../src/app.js";
import {
  customerPayments,
  farmMemberships,
  milkSales,
} from "../src/db/schema/index.js";
import { defaultEmployeePermissions } from "../src/db/schema/memberships.js";
import { createTestApp, uniqueSuffix } from "./helpers.js";

type Session = {
  accessToken: string;
  user: { id: string };
  farm: { id: string };
  membership: { id: string; role: string };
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

async function push(
  ctx: AppContext,
  token: string,
  operations: unknown[],
) {
  return ctx.app.inject({
    method: "POST",
    url: "/v1/sync/push",
    headers: { authorization: `Bearer ${token}` },
    payload: { operations },
  });
}

describe("Phase 3 customers / sales / payments", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp();
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  it("creates customer, sale, payment with correct amount and outstanding", async () => {
    const session = await registerOwner(ctx, "p3_ledger");
    const customerId = crypto.randomUUID();
    const saleId = crypto.randomUUID();
    const paymentId = crypto.randomUUID();

    const cust = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "customer",
        op: "upsert",
        entityId: customerId,
        expectedVersion: 0,
        payload: {
          name: "Ahmed Dairy",
          phone: "03001234567",
          status: "ACTIVE",
          defaultMilkRate: "180.00",
        },
      },
    ]);
    expect(cust.statusCode).toBe(200);
    expect(cust.json().results[0].status).toBe("applied");

    const sale = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "upsert",
        entityId: saleId,
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate: "2026-10-20",
          litres: "10.000",
          rate: "180.00",
          saleType: "CREDIT",
        },
      },
    ]);
    expect(sale.statusCode).toBe(200);
    expect(sale.json().results[0].status).toBe("applied");
    expect(sale.json().results[0].record.amount).toBe("1800.00");

    const pay = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "customer_payment",
        op: "upsert",
        entityId: paymentId,
        expectedVersion: 0,
        payload: {
          customerId,
          paidOn: "2026-10-21",
          amount: "500.00",
          method: "CASH",
        },
      },
    ]);
    expect(pay.statusCode).toBe(200);
    expect(pay.json().results[0].status).toBe("applied");

    const detail = await ctx.app.inject({
      method: "GET",
      url: `/v1/customers/${customerId}`,
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(detail.statusCode).toBe(200);
    const body = detail.json() as {
      ledger: {
        totalBilled: string;
        totalPaid: string;
        outstanding: string;
        totalLitres: string;
      };
      effectiveMilkRate: string;
    };
    expect(body.ledger.totalBilled).toBe("1800.00");
    expect(body.ledger.totalPaid).toBe("500.00");
    expect(body.ledger.outstanding).toBe("1300.00");
    expect(body.ledger.totalLitres).toBe("10.000");
    expect(body.effectiveMilkRate).toBe("180.00");
  });

  it("rejects sales for inactive customers and over-allocation", async () => {
    const session = await registerOwner(ctx, "p3_rules");
    const customerId = crypto.randomUUID();

    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "customer",
        op: "upsert",
        entityId: customerId,
        expectedVersion: 0,
        payload: { name: "Inactive Co", status: "INACTIVE" },
      },
    ]);

    const sale = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate: "2026-10-20",
          litres: "1",
          rate: "100",
          saleType: "CREDIT",
        },
      },
    ]);
    expect(sale.json().results[0].status).toBe("rejected");
    expect(sale.json().results[0].code).toBe("inactive_customer");

    // Reactivate, bill 100, try pay 150
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "customer",
        op: "upsert",
        entityId: customerId,
        expectedVersion: 1,
        payload: { name: "Inactive Co", status: "ACTIVE" },
      },
    ]);
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate: "2026-10-20",
          litres: "1",
          rate: "100",
          saleType: "CREDIT",
        },
      },
    ]);
    const over = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "customer_payment",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          customerId,
          paidOn: "2026-10-20",
          amount: "150.00",
          method: "CASH",
        },
      },
    ]);
    expect(over.json().results[0].status).toBe("rejected");
    expect(over.json().results[0].code).toBe("over_allocation");
  });

  it("enforces farm isolation and paymentsEdit permission", async () => {
    const a = await registerOwner(ctx, "p3_iso_a");
    const b = await registerOwner(ctx, "p3_iso_b");
    const customerId = crypto.randomUUID();

    await push(ctx, a.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "customer",
        op: "upsert",
        entityId: customerId,
        expectedVersion: 0,
        payload: { name: "Farm A Cust", status: "ACTIVE" },
      },
    ]);

    const leak = await ctx.app.inject({
      method: "GET",
      url: `/v1/customers/${customerId}`,
      headers: { authorization: `Bearer ${b.accessToken}` },
    });
    expect(leak.statusCode).toBe(404);

    // Strip paymentsEdit from owner-equivalent employee simulation
    await ctx.db
      .update(farmMemberships)
      .set({
        role: "EMPLOYEE",
        permissions: {
          ...defaultEmployeePermissions(),
          customersEdit: true,
          milkSalesEdit: true,
          paymentsEdit: false,
        },
      })
      .where(eq(farmMemberships.id, a.membership.id));

    const saleId = crypto.randomUUID();
    const cashPaymentId = crypto.randomUUID();
    const cashSale = await push(ctx, a.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "upsert",
        entityId: saleId,
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate: "2026-10-22",
          litres: "2",
          rate: "150",
          saleType: "CASH",
          cashPaymentId,
        },
      },
    ]);
    expect(cashSale.json().results[0].status).toBe("applied");

    const [payRow] = await ctx.db
      .select()
      .from(customerPayments)
      .where(
        and(
          eq(customerPayments.id, cashPaymentId),
          eq(customerPayments.farmId, a.farm.id),
        ),
      );
    expect(payRow?.amount).toBe("300.00");

    const standalonePay = await push(ctx, a.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "customer_payment",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          customerId,
          paidOn: "2026-10-22",
          amount: "1.00",
          method: "CASH",
        },
      },
    ]);
    expect(standalonePay.json().results[0].status).toBe("rejected");
    expect(standalonePay.json().results[0].code).toBe("forbidden");
  });

  it("idempotent sale push and version conflict on concurrent edit", async () => {
    const session = await registerOwner(ctx, "p3_idem");
    const customerId = crypto.randomUUID();
    const saleId = crypto.randomUUID();
    const opId = crypto.randomUUID();

    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "customer",
        op: "upsert",
        entityId: customerId,
        expectedVersion: 0,
        payload: { name: "Idem Cust", status: "ACTIVE" },
      },
    ]);

    const first = await push(ctx, session.accessToken, [
      {
        operationId: opId,
        entityType: "milk_sale",
        op: "upsert",
        entityId: saleId,
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate: "2026-10-01",
          litres: "5",
          rate: "100",
          saleType: "CREDIT",
        },
      },
    ]);
    expect(first.json().results[0].status).toBe("applied");

    const dup = await push(ctx, session.accessToken, [
      {
        operationId: opId,
        entityType: "milk_sale",
        op: "upsert",
        entityId: saleId,
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate: "2026-10-01",
          litres: "5",
          rate: "100",
          saleType: "CREDIT",
        },
      },
    ]);
    expect(dup.json().results[0].status).toBe("duplicate");

    const conflict = await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "upsert",
        entityId: saleId,
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate: "2026-10-01",
          litres: "6",
          rate: "100",
          saleType: "CREDIT",
        },
      },
    ]);
    expect(conflict.json().results[0].status).toBe("conflict");
    expect(conflict.json().results[0].code).toBe("version_conflict");

    const rows = await ctx.db
      .select()
      .from(milkSales)
      .where(eq(milkSales.id, saleId));
    expect(rows).toHaveLength(1);
    expect(rows[0]?.amount).toBe("500.00");
  });

  it("lists monthly sales totals", async () => {
    const session = await registerOwner(ctx, "p3_month");
    const customerId = crypto.randomUUID();
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "customer",
        op: "upsert",
        entityId: customerId,
        expectedVersion: 0,
        payload: { name: "Month Cust", status: "ACTIVE" },
      },
    ]);
    await push(ctx, session.accessToken, [
      {
        operationId: crypto.randomUUID(),
        entityType: "milk_sale",
        op: "upsert",
        entityId: crypto.randomUUID(),
        expectedVersion: 0,
        payload: {
          customerId,
          saleDate: "2026-10-05",
          litres: "3.5",
          rate: "200",
          saleType: "CREDIT",
        },
      },
    ]);

    const month = await ctx.app.inject({
      method: "GET",
      url: "/v1/milk-sales/monthly/2026-10",
      headers: { authorization: `Bearer ${session.accessToken}` },
    });
    expect(month.statusCode).toBe(200);
    const body = month.json() as {
      totals: { totalLitres: string; totalBilled: string };
    };
    expect(body.totals.totalLitres).toBe("3.500");
    expect(body.totals.totalBilled).toBe("700.00");
  });
});
