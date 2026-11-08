import { and, eq, isNull, sql } from "drizzle-orm";
import type { Database } from "../db/client.js";
import { customerPayments, milkSales } from "../db/schema/index.js";
import {
  compareMoney,
  d,
  money2,
  subtractMoney,
  volume3,
} from "../lib/money.js";

export type CustomerLedgerSummary = {
  customerId: string;
  totalLitres: string;
  totalBilled: string;
  totalPaid: string;
  outstanding: string;
};

export class LedgerService {
  constructor(private readonly db: Database) {}

  async summarizeCustomer(
    farmId: string,
    customerId: string,
  ): Promise<CustomerLedgerSummary> {
    const [salesAgg] = await this.db
      .select({
        totalLitres: sql<string>`coalesce(sum(${milkSales.litres}), 0)`,
        totalBilled: sql<string>`coalesce(sum(${milkSales.amount}), 0)`,
      })
      .from(milkSales)
      .where(
        and(
          eq(milkSales.farmId, farmId),
          eq(milkSales.customerId, customerId),
          isNull(milkSales.voidedAt),
          isNull(milkSales.deletedAt),
        ),
      );

    const [payAgg] = await this.db
      .select({
        totalPaid: sql<string>`coalesce(sum(${customerPayments.amount}), 0)`,
      })
      .from(customerPayments)
      .where(
        and(
          eq(customerPayments.farmId, farmId),
          eq(customerPayments.customerId, customerId),
          isNull(customerPayments.voidedAt),
          isNull(customerPayments.deletedAt),
        ),
      );

    const totalLitres = volume3(salesAgg?.totalLitres ?? "0");
    const totalBilled = money2(salesAgg?.totalBilled ?? "0");
    const totalPaid = money2(payAgg?.totalPaid ?? "0");
    const outstanding = subtractMoney(totalBilled, totalPaid);

    return {
      customerId,
      totalLitres,
      totalBilled,
      totalPaid,
      outstanding,
    };
  }

  /**
   * Ensures a new/updated payment does not exceed outstanding balance.
   * When editing, excludePaymentId adds that payment's amount back into the ceiling.
   */
  async assertPaymentWithinOutstanding(params: {
    farmId: string;
    customerId: string;
    paymentAmount: string;
    excludePaymentId?: string;
  }): Promise<void> {
    const summary = await this.summarizeCustomer(
      params.farmId,
      params.customerId,
    );

    let ceiling = d(summary.outstanding);
    if (params.excludePaymentId) {
      const [existing] = await this.db
        .select()
        .from(customerPayments)
        .where(
          and(
            eq(customerPayments.id, params.excludePaymentId),
            eq(customerPayments.farmId, params.farmId),
          ),
        )
        .limit(1);
      if (existing && !existing.voidedAt && !existing.deletedAt) {
        ceiling = ceiling.plus(d(existing.amount));
      }
    }

    if (compareMoney(params.paymentAmount, money2(ceiling)) > 0) {
      const err = new Error(
        `Payment amount ${params.paymentAmount} exceeds outstanding ${money2(ceiling)}`,
      );
      (err as Error & { code: string }).code = "over_allocation";
      throw err;
    }
  }
}
