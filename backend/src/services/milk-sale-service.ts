import { and, desc, eq, gte, isNull, lte, sql } from "drizzle-orm";
import type { Database } from "../db/client.js";
import { milkSales } from "../db/schema/index.js";
import { badRequest, notFound } from "../lib/http-error.js";
import { money2, volume3 } from "../lib/money.js";
import { requireActiveMembership } from "./membership-guard.js";
import { assertCanViewMilkSales } from "./permissions.js";
import { serializeMilkSale } from "./sync-serializers.js";

export class MilkSaleService {
  constructor(private readonly db: Database) {}

  async list(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    customerId?: string;
    fromDate?: string;
    toDate?: string;
    includeVoided?: boolean;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewMilkSales(membership);

    const conditions = [eq(milkSales.farmId, membership.farmId)];
    if (!params.includeVoided) {
      conditions.push(isNull(milkSales.voidedAt));
      conditions.push(isNull(milkSales.deletedAt));
    }
    if (params.customerId) {
      conditions.push(eq(milkSales.customerId, params.customerId));
    }
    if (params.fromDate) {
      conditions.push(gte(milkSales.saleDate, params.fromDate));
    }
    if (params.toDate) {
      conditions.push(lte(milkSales.saleDate, params.toDate));
    }

    const rows = await this.db
      .select()
      .from(milkSales)
      .where(and(...conditions))
      .orderBy(desc(milkSales.saleDate), desc(milkSales.updatedAt));

    const [agg] = await this.db
      .select({
        totalLitres: sql<string>`coalesce(sum(${milkSales.litres}), 0)`,
        totalBilled: sql<string>`coalesce(sum(${milkSales.amount}), 0)`,
      })
      .from(milkSales)
      .where(and(...conditions));

    return {
      sales: rows.map(serializeMilkSale),
      totals: {
        totalLitres: volume3(agg?.totalLitres ?? "0"),
        totalBilled: money2(agg?.totalBilled ?? "0"),
        count: rows.length,
      },
    };
  }

  async get(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    saleId: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewMilkSales(membership);

    const [row] = await this.db
      .select()
      .from(milkSales)
      .where(
        and(
          eq(milkSales.id, params.saleId),
          eq(milkSales.farmId, membership.farmId),
        ),
      )
      .limit(1);
    if (!row) throw notFound("Milk sale not found");
    return { sale: serializeMilkSale(row) };
  }

  async monthlyOverview(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    yearMonth: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewMilkSales(membership);

    if (!/^\d{4}-\d{2}$/.test(params.yearMonth)) {
      throw badRequest("yearMonth must be YYYY-MM");
    }
    const fromDate = `${params.yearMonth}-01`;
    const [y, m] = params.yearMonth.split("-").map(Number);
    const lastDay = new Date(y!, m!, 0).getDate();
    const toDate = `${params.yearMonth}-${String(lastDay).padStart(2, "0")}`;

    return this.list({
      ...params,
      fromDate,
      toDate,
    });
  }
}
