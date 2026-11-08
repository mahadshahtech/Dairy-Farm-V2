import { and, asc, desc, eq, gte, isNull, lte, sql } from "drizzle-orm";
import { access, mkdir, readFile, writeFile } from "node:fs/promises";
import path from "node:path";
import { constants as fsConstants } from "node:fs";
import type { Database } from "../db/client.js";
import {
  cattle,
  farms,
  milkProductions,
  milkSales,
} from "../db/schema/index.js";
import { badRequest, notFound } from "../lib/http-error.js";
import { farmLocalDate, monthRange } from "../lib/farm-dates.js";
import { d, volume3 } from "../lib/money.js";
import { requireActiveMembership } from "./membership-guard.js";
import {
  assertCanEditCattle,
  assertCanViewCattle,
  assertCanViewProduction,
} from "./permissions.js";
import {
  serializeCattle,
  serializeMilkProduction,
} from "./sync-serializers.js";

function assertYmd(value: string, field: string) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) {
    throw badRequest(`${field} must be YYYY-MM-DD`);
  }
}

export class CattleService {
  constructor(
    private readonly db: Database,
    private readonly photoUploadRoot = path.join(
      process.cwd(),
      process.env.UPLOAD_ROOT ?? "uploads",
      "cattle-photos",
    ),
  ) {}

  private async authorizeView(params: {
    userId: string;
    farmId: string;
    membershipId: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewCattle(membership);
    return membership;
  }

  private async authorizeProductionView(params: {
    userId: string;
    farmId: string;
    membershipId: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewProduction(membership);
    return membership;
  }

  async listCattle(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    status?: string;
    q?: string;
    includeArchived?: boolean;
  }) {
    await this.authorizeView(params);
    const conditions = [
      eq(cattle.farmId, params.farmId),
      isNull(cattle.deletedAt),
    ];
    if (params.status) {
      conditions.push(eq(cattle.status, params.status as never));
    } else if (!params.includeArchived) {
      conditions.push(
        sql`${cattle.status} not in ('ARCHIVED')`,
      );
    }
    let rows = await this.db
      .select()
      .from(cattle)
      .where(and(...conditions))
      .orderBy(asc(cattle.tag));
    if (params.q?.trim()) {
      const q = params.q.trim().toLowerCase();
      rows = rows.filter(
        (r) =>
          r.tag.toLowerCase().includes(q) ||
          (r.name?.toLowerCase().includes(q) ?? false) ||
          (r.breed?.toLowerCase().includes(q) ?? false),
      );
    }
    return { cattle: rows.map(serializeCattle) };
  }

  async getCattle(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    cattleId: string;
  }) {
    await this.authorizeView(params);
    const [row] = await this.db
      .select()
      .from(cattle)
      .where(
        and(
          eq(cattle.id, params.cattleId),
          eq(cattle.farmId, params.farmId),
          isNull(cattle.deletedAt),
        ),
      )
      .limit(1);
    if (!row) throw badRequest("Cattle not found");
    return { cattle: serializeCattle(row) };
  }

  async listProductionForCattle(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    cattleId: string;
    fromDate?: string;
    toDate?: string;
  }) {
    await this.authorizeProductionView(params);
    const conditions = [
      eq(milkProductions.farmId, params.farmId),
      eq(milkProductions.cattleId, params.cattleId),
      isNull(milkProductions.voidedAt),
      isNull(milkProductions.deletedAt),
    ];
    if (params.fromDate) {
      assertYmd(params.fromDate, "fromDate");
      conditions.push(gte(milkProductions.productionDate, params.fromDate));
    }
    if (params.toDate) {
      assertYmd(params.toDate, "toDate");
      conditions.push(lte(milkProductions.productionDate, params.toDate));
    }
    const rows = await this.db
      .select()
      .from(milkProductions)
      .where(and(...conditions))
      .orderBy(desc(milkProductions.productionDate), asc(milkProductions.session));
    return { productions: rows.map(serializeMilkProduction) };
  }

  async dailyProduction(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    date?: string;
  }) {
    await this.authorizeProductionView(params);
    const timezone = await this.farmTimezone(params.farmId);
    const date = params.date ?? farmLocalDate(timezone);
    assertYmd(date, "date");
    const rows = await this.db
      .select({
        session: milkProductions.session,
        litres: sql<string>`coalesce(sum(${milkProductions.litres}), 0)`,
        entryCount: sql<number>`count(*)::int`,
      })
      .from(milkProductions)
      .where(
        and(
          eq(milkProductions.farmId, params.farmId),
          eq(milkProductions.productionDate, date),
          isNull(milkProductions.voidedAt),
          isNull(milkProductions.deletedAt),
        ),
      )
      .groupBy(milkProductions.session);

    const bySession = {
      MORNING: "0.000",
      AFTERNOON: "0.000",
      EVENING: "0.000",
    } as Record<string, string>;
    let total = d(0);
    let entries = 0;
    for (const r of rows) {
      bySession[r.session] = volume3(r.litres);
      total = total.plus(d(r.litres));
      entries += r.entryCount;
    }
    return {
      date,
      timezone,
      totalLitres: volume3(total),
      entryCount: entries,
      bySession,
      note: "Totals from valid production rows only. Animals without entries are omitted (not treated as zero).",
    };
  }

  async monthlyProduction(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    yearMonth?: string;
  }) {
    await this.authorizeProductionView(params);
    const timezone = await this.farmTimezone(params.farmId);
    const today = farmLocalDate(timezone);
    const ym = params.yearMonth ?? today.slice(0, 7);
    const range = monthRange(ym);
    const core = await this.sumProduction(params.farmId, range.fromDate, range.toDate);
    const daysWithData = await this.db
      .select({
        n: sql<number>`count(distinct ${milkProductions.productionDate})::int`,
      })
      .from(milkProductions)
      .where(
        and(
          eq(milkProductions.farmId, params.farmId),
          isNull(milkProductions.voidedAt),
          isNull(milkProductions.deletedAt),
          gte(milkProductions.productionDate, range.fromDate),
          lte(milkProductions.productionDate, range.toDate),
        ),
      );
    const dayCount = daysWithData[0]?.n ?? 0;
    const avgDaily =
      dayCount > 0 ? volume3(d(core.totalLitres).div(dayCount)) : null;
    return {
      yearMonth: ym,
      ...range,
      timezone,
      totalLitres: core.totalLitres,
      entryCount: core.entryCount,
      daysWithRecordedProduction: dayCount,
      averageDailyProduction: avgDaily,
      note: "Average daily uses only days that have at least one valid production entry.",
    };
  }

  async analytics(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    fromDate?: string;
    toDate?: string;
    yearMonth?: string;
  }) {
    await this.authorizeProductionView(params);
    const timezone = await this.farmTimezone(params.farmId);
    const today = farmLocalDate(timezone);
    let fromDate: string;
    let toDate: string;
    if (params.yearMonth) {
      const r = monthRange(params.yearMonth);
      fromDate = r.fromDate;
      toDate = r.toDate;
    } else if (params.fromDate && params.toDate) {
      assertYmd(params.fromDate, "fromDate");
      assertYmd(params.toDate, "toDate");
      fromDate = params.fromDate;
      toDate = params.toDate;
    } else {
      const r = monthRange(today.slice(0, 7));
      fromDate = r.fromDate;
      toDate = r.toDate;
    }

    const perAnimal = await this.db
      .select({
        cattleId: milkProductions.cattleId,
        tag: cattle.tag,
        name: cattle.name,
        totalLitres: sql<string>`coalesce(sum(${milkProductions.litres}), 0)`,
        entryCount: sql<number>`count(*)::int`,
        daysRecorded: sql<number>`count(distinct ${milkProductions.productionDate})::int`,
      })
      .from(milkProductions)
      .innerJoin(cattle, eq(cattle.id, milkProductions.cattleId))
      .where(
        and(
          eq(milkProductions.farmId, params.farmId),
          isNull(milkProductions.voidedAt),
          isNull(milkProductions.deletedAt),
          gte(milkProductions.productionDate, fromDate),
          lte(milkProductions.productionDate, toDate),
        ),
      )
      .groupBy(milkProductions.cattleId, cattle.tag, cattle.name)
      .orderBy(desc(sql`sum(${milkProductions.litres})`));

    const animals = perAnimal.map((r) => ({
      cattleId: r.cattleId,
      tag: r.tag,
      name: r.name,
      totalLitres: volume3(r.totalLitres),
      entryCount: r.entryCount,
      daysRecorded: r.daysRecorded,
    }));

    const sessionRows = await this.db
      .select({
        session: milkProductions.session,
        litres: sql<string>`coalesce(sum(${milkProductions.litres}), 0)`,
      })
      .from(milkProductions)
      .where(
        and(
          eq(milkProductions.farmId, params.farmId),
          isNull(milkProductions.voidedAt),
          isNull(milkProductions.deletedAt),
          gte(milkProductions.productionDate, fromDate),
          lte(milkProductions.productionDate, toDate),
        ),
      )
      .groupBy(milkProductions.session);

    const bySession: Record<string, string> = {
      MORNING: "0.000",
      AFTERNOON: "0.000",
      EVENING: "0.000",
    };
    for (const r of sessionRows) {
      bySession[r.session] = volume3(r.litres);
    }

    const totalLitres = volume3(
      animals.reduce((acc, a) => acc.plus(d(a.totalLitres)), d(0)),
    );

    const [activeMilking] = await this.db
      .select({ n: sql<number>`count(*)::int` })
      .from(cattle)
      .where(
        and(
          eq(cattle.farmId, params.farmId),
          isNull(cattle.deletedAt),
          eq(cattle.status, "ACTIVE"),
        ),
      );

    const trendDays = await this.db
      .select({
        productionDate: milkProductions.productionDate,
        litres: sql<string>`coalesce(sum(${milkProductions.litres}), 0)`,
      })
      .from(milkProductions)
      .where(
        and(
          eq(milkProductions.farmId, params.farmId),
          isNull(milkProductions.voidedAt),
          isNull(milkProductions.deletedAt),
          gte(milkProductions.productionDate, fromDate),
          lte(milkProductions.productionDate, toDate),
        ),
      )
      .groupBy(milkProductions.productionDate)
      .orderBy(asc(milkProductions.productionDate));

    const sales = await this.sumSales(params.farmId, fromDate, toDate);
    const unreconciledVolume = volume3(
      d(totalLitres).minus(d(sales.litresSold)),
    );

    return {
      fromDate,
      toDate,
      timezone,
      totalLitresProduced: totalLitres,
      litresSold: sales.litresSold,
      unreconciledVolume,
      unreconciledLabel:
        "Unreconciled volume (produced − sold). Not automatically wastage or inventory.",
      bySession,
      activeMilkingCattleCount: activeMilking?.n ?? 0,
      animalsWithProduction: animals.length,
      highestProducers: animals.slice(0, 5),
      lowestProducers: [...animals].reverse().slice(0, 5),
      perAnimal: animals,
      dailyTrend: trendDays.map((t) => ({
        date: t.productionDate,
        litresProduced: volume3(t.litres),
      })),
      notes: [
        "Animals with no production entries in the period are omitted from rankings (missing ≠ zero).",
        "Daily production dates use the farm calendar date stored on each entry; changing device timezone does not rewrite historical dates.",
      ],
    };
  }

  private async farmTimezone(farmId: string): Promise<string> {
    const [farm] = await this.db
      .select({ timezone: farms.timezone })
      .from(farms)
      .where(eq(farms.id, farmId))
      .limit(1);
    return farm?.timezone ?? "Asia/Karachi";
  }

  private async sumProduction(
    farmId: string,
    fromDate: string,
    toDate: string,
  ) {
    const [row] = await this.db
      .select({
        totalLitres: sql<string>`coalesce(sum(${milkProductions.litres}), 0)`,
        entryCount: sql<number>`count(*)::int`,
      })
      .from(milkProductions)
      .where(
        and(
          eq(milkProductions.farmId, farmId),
          isNull(milkProductions.voidedAt),
          isNull(milkProductions.deletedAt),
          gte(milkProductions.productionDate, fromDate),
          lte(milkProductions.productionDate, toDate),
        ),
      );
    return {
      totalLitres: volume3(row?.totalLitres ?? "0"),
      entryCount: row?.entryCount ?? 0,
    };
  }

  private async sumSales(farmId: string, fromDate: string, toDate: string) {
    const [row] = await this.db
      .select({
        litres: sql<string>`coalesce(sum(${milkSales.litres}), 0)`,
      })
      .from(milkSales)
      .where(
        and(
          eq(milkSales.farmId, farmId),
          isNull(milkSales.voidedAt),
          isNull(milkSales.deletedAt),
          gte(milkSales.saleDate, fromDate),
          lte(milkSales.saleDate, toDate),
        ),
      );
    return { litresSold: volume3(row?.litres ?? "0") };
  }

  /**
   * Stores cattle photo after the cattle row exists on the server.
   * Never marks uploaded without writing the object and bumping version.
   */
  async uploadPhoto(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    cattleId: string;
    contentType: string;
    dataBase64: string;
    expectedVersion: number;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanEditCattle(membership);
    if (!params.contentType.startsWith("image/")) {
      throw badRequest("Only image photos are supported");
    }
    let buffer: Buffer;
    try {
      buffer = Buffer.from(params.dataBase64, "base64");
    } catch {
      throw badRequest("Invalid photo payload");
    }
    if (buffer.length === 0 || buffer.length > 5 * 1024 * 1024) {
      throw badRequest("Photo must be between 1 byte and 5MB");
    }

    const [existing] = await this.db
      .select()
      .from(cattle)
      .where(
        and(
          eq(cattle.id, params.cattleId),
          eq(cattle.farmId, membership.farmId),
        ),
      )
      .limit(1);
    if (!existing || existing.deletedAt) throw notFound("Cattle not found");
    if (existing.version !== params.expectedVersion) {
      throw badRequest(
        "expectedVersion does not match server version",
        "version_conflict",
      );
    }

    const ext =
      params.contentType === "image/png"
        ? "png"
        : params.contentType === "image/webp"
          ? "webp"
          : "jpg";
    const objectKey = `${membership.farmId}/${params.cattleId}.${ext}`;
    await mkdir(path.join(this.photoUploadRoot, membership.farmId), {
      recursive: true,
    });
    await writeFile(path.join(this.photoUploadRoot, objectKey), buffer);

    const nextVersion = existing.version + 1;
    const now = new Date();
    const [updated] = await this.db
      .update(cattle)
      .set({
        photoObjectKey: objectKey,
        photoContentType: params.contentType,
        version: nextVersion,
        updatedAt: now,
        updatedBy: membership.userId,
      })
      .where(eq(cattle.id, existing.id))
      .returning();

    const { syncChangeLog } = await import("../db/schema/index.js");
    await this.db.insert(syncChangeLog).values({
      farmId: membership.farmId,
      entityType: "cattle",
      entityId: updated!.id,
      operation: "upsert",
      version: nextVersion,
      payload: serializeCattle(updated!),
    });

    return { cattle: serializeCattle(updated!) };
  }

  /**
   * Serves a farm-scoped cattle photo. Requires auth + cattle view permission.
   * Does not expose paths outside the farm upload root.
   */
  async getPhoto(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    cattleId: string;
  }): Promise<{ contentType: string; buffer: Buffer }> {
    const membership = await this.authorizeView(params);
    const [existing] = await this.db
      .select()
      .from(cattle)
      .where(
        and(
          eq(cattle.id, params.cattleId),
          eq(cattle.farmId, membership.farmId),
        ),
      )
      .limit(1);
    if (!existing || existing.deletedAt) throw notFound("Cattle not found");
    if (!existing.photoObjectKey) throw notFound("Photo not found");

    const objectKey = existing.photoObjectKey;
    if (
      objectKey.includes("..") ||
      !objectKey.startsWith(`${membership.farmId}/`)
    ) {
      throw notFound("Photo not found");
    }
    const fullPath = path.join(this.photoUploadRoot, objectKey);
    try {
      await access(fullPath, fsConstants.R_OK);
    } catch {
      throw notFound("Photo file missing");
    }
    const buffer = await readFile(fullPath);
    return {
      contentType: existing.photoContentType ?? "image/jpeg",
      buffer,
    };
  }
}
