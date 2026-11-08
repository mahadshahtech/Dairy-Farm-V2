import { and, eq, gte, isNull, lte, sql } from "drizzle-orm";
import type { Database } from "../db/client.js";
import {
  customerPayments,
  expenseCategories,
  expenses,
  farms,
  milkSales,
} from "../db/schema/index.js";
import { badRequest } from "../lib/http-error.js";
import {
  compareMoney,
  d,
  money2,
  subtractMoney,
  volume3,
} from "../lib/money.js";
import { requireActiveMembership } from "./membership-guard.js";
import {
  farmLocalDate,
  monthRange,
  shiftYearMonth,
  yearMonthOfDate,
} from "../lib/farm-dates.js";
import {
  costPerLitreProduced,
  sumLitresProduced,
} from "../lib/production-metrics.js";
import { FarmActivityService } from "./farm-activity-service.js";
import { closedYearMonthsForDates } from "./period-lock-service.js";
import { assertCanViewFinance } from "./permissions.js";

export type DateRange = { fromDate: string; toDate: string };

export { farmLocalDate, monthRange, shiftYearMonth };

function assertYmd(value: string, field: string) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) {
    throw badRequest(`${field} must be YYYY-MM-DD`);
  }
}

export type FinanceSummary = {
  period: DateRange;
  timezone: string;
  accountingNotes: string[];
  billedRevenue: string;
  paymentsCollected: string;
  outstandingReceivables: string;
  operatingExpenses: string;
  operatingProfit: string;
  profitMarginPercent: string | null;
  litresSold: string;
  costPerLitreSold: string | null;
  litresProduced: string;
  /** Operating expenses ÷ litres produced (not a full livestock cost allocation). */
  costPerLitreProduced: string | null;
  netCashMovementEstimate: string;
  previousPeriod: {
    period: DateRange;
    billedRevenue: string;
    operatingExpenses: string;
    operatingProfit: string;
    litresSold: string;
  } | null;
};

export class FinanceService {
  constructor(private readonly db: Database) {}

  private async farmTimezone(farmId: string): Promise<string> {
    const [farm] = await this.db
      .select({ timezone: farms.timezone })
      .from(farms)
      .where(eq(farms.id, farmId))
      .limit(1);
    return farm?.timezone ?? "Asia/Karachi";
  }

  private async authorize(params: {
    userId: string;
    farmId: string;
    membershipId: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewFinance(membership);
    return membership;
  }

  async summary(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    fromDate?: string;
    toDate?: string;
    yearMonth?: string;
    includePrevious?: boolean;
  }): Promise<FinanceSummary> {
    await this.authorize(params);
    const timezone = await this.farmTimezone(params.farmId);
    const today = farmLocalDate(timezone);
    let range: DateRange;
    if (params.yearMonth) {
      range = monthRange(params.yearMonth);
    } else if (params.fromDate && params.toDate) {
      assertYmd(params.fromDate, "fromDate");
      assertYmd(params.toDate, "toDate");
      range = { fromDate: params.fromDate, toDate: params.toDate };
    } else {
      range = monthRange(today.slice(0, 7));
    }

    const core = await this.computeRange(params.farmId, range);
    let previousPeriod: FinanceSummary["previousPeriod"] = null;
    if (params.includePrevious !== false) {
      const days =
        (Date.parse(range.toDate) - Date.parse(range.fromDate)) / 86_400_000 + 1;
      const prevTo = new Date(Date.parse(range.fromDate) - 86_400_000);
      const prevFrom = new Date(prevTo.getTime() - (days - 1) * 86_400_000);
      const prevRange: DateRange = {
        fromDate: prevFrom.toISOString().slice(0, 10),
        toDate: prevTo.toISOString().slice(0, 10),
      };
      const prev = await this.computeRange(params.farmId, prevRange);
      previousPeriod = {
        period: prevRange,
        billedRevenue: prev.billedRevenue,
        operatingExpenses: prev.operatingExpenses,
        operatingProfit: prev.operatingProfit,
        litresSold: prev.litresSold,
      };
    }

    return {
      period: range,
      timezone,
      accountingNotes: [
        "Accrual-style operational view: billed revenue includes unpaid credit sales.",
        "Payments collected are cash received in the period — not counted as revenue.",
        "Outstanding receivables = all-time billed sales − all-time payments (valid records only).",
        "Operating profit = billed revenue − operating expenses for the selected period.",
        "Net cash movement is an estimate (payments − expenses); not a formal cash-flow statement.",
        "Voided sales, payments, and expenses are excluded.",
        "Cost per litre produced = operating expenses ÷ recorded litres produced (operational ratio, not full livestock cost accounting).",
        "Cost per litre sold remains expenses ÷ litres sold and is distinct from produced.",
      ],
      ...core,
      previousPeriod,
    };
  }

  async pnl(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    fromDate?: string;
    toDate?: string;
    yearMonth?: string;
  }) {
    const summary = await this.summary({ ...params, includePrevious: true });
    const breakdown = await this.expensesBreakdown({
      userId: params.userId,
      farmId: params.farmId,
      membershipId: params.membershipId,
      fromDate: summary.period.fromDate,
      toDate: summary.period.toDate,
    });
    return {
      ...summary,
      revenue: {
        billedMilkSales: summary.billedRevenue,
        litresSold: summary.litresSold,
      },
      expenses: breakdown.categories,
      expenseTotal: summary.operatingExpenses,
    };
  }

  async expensesBreakdown(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    fromDate: string;
    toDate: string;
  }) {
    await this.authorize(params);
    assertYmd(params.fromDate, "fromDate");
    assertYmd(params.toDate, "toDate");

    const rows = await this.db
      .select({
        categoryId: expenses.categoryId,
        categoryName: expenseCategories.name,
        totalAmount: sql<string>`coalesce(sum(${expenses.amount}), 0)`,
        count: sql<number>`count(*)::int`,
      })
      .from(expenses)
      .leftJoin(
        expenseCategories,
        eq(expenseCategories.id, expenses.categoryId),
      )
      .where(
        and(
          eq(expenses.farmId, params.farmId),
          isNull(expenses.voidedAt),
          isNull(expenses.deletedAt),
          gte(expenses.expenseDate, params.fromDate),
          lte(expenses.expenseDate, params.toDate),
        ),
      )
      .groupBy(expenses.categoryId, expenseCategories.name);

    const categories = rows.map((r) => ({
      categoryId: r.categoryId,
      categoryName: r.categoryName ?? "Unknown",
      totalAmount: money2(r.totalAmount),
      count: r.count,
    }));
    const total = money2(
      categories.reduce((acc, c) => d(acc).plus(d(c.totalAmount)), d(0)),
    );
    return { fromDate: params.fromDate, toDate: params.toDate, total, categories };
  }

  async trends(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    months?: number;
  }) {
    await this.authorize(params);
    const timezone = await this.farmTimezone(params.farmId);
    const today = farmLocalDate(timezone);
    const months = Math.min(Math.max(params.months ?? 6, 1), 24);
    const currentYm = today.slice(0, 7);
    const points = [];
    for (let i = months - 1; i >= 0; i--) {
      const ym = shiftYearMonth(currentYm, -i);
      const range = monthRange(ym);
      const core = await this.computeRange(params.farmId, range);
      points.push({
        yearMonth: ym,
        ...range,
        billedRevenue: core.billedRevenue,
        operatingExpenses: core.operatingExpenses,
        operatingProfit: core.operatingProfit,
        litresSold: core.litresSold,
        paymentsCollected: core.paymentsCollected,
        costPerLitreSold: core.costPerLitreSold,
      });
    }
    return { timezone, months, points };
  }

  /**
   * Daily operational finance for one calendar date (farm TZ).
   * Reuses computeRange — does not invent alternate P&L formulas.
   */
  async daily(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    date?: string;
  }) {
    await this.authorize(params);
    const timezone = await this.farmTimezone(params.farmId);
    const today = farmLocalDate(timezone);
    const date = params.date ?? today;
    assertYmd(date, "date");

    const day = await this.computeRange(
      params.farmId,
      { fromDate: date, toDate: date },
      { outstandingAsOf: date },
    );

    let feedMedication: {
      feedConsumption: unknown[];
      medicationConsumption: unknown[];
      counts: Record<string, number>;
      activityCount: number;
    } = {
      feedConsumption: [],
      medicationConsumption: [],
      counts: {},
      activityCount: 0,
    };
    try {
      const care = new FarmActivityService(this.db);
      const careSummary = await care.dailySummary({
        userId: params.userId,
        farmId: params.farmId,
        membershipId: params.membershipId,
        date,
      });
      feedMedication = {
        feedConsumption: careSummary.feedConsumption,
        medicationConsumption: careSummary.medicationConsumption,
        counts: careSummary.counts,
        activityCount: careSummary.activityCount,
      };
    } catch {
      // Finance viewers without care visibility still get money metrics.
    }

    const closedMonths = await closedYearMonthsForDates(this.db, params.farmId, [
      date,
    ]);
    const yearMonth = yearMonthOfDate(date);

    return {
      date,
      today,
      timezone,
      yearMonth,
      periodClosed: closedMonths.includes(yearMonth),
      accountingNotes: [
        "Daily view uses the same definitions as monthly finance for a single day.",
        "Billed revenue = milk sales on this date (includes unpaid credit sales).",
        "Payments collected = cash received on this date — not counted as revenue.",
        "Operating profit = billed revenue − operating expenses for this date.",
        "Outstanding receivables shown as-of end of the selected date.",
        "Inventory purchases appear only if recorded as expenses; stock consumption does not create expenses.",
        "Voided sales, payments, and expenses are excluded.",
      ],
      billedRevenue: day.billedRevenue,
      paymentsCollected: day.paymentsCollected,
      outstandingReceivables: day.outstandingReceivables,
      operatingExpenses: day.operatingExpenses,
      operatingProfit: day.operatingProfit,
      profitMarginPercent: day.profitMarginPercent,
      litresSold: day.litresSold,
      litresProduced: day.litresProduced,
      costPerLitreSold: day.costPerLitreSold,
      costPerLitreProduced: day.costPerLitreProduced,
      netCashMovementEstimate: day.netCashMovementEstimate,
      feedMedication,
    };
  }

  /** Today (or selected date) + month snapshot helpers for dashboard. */
  async dashboardBundle(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    date?: string;
  }) {
    await this.authorize(params);
    const timezone = await this.farmTimezone(params.farmId);
    const today = farmLocalDate(timezone);
    const selectedDate = params.date ?? today;
    assertYmd(selectedDate, "date");

    const month = await this.summary({
      ...params,
      yearMonth: yearMonthOfDate(selectedDate),
      includePrevious: true,
    });
    const day = await this.computeRange(
      params.farmId,
      { fromDate: selectedDate, toDate: selectedDate },
      { outstandingAsOf: selectedDate },
    );
    const outstandingAllTime = await this.outstandingReceivables(params.farmId);
    return {
      timezone,
      today,
      selectedDate,
      day: {
        billedRevenue: day.billedRevenue,
        paymentsCollected: day.paymentsCollected,
        operatingExpenses: day.operatingExpenses,
        operatingProfit: day.operatingProfit,
        litresSold: day.litresSold,
        litresProduced: day.litresProduced,
        outstandingReceivablesAsOf: day.outstandingReceivables,
      },
      // Backward-compatible aliases for the selected day (historically "today").
      todayBilledRevenue: day.billedRevenue,
      todayLitresSold: day.litresSold,
      month,
      outstandingReceivables: outstandingAllTime,
    };
  }

  /** Internal snapshot/month-close totals (no auth). Prefer asOfDate for receivables. */
  async computeRangeForSnapshot(
    farmId: string,
    range: DateRange,
    options?: { outstandingAsOf?: string },
  ) {
    return this.computeRange(farmId, range, options);
  }

  async countPeriodRecords(farmId: string, range: DateRange) {
    const [sales] = await this.db
      .select({ count: sql<number>`count(*)::int` })
      .from(milkSales)
      .where(
        and(
          eq(milkSales.farmId, farmId),
          isNull(milkSales.voidedAt),
          isNull(milkSales.deletedAt),
          gte(milkSales.saleDate, range.fromDate),
          lte(milkSales.saleDate, range.toDate),
        ),
      );
    const [payments] = await this.db
      .select({ count: sql<number>`count(*)::int` })
      .from(customerPayments)
      .where(
        and(
          eq(customerPayments.farmId, farmId),
          isNull(customerPayments.voidedAt),
          isNull(customerPayments.deletedAt),
          gte(customerPayments.paidOn, range.fromDate),
          lte(customerPayments.paidOn, range.toDate),
        ),
      );
    const [exp] = await this.db
      .select({ count: sql<number>`count(*)::int` })
      .from(expenses)
      .where(
        and(
          eq(expenses.farmId, farmId),
          isNull(expenses.voidedAt),
          isNull(expenses.deletedAt),
          gte(expenses.expenseDate, range.fromDate),
          lte(expenses.expenseDate, range.toDate),
        ),
      );
    const litresProduced = await sumLitresProduced(
      this.db,
      farmId,
      range.fromDate,
      range.toDate,
    );
    // production entry count approximated via distinct dates × sessions is heavy;
    // use litre sum presence via a simple count from production table when available.
    const { milkProductions } = await import("../db/schema/index.js");
    const [prod] = await this.db
      .select({ count: sql<number>`count(*)::int` })
      .from(milkProductions)
      .where(
        and(
          eq(milkProductions.farmId, farmId),
          isNull(milkProductions.voidedAt),
          isNull(milkProductions.deletedAt),
          gte(milkProductions.productionDate, range.fromDate),
          lte(milkProductions.productionDate, range.toDate),
        ),
      );
    return {
      milkSales: sales?.count ?? 0,
      customerPayments: payments?.count ?? 0,
      expenses: exp?.count ?? 0,
      milkProductionEntries: prod?.count ?? 0,
      litresProduced,
    };
  }

  private async computeRange(
    farmId: string,
    range: DateRange,
    options?: { outstandingAsOf?: string },
  ) {
    const [sales] = await this.db
      .select({
        billed: sql<string>`coalesce(sum(${milkSales.amount}), 0)`,
        litres: sql<string>`coalesce(sum(${milkSales.litres}), 0)`,
      })
      .from(milkSales)
      .where(
        and(
          eq(milkSales.farmId, farmId),
          isNull(milkSales.voidedAt),
          isNull(milkSales.deletedAt),
          gte(milkSales.saleDate, range.fromDate),
          lte(milkSales.saleDate, range.toDate),
        ),
      );

    const [payments] = await this.db
      .select({
        paid: sql<string>`coalesce(sum(${customerPayments.amount}), 0)`,
      })
      .from(customerPayments)
      .where(
        and(
          eq(customerPayments.farmId, farmId),
          isNull(customerPayments.voidedAt),
          isNull(customerPayments.deletedAt),
          gte(customerPayments.paidOn, range.fromDate),
          lte(customerPayments.paidOn, range.toDate),
        ),
      );

    const [exp] = await this.db
      .select({
        total: sql<string>`coalesce(sum(${expenses.amount}), 0)`,
      })
      .from(expenses)
      .where(
        and(
          eq(expenses.farmId, farmId),
          isNull(expenses.voidedAt),
          isNull(expenses.deletedAt),
          gte(expenses.expenseDate, range.fromDate),
          lte(expenses.expenseDate, range.toDate),
        ),
      );

    const billedRevenue = money2(sales?.billed ?? "0");
    const litresSold = volume3(sales?.litres ?? "0");
    const paymentsCollected = money2(payments?.paid ?? "0");
    const operatingExpenses = money2(exp?.total ?? "0");
    const operatingProfit = subtractMoney(billedRevenue, operatingExpenses);
    const netCashMovementEstimate = subtractMoney(
      paymentsCollected,
      operatingExpenses,
    );
    const outstandingReceivables = options?.outstandingAsOf
      ? await this.outstandingReceivablesAsOf(farmId, options.outstandingAsOf)
      : await this.outstandingReceivables(farmId);

    let profitMarginPercent: string | null = null;
    if (compareMoney(billedRevenue, "0") > 0) {
      profitMarginPercent = d(operatingProfit)
        .div(d(billedRevenue))
        .times(100)
        .toFixed(2);
    }

    let costPerLitreSold: string | null = null;
    if (d(litresSold).gt(0)) {
      costPerLitreSold = money2(d(operatingExpenses).div(d(litresSold)));
    }

    const litresProduced = await sumLitresProduced(
      this.db,
      farmId,
      range.fromDate,
      range.toDate,
    );
    const costPerLitreProducedValue = costPerLitreProduced(
      operatingExpenses,
      litresProduced,
    );

    return {
      billedRevenue,
      paymentsCollected,
      outstandingReceivables,
      operatingExpenses,
      operatingProfit,
      profitMarginPercent,
      litresSold,
      costPerLitreSold,
      litresProduced,
      costPerLitreProduced: costPerLitreProducedValue,
      netCashMovementEstimate,
    };
  }

  private async outstandingReceivables(farmId: string): Promise<string> {
    return this.outstandingReceivablesAsOf(farmId, null);
  }

  /** Receivables as of end of day `asOf` (inclusive). Null = all-time. */
  async outstandingReceivablesAsOf(
    farmId: string,
    asOf: string | null,
  ): Promise<string> {
    const saleConds = [
      eq(milkSales.farmId, farmId),
      isNull(milkSales.voidedAt),
      isNull(milkSales.deletedAt),
    ];
    const payConds = [
      eq(customerPayments.farmId, farmId),
      isNull(customerPayments.voidedAt),
      isNull(customerPayments.deletedAt),
    ];
    if (asOf) {
      saleConds.push(lte(milkSales.saleDate, asOf));
      payConds.push(lte(customerPayments.paidOn, asOf));
    }
    const [sales] = await this.db
      .select({
        billed: sql<string>`coalesce(sum(${milkSales.amount}), 0)`,
      })
      .from(milkSales)
      .where(and(...saleConds));
    const [payments] = await this.db
      .select({
        paid: sql<string>`coalesce(sum(${customerPayments.amount}), 0)`,
      })
      .from(customerPayments)
      .where(and(...payConds));
    return subtractMoney(sales?.billed ?? "0", payments?.paid ?? "0");
  }
}
