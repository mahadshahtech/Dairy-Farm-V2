import { and, eq, inArray, isNull, ne, sql } from "drizzle-orm";
import type { Database } from "../db/client.js";
import {
  MAX_PRODUCTION_LITRES_PER_SESSION,
  cattle,
  milkProductions,
  syncChangeLog,
} from "../db/schema/index.js";
import { badRequest } from "../lib/http-error.js";
import { d, parseMoneyString, parseVolumeString } from "../lib/money.js";
import type { ActiveMembership } from "./membership-guard.js";
import {
  assertCanEditCattle,
  assertCanEditProduction,
} from "./membership-guard.js";
import { serializeCattle, serializeMilkProduction } from "./sync-serializers.js";
import {
  SyncOpError,
  type SyncOpResult,
  type SyncPushOperation,
} from "./sync-types.js";

const CATTLE_STATUSES = [
  "ACTIVE",
  "DRY",
  "SOLD",
  "DECEASED",
  "ARCHIVED",
] as const;
const GENDERS = ["FEMALE", "MALE", "UNKNOWN"] as const;
const SESSIONS = ["MORNING", "AFTERNOON", "EVENING"] as const;

function asOptionalString(value: unknown): string | null {
  if (value == null) return null;
  if (typeof value !== "string") return null;
  const trimmed = value.trim();
  return trimmed.length === 0 ? null : trimmed;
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
  entityType: "cattle" | "milk_production",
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
      message:
        operation.expectedVersion == null
          ? "expectedVersion is required when updating an existing record"
          : "Expected version does not match server version",
      serverVersion: existingVersion,
      serverRecord,
    });
  }
}

async function logChange(
  tx: Database,
  farmId: string,
  entityType: "cattle" | "milk_production",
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

function parseStatus(value: unknown): (typeof CATTLE_STATUSES)[number] {
  const raw = asRequiredString(value ?? "ACTIVE", "status").toUpperCase();
  if (!(CATTLE_STATUSES as readonly string[]).includes(raw)) {
    throw badRequest("status is invalid");
  }
  return raw as (typeof CATTLE_STATUSES)[number];
}

function parseGender(value: unknown): (typeof GENDERS)[number] {
  const raw = asRequiredString(value ?? "FEMALE", "gender").toUpperCase();
  if (!(GENDERS as readonly string[]).includes(raw)) {
    throw badRequest("gender is invalid");
  }
  return raw as (typeof GENDERS)[number];
}

function parseSession(value: unknown): (typeof SESSIONS)[number] {
  const raw = asRequiredString(value, "session").toUpperCase();
  if (!(SESSIONS as readonly string[]).includes(raw)) {
    throw badRequest("session must be MORNING, AFTERNOON, or EVENING");
  }
  return raw as (typeof SESSIONS)[number];
}

function parseProductionLitres(value: unknown): string {
  const litres = parseVolumeString(value, "litres");
  if (d(litres).gt(MAX_PRODUCTION_LITRES_PER_SESSION)) {
    throw badRequest(
      `litres must be ≤ ${MAX_PRODUCTION_LITRES_PER_SESSION} per session`,
    );
  }
  return litres;
}

export async function applyCattle(
  tx: Database,
  membership: ActiveMembership,
  operation: SyncPushOperation,
): Promise<SyncOpResult> {
  assertCanEditCattle(membership);
  const [existing] = await tx
    .select()
    .from(cattle)
    .where(
      and(eq(cattle.id, operation.entityId), eq(cattle.farmId, membership.farmId)),
    )
    .limit(1);

  if (operation.op === "delete") {
    if (!existing || existing.deletedAt) {
      reject(operation, "not_found", "Cattle not found");
    }
    assertVersion(
      operation,
      existing.version,
      "cattle",
      serializeCattle(existing),
    );
    const nextVersion = existing.version + 1;
    const now = new Date();
    const [updated] = await tx
      .update(cattle)
      .set({
        status: "ARCHIVED",
        archivedAt: existing.archivedAt ?? now,
        deletedAt: now,
        version: nextVersion,
        updatedBy: membership.userId,
        updatedAt: now,
      })
      .where(eq(cattle.id, existing.id))
      .returning();
    const record = serializeCattle(updated!);
    await logChange(
      tx,
      membership.farmId,
      "cattle",
      existing.id,
      "delete",
      nextVersion,
      record,
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "cattle",
      entityId: existing.id,
      version: nextVersion,
      deleted: true,
      record,
    };
  }

  const payload = operation.payload ?? {};
  const tag = asRequiredString(payload.tag, "tag");
  const status = parseStatus(payload.status);
  const gender = parseGender(payload.gender);

  const duplicate = await tx
    .select({ id: cattle.id })
    .from(cattle)
    .where(
      and(
        eq(cattle.farmId, membership.farmId),
        eq(cattle.tag, tag),
        isNull(cattle.deletedAt),
        inArray(cattle.status, ["ACTIVE", "DRY"]),
        existing ? ne(cattle.id, existing.id) : sql`true`,
      ),
    )
    .limit(1);
  if (duplicate.length > 0) {
    reject(
      operation,
      "duplicate_tag",
      "An active cattle record with this tag already exists on this farm",
    );
  }

  let acquisitionCost: string | null = null;
  if (payload.acquisitionCost != null && payload.acquisitionCost !== "") {
    acquisitionCost = parseMoneyString(payload.acquisitionCost, "acquisitionCost");
  }
  let estimatedAgeYears: string | null = null;
  if (payload.estimatedAgeYears != null && payload.estimatedAgeYears !== "") {
    try {
      const age = d(payload.estimatedAgeYears as string | number);
      if (!age.isFinite() || age.lt(0) || age.gt(40)) {
        throw new Error("range");
      }
      estimatedAgeYears = age.toFixed(1);
    } catch {
      throw badRequest("estimatedAgeYears is invalid");
    }
  }
  let weightKg: string | null = null;
  if (payload.weightKg != null && payload.weightKg !== "") {
    try {
      const w = d(payload.weightKg as string | number);
      if (!w.isFinite() || w.lte(0) || w.gt(2000)) {
        throw new Error("range");
      }
      weightKg = w.toFixed(2);
    } catch {
      throw badRequest("weightKg is invalid");
    }
  }

  const fields = {
    tag,
    name: asOptionalString(payload.name),
    animalType: asOptionalString(payload.animalType) ?? "COW",
    breed: asOptionalString(payload.breed),
    dateOfBirth: asOptionalDate(payload.dateOfBirth, "dateOfBirth"),
    estimatedAgeYears,
    acquisitionDate: asOptionalDate(payload.acquisitionDate, "acquisitionDate"),
    acquisitionCost,
    gender,
    lactationStatus: asOptionalString(payload.lactationStatus),
    productionStatus: asOptionalString(payload.productionStatus),
    weightKg,
    notes: asOptionalString(payload.notes),
    identificationDetails: asOptionalString(payload.identificationDetails),
    status,
    photoObjectKey: asOptionalString(payload.photoObjectKey),
    photoContentType: asOptionalString(payload.photoContentType),
    archivedAt:
      status === "ARCHIVED" || status === "SOLD" || status === "DECEASED"
        ? (existing?.archivedAt ?? new Date())
        : null,
  };

  if (!existing) {
    const [created] = await tx
      .insert(cattle)
      .values({
        id: operation.entityId,
        farmId: membership.farmId,
        ...fields,
        version: 1,
        createdBy: membership.userId,
        updatedBy: membership.userId,
      })
      .returning();
    const record = serializeCattle(created!);
    await logChange(
      tx,
      membership.farmId,
      "cattle",
      created!.id,
      "upsert",
      1,
      record,
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "cattle",
      entityId: created!.id,
      version: 1,
      deleted: false,
      record,
    };
  }

  assertVersion(
    operation,
    existing.version,
    "cattle",
    serializeCattle(existing),
  );
  const nextVersion = existing.version + 1;
  const [updated] = await tx
    .update(cattle)
    .set({
      ...fields,
      version: nextVersion,
      updatedBy: membership.userId,
      updatedAt: new Date(),
      deletedAt: null,
    })
    .where(eq(cattle.id, existing.id))
    .returning();
  const record = serializeCattle(updated!);
  await logChange(
    tx,
    membership.farmId,
    "cattle",
    existing.id,
    "upsert",
    nextVersion,
    record,
  );
  return {
    operationId: operation.operationId,
    status: "applied",
    entityType: "cattle",
    entityId: existing.id,
    version: nextVersion,
    deleted: false,
    record,
  };
}

export async function applyMilkProduction(
  tx: Database,
  membership: ActiveMembership,
  operation: SyncPushOperation,
): Promise<SyncOpResult> {
  assertCanEditProduction(membership);
  const [existing] = await tx
    .select()
    .from(milkProductions)
    .where(
      and(
        eq(milkProductions.id, operation.entityId),
        eq(milkProductions.farmId, membership.farmId),
      ),
    )
    .limit(1);

  if (operation.op === "delete") {
    if (!existing || existing.deletedAt || existing.voidedAt) {
      reject(operation, "not_found", "Production entry not found");
    }
    assertVersion(
      operation,
      existing.version,
      "milk_production",
      serializeMilkProduction(existing),
    );
    const nextVersion = existing.version + 1;
    const now = new Date();
    const [updated] = await tx
      .update(milkProductions)
      .set({
        voidedAt: now,
        deletedAt: now,
        version: nextVersion,
        updatedBy: membership.userId,
        updatedAt: now,
      })
      .where(eq(milkProductions.id, existing.id))
      .returning();
    const record = serializeMilkProduction(updated!);
    await logChange(
      tx,
      membership.farmId,
      "milk_production",
      existing.id,
      "delete",
      nextVersion,
      record,
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "milk_production",
      entityId: existing.id,
      version: nextVersion,
      deleted: true,
      record,
    };
  }

  const payload = operation.payload ?? {};
  const cattleId = asRequiredString(payload.cattleId, "cattleId");
  const productionDate = asDateString(payload.productionDate, "productionDate");
  const session = parseSession(payload.session);
  const litres = parseProductionLitres(payload.litres);
  const notes = asOptionalString(payload.notes);

  const [animal] = await tx
    .select()
    .from(cattle)
    .where(
      and(
        eq(cattle.id, cattleId),
        eq(cattle.farmId, membership.farmId),
        isNull(cattle.deletedAt),
      ),
    )
    .limit(1);
  if (!animal) {
    reject(operation, "cattle_not_found", "Cattle not found on this farm");
  }

  if (!existing) {
    if (animal.status === "SOLD" || animal.status === "DECEASED" || animal.status === "ARCHIVED") {
      reject(
        operation,
        "cattle_inactive",
        `Cannot record production for ${animal.status.toLowerCase()} cattle`,
      );
    }
  }

  const [conflict] = await tx
    .select()
    .from(milkProductions)
    .where(
      and(
        eq(milkProductions.farmId, membership.farmId),
        eq(milkProductions.cattleId, cattleId),
        eq(milkProductions.productionDate, productionDate),
        eq(milkProductions.session, session),
        isNull(milkProductions.voidedAt),
        isNull(milkProductions.deletedAt),
        existing ? ne(milkProductions.id, existing.id) : sql`true`,
      ),
    )
    .limit(1);

  if (conflict) {
    throw new SyncOpError({
      operationId: operation.operationId,
      status: "conflict",
      entityType: "milk_production",
      entityId: operation.entityId,
      code: "duplicate_session",
      message:
        "A production entry already exists for this animal, date, and session — resolve manually (entries are not auto-merged)",
      serverVersion: conflict.version,
      serverRecord: serializeMilkProduction(conflict),
    });
  }

  if (!existing) {
    const [created] = await tx
      .insert(milkProductions)
      .values({
        id: operation.entityId,
        farmId: membership.farmId,
        cattleId,
        productionDate,
        session,
        litres,
        notes,
        version: 1,
        createdBy: membership.userId,
        updatedBy: membership.userId,
      })
      .returning();
    const record = serializeMilkProduction(created!);
    await logChange(
      tx,
      membership.farmId,
      "milk_production",
      created!.id,
      "upsert",
      1,
      record,
    );
    return {
      operationId: operation.operationId,
      status: "applied",
      entityType: "milk_production",
      entityId: created!.id,
      version: 1,
      deleted: false,
      record,
    };
  }

  assertVersion(
    operation,
    existing.version,
    "milk_production",
    serializeMilkProduction(existing),
  );
  const nextVersion = existing.version + 1;
  const [updated] = await tx
    .update(milkProductions)
    .set({
      cattleId,
      productionDate,
      session,
      litres,
      notes,
      version: nextVersion,
      updatedBy: membership.userId,
      updatedAt: new Date(),
      voidedAt: null,
      deletedAt: null,
    })
    .where(eq(milkProductions.id, existing.id))
    .returning();
  const record = serializeMilkProduction(updated!);
  await logChange(
    tx,
    membership.farmId,
    "milk_production",
    existing.id,
    "upsert",
    nextVersion,
    record,
  );
  return {
    operationId: operation.operationId,
    status: "applied",
    entityType: "milk_production",
    entityId: existing.id,
    version: nextVersion,
    deleted: false,
    record,
  };
}
