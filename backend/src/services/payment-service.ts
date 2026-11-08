import { and, desc, eq, isNull } from "drizzle-orm";
import type { Database } from "../db/client.js";
import { customerPayments } from "../db/schema/index.js";
import { notFound } from "../lib/http-error.js";
import { LedgerService } from "./ledger-service.js";
import { requireActiveMembership } from "./membership-guard.js";
import { assertCanViewPayments } from "./permissions.js";
import { serializePayment } from "./sync-serializers.js";

export class PaymentService {
  private readonly ledger: LedgerService;

  constructor(private readonly db: Database) {
    this.ledger = new LedgerService(db);
  }

  async listForCustomer(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    customerId: string;
    includeVoided?: boolean;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewPayments(membership);

    const conditions = [
      eq(customerPayments.farmId, membership.farmId),
      eq(customerPayments.customerId, params.customerId),
    ];
    if (!params.includeVoided) {
      conditions.push(isNull(customerPayments.voidedAt));
      conditions.push(isNull(customerPayments.deletedAt));
    }

    const rows = await this.db
      .select()
      .from(customerPayments)
      .where(and(...conditions))
      .orderBy(desc(customerPayments.paidOn), desc(customerPayments.updatedAt));

    const ledger = await this.ledger.summarizeCustomer(
      membership.farmId,
      params.customerId,
    );

    return {
      payments: rows.map(serializePayment),
      ledger,
    };
  }

  async get(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    paymentId: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewPayments(membership);

    const [row] = await this.db
      .select()
      .from(customerPayments)
      .where(
        and(
          eq(customerPayments.id, params.paymentId),
          eq(customerPayments.farmId, membership.farmId),
        ),
      )
      .limit(1);
    if (!row) throw notFound("Payment not found");
    return { payment: serializePayment(row) };
  }
}
