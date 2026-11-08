import { and, asc, eq, gte, isNull, lt, lte, sql } from "drizzle-orm";
import type { Database } from "../db/client.js";
import {
  customerPayments,
  customers,
  farms,
  milkSales,
} from "../db/schema/index.js";
import { badRequest, notFound } from "../lib/http-error.js";
import { farmLocalDate, monthRange } from "../lib/farm-dates.js";
import { d, money2, subtractMoney, volume3 } from "../lib/money.js";
import { requireActiveMembership } from "./membership-guard.js";
import {
  assertCanExportReports,
  assertCanViewCustomers,
  assertCanViewMilkSales,
} from "./permissions.js";

export type StatementLine =
  | {
      kind: "SALE";
      date: string;
      description: string;
      litres: string;
      rate: string;
      billed: string;
      collected: string;
      voided: boolean;
    }
  | {
      kind: "PAYMENT";
      date: string;
      description: string;
      litres: string;
      rate: string;
      billed: string;
      collected: string;
      voided: boolean;
    };

export type CustomerStatement = {
  farm: {
    id: string;
    name: string;
    address: string | null;
    timezone: string;
    currencyCode: string;
  };
  customer: {
    id: string;
    name: string;
    phone: string | null;
    address: string | null;
  };
  period: { fromDate: string; toDate: string };
  openingBalance: string;
  closingBalance: string;
  totalLitresSupplied: string;
  totalBilled: string;
  totalCollected: string;
  outstandingBalance: string;
  /** closing = opening + billed − collected (must reconcile). */
  reconciliationCheck: string;
  lines: StatementLine[];
  note: string;
};

export class StatementService {
  constructor(private readonly db: Database) {}

  async buildCustomerStatement(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    customerId: string;
    yearMonth?: string;
    fromDate?: string;
    toDate?: string;
  }): Promise<CustomerStatement> {
    const membership = await requireActiveMembership(this.db, params);
    assertCanExportReports(membership);
    assertCanViewCustomers(membership);
    assertCanViewMilkSales(membership);

    const [farm] = await this.db
      .select()
      .from(farms)
      .where(eq(farms.id, membership.farmId))
      .limit(1);
    if (!farm || farm.deletedAt) throw notFound("Farm not found");

    let fromDate = params.fromDate;
    let toDate = params.toDate;
    if (params.yearMonth) {
      const range = monthRange(params.yearMonth);
      fromDate = range.fromDate;
      toDate = range.toDate;
    }
    if (!fromDate || !toDate) {
      throw badRequest("Provide yearMonth or fromDate+toDate");
    }
    if (!/^\d{4}-\d{2}-\d{2}$/.test(fromDate) || !/^\d{4}-\d{2}-\d{2}$/.test(toDate)) {
      throw badRequest("Dates must be YYYY-MM-DD");
    }
    if (fromDate > toDate) throw badRequest("fromDate must be <= toDate");

    const [customer] = await this.db
      .select()
      .from(customers)
      .where(
        and(
          eq(customers.id, params.customerId),
          eq(customers.farmId, membership.farmId),
          isNull(customers.deletedAt),
        ),
      )
      .limit(1);
    if (!customer) throw notFound("Customer not found");

    const openingBilled = await this.sumSalesBefore(
      membership.farmId,
      params.customerId,
      fromDate,
    );
    const openingPaid = await this.sumPaymentsBefore(
      membership.farmId,
      params.customerId,
      fromDate,
    );
    const openingBalance = subtractMoney(openingBilled, openingPaid);

    const sales = await this.db
      .select()
      .from(milkSales)
      .where(
        and(
          eq(milkSales.farmId, membership.farmId),
          eq(milkSales.customerId, params.customerId),
          isNull(milkSales.deletedAt),
          gte(milkSales.saleDate, fromDate),
          lte(milkSales.saleDate, toDate),
        ),
      )
      .orderBy(asc(milkSales.saleDate), asc(milkSales.createdAt));

    const payments = await this.db
      .select()
      .from(customerPayments)
      .where(
        and(
          eq(customerPayments.farmId, membership.farmId),
          eq(customerPayments.customerId, params.customerId),
          isNull(customerPayments.deletedAt),
          gte(customerPayments.paidOn, fromDate),
          lte(customerPayments.paidOn, toDate),
        ),
      )
      .orderBy(asc(customerPayments.paidOn), asc(customerPayments.createdAt));

    const lines: StatementLine[] = [];
    let periodBilled = d(0);
    let periodCollected = d(0);
    let periodLitres = d(0);

    for (const s of sales) {
      const voided = Boolean(s.voidedAt);
      if (!voided) {
        periodBilled = periodBilled.plus(d(s.amount));
        periodLitres = periodLitres.plus(d(s.litres));
      }
      lines.push({
        kind: "SALE",
        date: s.saleDate,
        description: voided
          ? `Milk sale (VOIDED) ${s.saleType}`
          : `Milk sale ${s.saleType}`,
        litres: volume3(s.litres),
        rate: money2(s.rate),
        billed: voided ? "0.00" : money2(s.amount),
        collected: "0.00",
        voided,
      });
    }

    for (const p of payments) {
      const voided = Boolean(p.voidedAt);
      if (!voided) {
        periodCollected = periodCollected.plus(d(p.amount));
      }
      lines.push({
        kind: "PAYMENT",
        date: p.paidOn,
        description: voided
          ? `Payment (VOIDED) ${p.method}`
          : `Payment ${p.method}`,
        litres: "0.000",
        rate: "0.00",
        billed: "0.00",
        collected: voided ? "0.00" : money2(p.amount),
        voided,
      });
    }

    lines.sort((a, b) => {
      if (a.date !== b.date) return a.date < b.date ? -1 : 1;
      if (a.kind === b.kind) return 0;
      return a.kind === "SALE" ? -1 : 1;
    });

    const closingBalance = money2(
      d(openingBalance).plus(periodBilled).minus(periodCollected),
    );
    const totalBilled = money2(periodBilled);
    const totalCollected = money2(periodCollected);
    const check = money2(
      d(openingBalance).plus(d(totalBilled)).minus(d(totalCollected)),
    );

    return {
      farm: {
        id: farm.id,
        name: farm.name,
        address: farm.address,
        timezone: farm.timezone,
        currencyCode: farm.currencyCode,
      },
      customer: {
        id: customer.id,
        name: customer.name,
        phone: customer.phone,
        address: customer.address,
      },
      period: { fromDate, toDate },
      openingBalance: money2(openingBalance),
      closingBalance,
      totalLitresSupplied: volume3(periodLitres),
      totalBilled,
      totalCollected,
      outstandingBalance: closingBalance,
      reconciliationCheck: check,
      lines,
      note:
        "Payments collected are cash inflows — distinct from revenue billed (sales). Generated " +
        farmLocalDate(farm.timezone),
    };
  }

  private async sumSalesBefore(
    farmId: string,
    customerId: string,
    beforeDate: string,
  ): Promise<string> {
    const [row] = await this.db
      .select({
        total: sql<string>`coalesce(sum(${milkSales.amount}), 0)`,
      })
      .from(milkSales)
      .where(
        and(
          eq(milkSales.farmId, farmId),
          eq(milkSales.customerId, customerId),
          isNull(milkSales.voidedAt),
          isNull(milkSales.deletedAt),
          lt(milkSales.saleDate, beforeDate),
        ),
      );
    return money2(row?.total ?? "0");
  }

  private async sumPaymentsBefore(
    farmId: string,
    customerId: string,
    beforeDate: string,
  ): Promise<string> {
    const [row] = await this.db
      .select({
        total: sql<string>`coalesce(sum(${customerPayments.amount}), 0)`,
      })
      .from(customerPayments)
      .where(
        and(
          eq(customerPayments.farmId, farmId),
          eq(customerPayments.customerId, customerId),
          isNull(customerPayments.voidedAt),
          isNull(customerPayments.deletedAt),
          lt(customerPayments.paidOn, beforeDate),
        ),
      );
    return money2(row?.total ?? "0");
  }
}
