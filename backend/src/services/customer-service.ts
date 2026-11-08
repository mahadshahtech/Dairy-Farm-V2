import { and, desc, eq, ilike, isNull, or } from "drizzle-orm";
import type { Database } from "../db/client.js";
import { customers, farms } from "../db/schema/index.js";
import { notFound } from "../lib/http-error.js";
import { money2 } from "../lib/money.js";
import { LedgerService } from "./ledger-service.js";
import { requireActiveMembership } from "./membership-guard.js";
import {
  assertCanViewCustomers,
} from "./permissions.js";
import { serializeCustomer } from "./sync-serializers.js";

export class CustomerService {
  private readonly ledger: LedgerService;

  constructor(private readonly db: Database) {
    this.ledger = new LedgerService(db);
  }

  async list(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    q?: string;
    status?: "ACTIVE" | "INACTIVE" | "ALL";
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewCustomers(membership);

    const status = params.status ?? "ACTIVE";
    const conditions = [
      eq(customers.farmId, membership.farmId),
      isNull(customers.deletedAt),
    ];
    if (status !== "ALL") {
      conditions.push(eq(customers.status, status));
    }
    if (params.q?.trim()) {
      const q = `%${params.q.trim()}%`;
      conditions.push(
        or(ilike(customers.name, q), ilike(customers.phone, q))!,
      );
    }

    const rows = await this.db
      .select()
      .from(customers)
      .where(and(...conditions))
      .orderBy(desc(customers.updatedAt));

    return { customers: rows.map(serializeCustomer) };
  }

  async get(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    customerId: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewCustomers(membership);

    const [row] = await this.db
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
    if (!row) throw notFound("Customer not found");

    const ledger = await this.ledger.summarizeCustomer(
      membership.farmId,
      row.id,
    );
    const effectiveRate = await this.resolveRate(membership.farmId, row);

    return {
      customer: serializeCustomer(row),
      ledger,
      effectiveMilkRate: effectiveRate,
    };
  }

  async resolveRate(
    farmId: string,
    customer: typeof customers.$inferSelect,
  ): Promise<string | null> {
    if (customer.defaultMilkRate) {
      return money2(customer.defaultMilkRate);
    }
    const [farm] = await this.db
      .select()
      .from(farms)
      .where(eq(farms.id, farmId))
      .limit(1);
    return farm?.defaultMilkRate ? money2(farm.defaultMilkRate) : null;
  }
}
