import { and, eq, isNull } from "drizzle-orm";
import type { Database } from "../db/client.js";
import {
  breedingEvents,
  cattle,
  expenses,
  farmAlertPreferences,
  feedConsumptions,
  feedTypes,
  healthEvents,
  syncChangeLog,
} from "../db/schema/index.js";
import {
  DEFAULT_GESTATION_DAYS,
  DEFAULT_PREGNANCY_CHECK_DAYS,
} from "../db/schema/care.js";
import {
  expectedCalvingDate,
  pregnancyCheckDueDate,
} from "../lib/breeding-dates.js";
import { badRequest } from "../lib/http-error.js";
import {
  d,
  money2,
  parseMoneyString,
  parseVolumeString,
} from "../lib/money.js";
import type { ActiveMembership } from "./membership-guard.js";
import {
  assertCanEditBreeding,
  assertCanEditFeed,
  assertCanEditHealth,
} from "./membership-guard.js";
import {
  serializeBreedingEvent,
  serializeFeedConsumption,
  serializeFeedType,
  serializeHealthEvent,
} from "./sync-serializers.js";
import {
  SyncOpError,
  type SyncOpResult,
  type SyncPushOperation,
} from "./sync-types.js";

function asOptionalString(value: unknown): string | null {
  if (value == null) return null;
  if (typeof value !== "string") return null;
  const t = value.trim();
  return t.length === 0 ? null : t;
}

function asRequiredString(value: unknown, field: string): string {
  if (typeof value !== "string" || !value.trim()) {
    throw badRequest(`${field} is required`);
  }
  return value.trim();
}

function asDateString(value: unknown, field: string): string {
  const raw = asRequiredString(value, field);
  if (!/^\d{4}-\d{2}-\d{2}$/.test(raw)) {
    throw badRequest(`${field} must be YYYY-MM-DD`);
  }
  return raw;
}

function asOptionalDate(value: unknown, field: string): string | null {
  if (value == null || value === "") return null;
  return asDateString(value, field);
}

function reject(
  operation: SyncPushOperation,
  code: string,
  message: string,
): never {
  throw new SyncOpError({
    operationId: operation.operationId,
    status: "rejected",
    entityType: operation.entityType,
    entityId: operation.entityId,
    code,
    message,
  });
}

function assertVersion(
  operation: SyncPushOperation,
  existingVersion: number,
  entityType: string,
  serverRecord: Record<string, unknown> | null,
) {
  if (
    operation.expectedVersion == null ||
    operation.expectedVersion !== existingVersion
  ) {
    throw new SyncOpError({
      operationId: operation.operationId,
      status: "conflict",
      entityType,
      entityId: operation.entityId,
      code: "version_conflict",
      message: "Expected version does not match server version",
      serverVersion: existingVersion,
      serverRecord,
    });
  }
}

async function logChange(
  tx: Database,
  farmId: string,
  entityType: string,
  entityId: string,
  operation: string,
  version: number,
  payload: Record<string, unknown>,
) {
  await tx.insert(syncChangeLog).values({
    farmId,
    entityType,
    entityId,
    operation,
    version,
    payload,
  });
}

async function loadPrefs(tx: Database, farmId: string) {
  const [prefs] = await tx
    .select()
    .from(farmAlertPreferences)
    .where(eq(farmAlertPreferences.farmId, farmId))
    .limit(1);
  return {
    gestationDays: prefs?.gestationDays ?? DEFAULT_GESTATION_DAYS,
    pregnancyCheckDays:
      prefs?.pregnancyCheckDaysAfterBreeding ?? DEFAULT_PREGNANCY_CHECK_DAYS,
  };
}

export async function applyFeedType(
  tx: Database,
  membership: ActiveMembership,
  operation: SyncPushOperation,
): Promise<SyncOpResult> {
  assertCanEditFeed(membership);
  const [existing] = await tx
    .select()
    .from(feedTypes)
    .where(
      and(
        eq(feedTypes.id, operation.entityId),
        eq(feedTypes.farmId, membership.farmId),
      ),
    )
    .limit(1);

  if (operation.op === "delete") {
    if (!existing || existing.deletedAt) {
      reject(operation, "not_found", "Feed type not found");
    }
    assertVersion(
      operation,
      existing.version,
      "feed_type",
      serializeFeedType(existing),
    );
    const nextVersion = existing.version + 1;
    const [updated] = await tx
      .update(feedTypes)
      .set({
        deletedAt: new Date(),
        status: "INACTIVE",
        version: nextVersion,
        updatedBy: membership.userId,
        updatedAt: new Date(),
      })
      .where(eq(feedTypes.id, existing.id))
      .returning();
    const record = serializeFeedType(updated!);
    await logChange(
      tx,
      membership.farmId,
      "feed_type",
      existing.id,
      "delete",
      nextVersion,
      record,
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "feed_type",
      entityId: existing.id,
      version: nextVersion,
      deleted: true,
      record,
    };
  }

  const payload = operation.payload ?? {};
  const fields = {
    name: asRequiredString(payload.name, "name"),
    category: asOptionalString(payload.category) ?? "GENERAL",
    unit: asOptionalString(payload.unit) ?? "kg",
    unitCost:
      payload.unitCost != null && payload.unitCost !== ""
        ? parseMoneyString(payload.unitCost, "unitCost")
        : null,
    notes: asOptionalString(payload.notes),
    status: asOptionalString(payload.status) ?? "ACTIVE",
  };

  if (!existing) {
    const [created] = await tx
      .insert(feedTypes)
      .values({
        id: operation.entityId,
        farmId: membership.farmId,
        ...fields,
        version: 1,
        createdBy: membership.userId,
        updatedBy: membership.userId,
      })
      .returning();
    const record = serializeFeedType(created!);
    await logChange(
      tx,
      membership.farmId,
      "feed_type",
      created!.id,
      "upsert",
      1,
      record,
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "feed_type",
      entityId: created!.id,
      version: 1,
      deleted: false,
      record,
    };
  }

  assertVersion(
    operation,
    existing.version,
    "feed_type",
    serializeFeedType(existing),
  );
  const nextVersion = existing.version + 1;
  const [updated] = await tx
    .update(feedTypes)
    .set({
      ...fields,
      version: nextVersion,
      updatedBy: membership.userId,
      updatedAt: new Date(),
      deletedAt: null,
    })
    .where(eq(feedTypes.id, existing.id))
    .returning();
  const record = serializeFeedType(updated!);
  await logChange(
    tx,
    membership.farmId,
    "feed_type",
    existing.id,
    "upsert",
    nextVersion,
    record,
  );
  return {
    operationId: operation.operationId,
    status: "applied",
    entityType: "feed_type",
    entityId: existing.id,
    version: nextVersion,
    deleted: false,
    record,
  };
}

export async function applyFeedConsumption(
  tx: Database,
  membership: ActiveMembership,
  operation: SyncPushOperation,
): Promise<SyncOpResult> {
  assertCanEditFeed(membership);
  const [existing] = await tx
    .select()
    .from(feedConsumptions)
    .where(
      and(
        eq(feedConsumptions.id, operation.entityId),
        eq(feedConsumptions.farmId, membership.farmId),
      ),
    )
    .limit(1);

  if (operation.op === "delete") {
    if (!existing || existing.deletedAt || existing.voidedAt) {
      reject(operation, "not_found", "Feed consumption not found");
    }
    assertVersion(
      operation,
      existing.version,
      "feed_consumption",
      serializeFeedConsumption(existing),
    );
    const nextVersion = existing.version + 1;
    const now = new Date();
    const [updated] = await tx
      .update(feedConsumptions)
      .set({
        voidedAt: now,
        deletedAt: now,
        version: nextVersion,
        updatedBy: membership.userId,
        updatedAt: now,
      })
      .where(eq(feedConsumptions.id, existing.id))
      .returning();
    const record = serializeFeedConsumption(updated!);
    await logChange(
      tx,
      membership.farmId,
      "feed_consumption",
      existing.id,
      "delete",
      nextVersion,
      record,
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "feed_consumption",
      entityId: existing.id,
      version: nextVersion,
      deleted: true,
      record,
    };
  }

  const payload = operation.payload ?? {};
  const feedTypeId = asRequiredString(payload.feedTypeId, "feedTypeId");
  const [ft] = await tx
    .select()
    .from(feedTypes)
    .where(
      and(
        eq(feedTypes.id, feedTypeId),
        eq(feedTypes.farmId, membership.farmId),
        isNull(feedTypes.deletedAt),
      ),
    )
    .limit(1);
  if (!ft) reject(operation, "feed_type_not_found", "Feed type not found");

  const quantity = parseVolumeString(payload.quantity, "quantity");
  let estimatedCost: string | null = null;
  if (ft.unitCost) {
    estimatedCost = money2(d(quantity).times(d(ft.unitCost)));
  } else if (payload.estimatedCost != null && payload.estimatedCost !== "") {
    estimatedCost = parseMoneyString(payload.estimatedCost, "estimatedCost");
  }

  const cattleId = asOptionalString(payload.cattleId);
  if (cattleId) {
    const [c] = await tx
      .select({ id: cattle.id })
      .from(cattle)
      .where(
        and(
          eq(cattle.id, cattleId),
          eq(cattle.farmId, membership.farmId),
          isNull(cattle.deletedAt),
        ),
      )
      .limit(1);
    if (!c) reject(operation, "cattle_not_found", "Cattle not found");
  }

  const fields = {
    feedTypeId,
    cattleId,
    groupLabel: asOptionalString(payload.groupLabel),
    consumedOn: asDateString(payload.consumedOn, "consumedOn"),
    quantity,
    estimatedCost,
    notes: asOptionalString(payload.notes),
  };

  if (!existing) {
    const [created] = await tx
      .insert(feedConsumptions)
      .values({
        id: operation.entityId,
        farmId: membership.farmId,
        ...fields,
        version: 1,
        createdBy: membership.userId,
        updatedBy: membership.userId,
      })
      .returning();
    const record = serializeFeedConsumption(created!);
    await logChange(
      tx,
      membership.farmId,
      "feed_consumption",
      created!.id,
      "upsert",
      1,
      record,
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "feed_consumption",
      entityId: created!.id,
      version: 1,
      deleted: false,
      record,
    };
  }

  assertVersion(
    operation,
    existing.version,
    "feed_consumption",
    serializeFeedConsumption(existing),
  );
  const nextVersion = existing.version + 1;
  const [updated] = await tx
    .update(feedConsumptions)
    .set({
      ...fields,
      version: nextVersion,
      updatedBy: membership.userId,
      updatedAt: new Date(),
      voidedAt: null,
      deletedAt: null,
    })
    .where(eq(feedConsumptions.id, existing.id))
    .returning();
  const record = serializeFeedConsumption(updated!);
  await logChange(
    tx,
    membership.farmId,
    "feed_consumption",
    existing.id,
    "upsert",
    nextVersion,
    record,
  );
  return {
    operationId: operation.operationId,
    status: "applied",
    entityType: "feed_consumption",
    entityId: existing.id,
    version: nextVersion,
    deleted: false,
    record,
  };
}

const HEALTH_TYPES = [
  "VISIT",
  "ILLNESS",
  "TREATMENT",
  "VACCINATION",
  "DEWORMING",
  "FOLLOW_UP",
] as const;

export async function applyHealthEvent(
  tx: Database,
  membership: ActiveMembership,
  operation: SyncPushOperation,
): Promise<SyncOpResult> {
  assertCanEditHealth(membership);
  const [existing] = await tx
    .select()
    .from(healthEvents)
    .where(
      and(
        eq(healthEvents.id, operation.entityId),
        eq(healthEvents.farmId, membership.farmId),
      ),
    )
    .limit(1);

  if (operation.op === "delete") {
    if (!existing || existing.deletedAt || existing.voidedAt) {
      reject(operation, "not_found", "Health event not found");
    }
    assertVersion(
      operation,
      existing.version,
      "health_event",
      serializeHealthEvent(existing),
    );
    const nextVersion = existing.version + 1;
    const now = new Date();
    const [updated] = await tx
      .update(healthEvents)
      .set({
        voidedAt: now,
        deletedAt: now,
        version: nextVersion,
        updatedBy: membership.userId,
        updatedAt: now,
      })
      .where(eq(healthEvents.id, existing.id))
      .returning();
    const record = serializeHealthEvent(updated!);
    await logChange(
      tx,
      membership.farmId,
      "health_event",
      existing.id,
      "delete",
      nextVersion,
      record,
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "health_event",
      entityId: existing.id,
      version: nextVersion,
      deleted: true,
      record,
    };
  }

  const payload = operation.payload ?? {};
  const eventType = asRequiredString(payload.eventType, "eventType").toUpperCase();
  if (!(HEALTH_TYPES as readonly string[]).includes(eventType)) {
    throw badRequest("eventType is invalid");
  }
  const cattleId = asRequiredString(payload.cattleId, "cattleId");
  const [c] = await tx
    .select({ id: cattle.id })
    .from(cattle)
    .where(
      and(
        eq(cattle.id, cattleId),
        eq(cattle.farmId, membership.farmId),
        isNull(cattle.deletedAt),
      ),
    )
    .limit(1);
  if (!c) reject(operation, "cattle_not_found", "Cattle not found");

  const linkedExpenseId = asOptionalString(payload.linkedExpenseId);
  if (linkedExpenseId) {
    const [ex] = await tx
      .select({ id: expenses.id })
      .from(expenses)
      .where(
        and(
          eq(expenses.id, linkedExpenseId),
          eq(expenses.farmId, membership.farmId),
        ),
      )
      .limit(1);
    if (!ex) {
      reject(operation, "expense_not_found", "Linked expense not found");
    }
  }

  const fields = {
    cattleId,
    eventType,
    eventDate: asDateString(payload.eventDate, "eventDate"),
    title: asRequiredString(payload.title, "title"),
    diagnosis: asOptionalString(payload.diagnosis),
    medication: asOptionalString(payload.medication),
    dosage: asOptionalString(payload.dosage),
    veterinarian: asOptionalString(payload.veterinarian),
    notes: asOptionalString(payload.notes),
    treatmentCost:
      payload.treatmentCost != null && payload.treatmentCost !== ""
        ? parseMoneyString(payload.treatmentCost, "treatmentCost")
        : null,
    linkedExpenseId,
    followUpDate: asOptionalDate(payload.followUpDate, "followUpDate"),
    nextDueDate: asOptionalDate(payload.nextDueDate, "nextDueDate"),
  };

  if (!existing) {
    const [created] = await tx
      .insert(healthEvents)
      .values({
        id: operation.entityId,
        farmId: membership.farmId,
        ...fields,
        version: 1,
        createdBy: membership.userId,
        updatedBy: membership.userId,
      })
      .returning();
    const record = serializeHealthEvent(created!);
    await logChange(
      tx,
      membership.farmId,
      "health_event",
      created!.id,
      "upsert",
      1,
      record,
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "health_event",
      entityId: created!.id,
      version: 1,
      deleted: false,
      record,
    };
  }

  assertVersion(
    operation,
    existing.version,
    "health_event",
    serializeHealthEvent(existing),
  );
  const nextVersion = existing.version + 1;
  const [updated] = await tx
    .update(healthEvents)
    .set({
      ...fields,
      version: nextVersion,
      updatedBy: membership.userId,
      updatedAt: new Date(),
      voidedAt: null,
      deletedAt: null,
    })
    .where(eq(healthEvents.id, existing.id))
    .returning();
  const record = serializeHealthEvent(updated!);
  await logChange(
    tx,
    membership.farmId,
    "health_event",
    existing.id,
    "upsert",
    nextVersion,
    record,
  );
  return {
    operationId: operation.operationId,
    status: "applied",
    entityType: "health_event",
    entityId: existing.id,
    version: nextVersion,
    deleted: false,
    record,
  };
}

const BREEDING_TYPES = [
  "HEAT",
  "INSEMINATION",
  "MATING",
  "PREGNANCY_CHECK",
  "CALVING",
] as const;

export async function applyBreedingEvent(
  tx: Database,
  membership: ActiveMembership,
  operation: SyncPushOperation,
): Promise<SyncOpResult> {
  assertCanEditBreeding(membership);
  const [existing] = await tx
    .select()
    .from(breedingEvents)
    .where(
      and(
        eq(breedingEvents.id, operation.entityId),
        eq(breedingEvents.farmId, membership.farmId),
      ),
    )
    .limit(1);

  if (operation.op === "delete") {
    if (!existing || existing.deletedAt || existing.voidedAt) {
      reject(operation, "not_found", "Breeding event not found");
    }
    assertVersion(
      operation,
      existing.version,
      "breeding_event",
      serializeBreedingEvent(existing),
    );
    const nextVersion = existing.version + 1;
    const now = new Date();
    const [updated] = await tx
      .update(breedingEvents)
      .set({
        voidedAt: now,
        deletedAt: now,
        version: nextVersion,
        updatedBy: membership.userId,
        updatedAt: now,
      })
      .where(eq(breedingEvents.id, existing.id))
      .returning();
    const record = serializeBreedingEvent(updated!);
    await logChange(
      tx,
      membership.farmId,
      "breeding_event",
      existing.id,
      "delete",
      nextVersion,
      record,
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "breeding_event",
      entityId: existing.id,
      version: nextVersion,
      deleted: true,
      record,
    };
  }

  const payload = operation.payload ?? {};
  const eventType = asRequiredString(payload.eventType, "eventType").toUpperCase();
  if (!(BREEDING_TYPES as readonly string[]).includes(eventType)) {
    throw badRequest("eventType is invalid");
  }
  const cattleId = asRequiredString(payload.cattleId, "cattleId");
  const [c] = await tx
    .select({ id: cattle.id })
    .from(cattle)
    .where(
      and(
        eq(cattle.id, cattleId),
        eq(cattle.farmId, membership.farmId),
        isNull(cattle.deletedAt),
      ),
    )
    .limit(1);
  if (!c) reject(operation, "cattle_not_found", "Cattle not found");

  const eventDate = asDateString(payload.eventDate, "eventDate");
  const prefs = await loadPrefs(tx, membership.farmId);

  let expectedCalving =
    asOptionalDate(payload.expectedCalvingDate, "expectedCalvingDate");
  let pregnancyCheck =
    asOptionalDate(payload.pregnancyCheckDueDate, "pregnancyCheckDueDate");

  if (eventType === "INSEMINATION" || eventType === "MATING") {
    if (!expectedCalving) {
      expectedCalving = expectedCalvingDate(eventDate, prefs.gestationDays);
    }
    if (!pregnancyCheck) {
      pregnancyCheck = pregnancyCheckDueDate(
        eventDate,
        prefs.pregnancyCheckDays,
      );
    }
  }

  const fields = {
    cattleId,
    eventType,
    eventDate,
    method: asOptionalString(payload.method),
    sireOrSemenId: asOptionalString(payload.sireOrSemenId),
    result: asOptionalString(payload.result),
    expectedCalvingDate: expectedCalving,
    pregnancyCheckDueDate: pregnancyCheck,
    calfTag: asOptionalString(payload.calfTag),
    calfGender: asOptionalString(payload.calfGender),
    notes: asOptionalString(payload.notes),
  };

  if (!existing) {
    const [created] = await tx
      .insert(breedingEvents)
      .values({
        id: operation.entityId,
        farmId: membership.farmId,
        ...fields,
        version: 1,
        createdBy: membership.userId,
        updatedBy: membership.userId,
      })
      .returning();
    const record = serializeBreedingEvent(created!);
    await logChange(
      tx,
      membership.farmId,
      "breeding_event",
      created!.id,
      "upsert",
      1,
      record,
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "breeding_event",
      entityId: created!.id,
      version: 1,
      deleted: false,
      record,
    };
  }

  assertVersion(
    operation,
    existing.version,
    "breeding_event",
    serializeBreedingEvent(existing),
  );
  const nextVersion = existing.version + 1;
  const [updated] = await tx
    .update(breedingEvents)
    .set({
      ...fields,
      version: nextVersion,
      updatedBy: membership.userId,
      updatedAt: new Date(),
      voidedAt: null,
      deletedAt: null,
    })
    .where(eq(breedingEvents.id, existing.id))
    .returning();
  const record = serializeBreedingEvent(updated!);
  await logChange(
    tx,
    membership.farmId,
    "breeding_event",
    existing.id,
    "upsert",
    nextVersion,
    record,
  );
  return {
    operationId: operation.operationId,
    status: "applied",
    entityType: "breeding_event",
    entityId: existing.id,
    version: nextVersion,
    deleted: false,
    record,
  };
}
