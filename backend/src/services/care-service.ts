import { and, asc, desc, eq, gte, isNull, lte } from "drizzle-orm";
import type { Database } from "../db/client.js";
import {
  breedingEvents,
  feedConsumptions,
  feedTypes,
  healthEvents,
} from "../db/schema/index.js";
import { badRequest } from "../lib/http-error.js";
import { d, money2, volume3 } from "../lib/money.js";
import { requireActiveMembership } from "./membership-guard.js";
import {
  assertCanViewBreeding,
  assertCanViewFeed,
  assertCanViewHealth,
} from "./permissions.js";
import {
  serializeBreedingEvent,
  serializeFeedConsumption,
  serializeFeedType,
  serializeHealthEvent,
} from "./sync-serializers.js";

export class CareService {
  constructor(private readonly db: Database) {}

  async listFeedTypes(params: {
    userId: string;
    farmId: string;
    membershipId: string;
  }) {
    const m = await requireActiveMembership(this.db, params);
    assertCanViewFeed(m);
    const rows = await this.db
      .select()
      .from(feedTypes)
      .where(
        and(eq(feedTypes.farmId, params.farmId), isNull(feedTypes.deletedAt)),
      )
      .orderBy(asc(feedTypes.name));
    return { feedTypes: rows.map(serializeFeedType) };
  }

  async listFeedConsumptions(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    cattleId?: string;
    fromDate?: string;
    toDate?: string;
  }) {
    const m = await requireActiveMembership(this.db, params);
    assertCanViewFeed(m);
    const conditions = [
      eq(feedConsumptions.farmId, params.farmId),
      isNull(feedConsumptions.voidedAt),
      isNull(feedConsumptions.deletedAt),
    ];
    if (params.cattleId) {
      conditions.push(eq(feedConsumptions.cattleId, params.cattleId));
    }
    if (params.fromDate) {
      conditions.push(gte(feedConsumptions.consumedOn, params.fromDate));
    }
    if (params.toDate) {
      conditions.push(lte(feedConsumptions.consumedOn, params.toDate));
    }
    const rows = await this.db
      .select()
      .from(feedConsumptions)
      .where(and(...conditions))
      .orderBy(desc(feedConsumptions.consumedOn));
    const totalQty = volume3(
      rows.reduce((acc, r) => acc.plus(d(r.quantity)), d(0)),
    );
    const totalCost = money2(
      rows.reduce(
        (acc, r) => acc.plus(d(r.estimatedCost ?? 0)),
        d(0),
      ),
    );
    return {
      consumptions: rows.map(serializeFeedConsumption),
      summary: {
        totalQuantity: totalQty,
        estimatedConsumedCost: totalCost,
        note: "Estimated consumed cost from catalog unit prices — distinct from feed purchased expenses. Recording consumption does not create expense rows.",
      },
    };
  }

  async listHealthEvents(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    cattleId?: string;
  }) {
    const m = await requireActiveMembership(this.db, params);
    assertCanViewHealth(m);
    const conditions = [
      eq(healthEvents.farmId, params.farmId),
      isNull(healthEvents.voidedAt),
      isNull(healthEvents.deletedAt),
    ];
    if (params.cattleId) {
      conditions.push(eq(healthEvents.cattleId, params.cattleId));
    }
    const rows = await this.db
      .select()
      .from(healthEvents)
      .where(and(...conditions))
      .orderBy(desc(healthEvents.eventDate));
    return { events: rows.map(serializeHealthEvent) };
  }

  async listBreedingEvents(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    cattleId?: string;
  }) {
    const m = await requireActiveMembership(this.db, params);
    assertCanViewBreeding(m);
    const conditions = [
      eq(breedingEvents.farmId, params.farmId),
      isNull(breedingEvents.voidedAt),
      isNull(breedingEvents.deletedAt),
    ];
    if (params.cattleId) {
      conditions.push(eq(breedingEvents.cattleId, params.cattleId));
    }
    const rows = await this.db
      .select()
      .from(breedingEvents)
      .where(and(...conditions))
      .orderBy(desc(breedingEvents.eventDate));
    return {
      events: rows.map(serializeBreedingEvent),
      assumptions: {
        gestationDaysDefault: 280,
        pregnancyCheckDaysAfterBreedingDefault: 30,
        heatCycleDaysDefault: 21,
        note: "Expected dates use farm alert preferences; override per event when needed.",
      },
    };
  }

  async feedMonthlySummary(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    yearMonth: string;
  }) {
    if (!/^\d{4}-\d{2}$/.test(params.yearMonth)) {
      throw badRequest("yearMonth must be YYYY-MM");
    }
    const fromDate = `${params.yearMonth}-01`;
    const [y, m] = params.yearMonth.split("-").map(Number);
    const last = new Date(Date.UTC(y!, m!, 0)).getUTCDate();
    const toDate = `${params.yearMonth}-${String(last).padStart(2, "0")}`;
    return this.listFeedConsumptions({ ...params, fromDate, toDate });
  }
}
