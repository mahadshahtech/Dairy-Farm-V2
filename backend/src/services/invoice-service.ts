import { and, eq, isNull, sql } from "drizzle-orm";
import type { Database } from "../db/client.js";
import {
  customerPayments,
  customers,
  farmInvoiceSequences,
  farms,
  milkSales,
  salesInvoices,
} from "../db/schema/index.js";
import { badRequest, notFound } from "../lib/http-error.js";
import { farmLocalDate } from "../lib/farm-dates.js";
import { compareMoney, money2, subtractMoney, volume3 } from "../lib/money.js";
import { requireActiveMembership } from "./membership-guard.js";
import {
  assertCanExportReports,
  assertCanViewMilkSales,
} from "./permissions.js";

export class InvoiceService {
  constructor(private readonly db: Database) {}

  async createOrGetForSale(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    milkSaleId: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanExportReports(membership);
    assertCanViewMilkSales(membership);

    const [existing] = await this.db
      .select()
      .from(salesInvoices)
      .where(
        and(
          eq(salesInvoices.farmId, membership.farmId),
          eq(salesInvoices.milkSaleId, params.milkSaleId),
        ),
      )
      .limit(1);
    if (existing && !existing.voidedAt) {
      return this.hydrate(existing.id, membership.farmId);
    }

    const [sale] = await this.db
      .select()
      .from(milkSales)
      .where(
        and(
          eq(milkSales.id, params.milkSaleId),
          eq(milkSales.farmId, membership.farmId),
          isNull(milkSales.deletedAt),
        ),
      )
      .limit(1);
    if (!sale) throw notFound("Milk sale not found");
    if (sale.voidedAt) throw badRequest("Cannot invoice a voided sale");

    const [farm] = await this.db
      .select()
      .from(farms)
      .where(eq(farms.id, membership.farmId))
      .limit(1);
    if (!farm) throw notFound("Farm not found");

    const issueDate = farmLocalDate(farm.timezone);
    const yearMonth = issueDate.slice(0, 7);
    const invoiceNumber = await this.nextInvoiceNumber(
      membership.farmId,
      yearMonth,
    );

    const paidAmount = await this.paymentsLinkedToSale(
      membership.farmId,
      sale.id,
      sale.customerId,
    );
    const remaining = subtractMoney(sale.amount, paidAmount);
    const paymentStatus =
      compareMoney(remaining, "0.00") <= 0
        ? "PAID"
        : compareMoney(paidAmount, "0.00") <= 0
          ? "UNPAID"
          : "PARTIAL";

    const id = crypto.randomUUID();
    await this.db.insert(salesInvoices).values({
      id,
      farmId: membership.farmId,
      milkSaleId: sale.id,
      customerId: sale.customerId,
      invoiceNumber,
      issueDate,
      saleDate: sale.saleDate,
      litres: volume3(sale.litres),
      rate: money2(sale.rate),
      totalAmount: money2(sale.amount),
      paidAmount: money2(paidAmount),
      remainingBalance: money2(remaining),
      paymentStatus,
      notes: sale.notes,
      createdBy: membership.userId,
    });

    return this.hydrate(id, membership.farmId);
  }

  async getInvoice(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    invoiceId: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanExportReports(membership);
    return this.hydrate(params.invoiceId, membership.farmId);
  }

  private async hydrate(invoiceId: string, farmId: string) {
    const [inv] = await this.db
      .select()
      .from(salesInvoices)
      .where(
        and(eq(salesInvoices.id, invoiceId), eq(salesInvoices.farmId, farmId)),
      )
      .limit(1);
    if (!inv) throw notFound("Invoice not found");

    const [farm] = await this.db
      .select()
      .from(farms)
      .where(eq(farms.id, farmId))
      .limit(1);
    const [customer] = await this.db
      .select()
      .from(customers)
      .where(eq(customers.id, inv.customerId))
      .limit(1);

    return {
      invoice: {
        id: inv.id,
        invoiceNumber: inv.invoiceNumber,
        issueDate: inv.issueDate,
        saleDate: inv.saleDate,
        litres: volume3(inv.litres),
        rate: money2(inv.rate),
        totalAmount: money2(inv.totalAmount),
        paidAmount: money2(inv.paidAmount),
        remainingBalance: money2(inv.remainingBalance),
        paymentStatus: inv.paymentStatus,
        notes: inv.notes,
        milkSaleId: inv.milkSaleId,
      },
      farm: farm
        ? {
            name: farm.name,
            address: farm.address,
            currencyCode: farm.currencyCode,
          }
        : null,
      customer: customer
        ? {
            name: customer.name,
            phone: customer.phone,
            address: customer.address,
          }
        : null,
      note: "No tax details are generated. Paid amount reflects linked customer payments only.",
    };
  }

  private async nextInvoiceNumber(
    farmId: string,
    yearMonth: string,
  ): Promise<string> {
    return this.db.transaction(async (tx) => {
      await tx
        .insert(farmInvoiceSequences)
        .values({ farmId, yearMonth, nextSeq: 1 })
        .onConflictDoNothing({
          target: [
            farmInvoiceSequences.farmId,
            farmInvoiceSequences.yearMonth,
          ],
        });

      const [updated] = await tx
        .update(farmInvoiceSequences)
        .set({ nextSeq: sql`${farmInvoiceSequences.nextSeq} + 1` })
        .where(
          and(
            eq(farmInvoiceSequences.farmId, farmId),
            eq(farmInvoiceSequences.yearMonth, yearMonth),
          ),
        )
        .returning({ nextSeq: farmInvoiceSequences.nextSeq });

      const seq = (updated?.nextSeq ?? 2) - 1;
      return `INV-${yearMonth.replace("-", "")}-${String(seq).padStart(4, "0")}`;
    });
  }

  /**
   * Payments explicitly linked to this sale, else 0.
   * Remaining balance uses linked payments only so we do not invent allocations.
   */
  private async paymentsLinkedToSale(
    farmId: string,
    milkSaleId: string,
    customerId: string,
  ): Promise<string> {
    const [linked] = await this.db
      .select({
        total: sql<string>`coalesce(sum(${customerPayments.amount}), 0)`,
      })
      .from(customerPayments)
      .where(
        and(
          eq(customerPayments.farmId, farmId),
          eq(customerPayments.customerId, customerId),
          eq(customerPayments.milkSaleId, milkSaleId),
          isNull(customerPayments.voidedAt),
          isNull(customerPayments.deletedAt),
        ),
      );
    return money2(linked?.total ?? "0");
  }
}
