import { and, eq, gte, isNull, lte, sql } from "drizzle-orm";
import type { Database } from "../db/client.js";
import {
  breedingEvents,
  cattle,
  farmAlertPreferences,
  farmAlertStates,
  healthEvents,
  milkProductions,
} from "../db/schema/index.js";
import {
  DEFAULT_GESTATION_DAYS,
  DEFAULT_PREGNANCY_CHECK_DAYS,
} from "../db/schema/care.js";
import { addCalendarDays } from "../lib/breeding-dates.js";
import { farmLocalDate } from "../lib/farm-dates.js";
import { d, volume3 } from "../lib/money.js";
import { requireActiveMembership } from "./membership-guard.js";
import { assertCanViewCattle } from "./permissions.js";

export type ComputedAlert = {
  alertKey: string;
  type: string;
  severity: "INFO" | "WARNING" | "URGENT";
  title: string;
  message: string;
  dueDate: string | null;
  cattleId: string | null;
  cattleTag: string | null;
  actionLabel: string;
  status: string;
  /** Not a veterinary diagnosis — operational reminder only. */
  disclaimer: string;
};

const DISCLAIMER =
  "Operational reminder derived from farm records — not a veterinary diagnosis.";

export class AlertService {
  constructor(private readonly db: Database) {}

  async getPreferences(params: {
    userId: string;
    farmId: string;
    membershipId: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewCattle(membership);
    return this.loadOrCreatePrefs(params.farmId, params.userId);
  }

  async updatePreferences(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    patch: Partial<{
      gestationDays: number;
      pregnancyCheckDaysAfterBreeding: number;
      heatCycleDays: number;
      vaccinationLeadDays: number;
      followUpLeadDays: number;
      calvingLeadDays: number;
      productionDropThreshold: string;
      missingProductionLookbackDays: number;
      alertsEnabled: boolean;
    }>;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    if (membership.role !== "OWNER" && membership.role !== "MANAGER") {
      const { forbidden } = await import("../lib/http-error.js");
      throw forbidden("Only Owner/Manager may change alert preferences");
    }
    await this.loadOrCreatePrefs(params.farmId, params.userId);
    const [updated] = await this.db
      .update(farmAlertPreferences)
      .set({
        ...params.patch,
        updatedAt: new Date(),
        updatedBy: params.userId,
      })
      .where(eq(farmAlertPreferences.farmId, params.farmId))
      .returning();
    return updated;
  }

  async listAlerts(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    includeDismissed?: boolean;
  }): Promise<{ alerts: ComputedAlert[]; preferences: unknown }> {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewCattle(membership);
    const prefs = await this.loadOrCreatePrefs(params.farmId, params.userId);
    if (!prefs.alertsEnabled) {
      return { alerts: [], preferences: prefs };
    }

    const { farms } = await import("../db/schema/index.js");
    const [farmRow] = await this.db
      .select({ timezone: farms.timezone })
      .from(farms)
      .where(eq(farms.id, params.farmId))
      .limit(1);
    const today = farmLocalDate(farmRow?.timezone ?? "Asia/Karachi");

    const computed = await this.computeAlerts(params.farmId, today, prefs);
    const states = await this.db
      .select()
      .from(farmAlertStates)
      .where(eq(farmAlertStates.farmId, params.farmId));
    const stateMap = new Map(states.map((s) => [s.alertKey, s]));

    const alerts = computed
      .map((a) => {
        const st = stateMap.get(a.alertKey);
        return {
          ...a,
          status: st?.status ?? "UNREAD",
        };
      })
      .filter((a) => params.includeDismissed || a.status !== "DISMISSED");

    // Deduplicate by alertKey (already unique in compute)
    return { alerts, preferences: prefs };
  }

  async setAlertStatus(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    alertKey: string;
    status: "UNREAD" | "READ" | "DISMISSED";
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanViewCattle(membership);
    const now = new Date();
    const [existing] = await this.db
      .select()
      .from(farmAlertStates)
      .where(
        and(
          eq(farmAlertStates.farmId, params.farmId),
          eq(farmAlertStates.alertKey, params.alertKey),
        ),
      )
      .limit(1);

    if (!existing) {
      await this.db.insert(farmAlertStates).values({
        id: crypto.randomUUID(),
        farmId: params.farmId,
        alertKey: params.alertKey,
        status: params.status,
        readAt: params.status === "READ" || params.status === "DISMISSED" ? now : null,
        dismissedAt: params.status === "DISMISSED" ? now : null,
        version: 1,
        updatedAt: now,
      });
    } else {
      await this.db
        .update(farmAlertStates)
        .set({
          status: params.status,
          readAt:
            params.status === "READ" || params.status === "DISMISSED"
              ? now
              : existing.readAt,
          dismissedAt: params.status === "DISMISSED" ? now : null,
          version: existing.version + 1,
          updatedAt: now,
        })
        .where(eq(farmAlertStates.id, existing.id));
    }
    return { ok: true };
  }

  private async loadOrCreatePrefs(farmId: string, userId: string) {
    const [existing] = await this.db
      .select()
      .from(farmAlertPreferences)
      .where(eq(farmAlertPreferences.farmId, farmId))
      .limit(1);
    if (existing) return existing;
    const [created] = await this.db
      .insert(farmAlertPreferences)
      .values({
        farmId,
        gestationDays: DEFAULT_GESTATION_DAYS,
        pregnancyCheckDaysAfterBreeding: DEFAULT_PREGNANCY_CHECK_DAYS,
        updatedBy: userId,
      })
      .returning();
    return created!;
  }

  private async computeAlerts(
    farmId: string,
    today: string,
    prefs: typeof farmAlertPreferences.$inferSelect,
  ): Promise<Omit<ComputedAlert, "status">[]> {
    const out: Omit<ComputedAlert, "status">[] = [];
    const animals = await this.db
      .select()
      .from(cattle)
      .where(and(eq(cattle.farmId, farmId), isNull(cattle.deletedAt)));
    const tagOf = (id: string) =>
      animals.find((a) => a.id === id)?.tag ?? null;

    // Vaccination / follow-up due
    const health = await this.db
      .select()
      .from(healthEvents)
      .where(
        and(
          eq(healthEvents.farmId, farmId),
          isNull(healthEvents.voidedAt),
          isNull(healthEvents.deletedAt),
        ),
      );

    for (const h of health) {
      if (h.nextDueDate) {
        const lead = addCalendarDays(today, prefs.vaccinationLeadDays);
        if (h.nextDueDate <= lead) {
          const overdue = h.nextDueDate < today;
          out.push({
            alertKey: `vacc_or_due:${h.id}:${h.nextDueDate}`,
            type: overdue ? "OVERDUE_VACCINATION" : "UPCOMING_VACCINATION",
            severity: overdue ? "URGENT" : "WARNING",
            title: overdue ? "Overdue care date" : "Upcoming care date",
            message: `${h.title} due ${h.nextDueDate}`,
            dueDate: h.nextDueDate,
            cattleId: h.cattleId,
            cattleTag: tagOf(h.cattleId),
            actionLabel: "Open health record",
            disclaimer: DISCLAIMER,
          });
        }
      }
      if (h.followUpDate) {
        const lead = addCalendarDays(today, prefs.followUpLeadDays);
        if (h.followUpDate <= lead) {
          const overdue = h.followUpDate < today;
          out.push({
            alertKey: `followup:${h.id}:${h.followUpDate}`,
            type: overdue ? "OVERDUE_FOLLOW_UP" : "VET_FOLLOW_UP",
            severity: overdue ? "URGENT" : "WARNING",
            title: overdue ? "Overdue veterinary follow-up" : "Veterinary follow-up",
            message: `Follow-up for ${h.title} on ${h.followUpDate}`,
            dueDate: h.followUpDate,
            cattleId: h.cattleId,
            cattleTag: tagOf(h.cattleId),
            actionLabel: "Review health",
            disclaimer: DISCLAIMER,
          });
        }
      }
    }

    const breeding = await this.db
      .select()
      .from(breedingEvents)
      .where(
        and(
          eq(breedingEvents.farmId, farmId),
          isNull(breedingEvents.voidedAt),
          isNull(breedingEvents.deletedAt),
        ),
      );

    for (const b of breeding) {
      if (b.pregnancyCheckDueDate) {
        const lead = addCalendarDays(today, prefs.followUpLeadDays);
        if (b.pregnancyCheckDueDate <= lead) {
          out.push({
            alertKey: `pregcheck:${b.id}:${b.pregnancyCheckDueDate}`,
            type:
              b.pregnancyCheckDueDate < today
                ? "OVERDUE_PREGNANCY_CHECK"
                : "PREGNANCY_CHECK",
            severity:
              b.pregnancyCheckDueDate < today ? "URGENT" : "WARNING",
            title: "Pregnancy check",
            message: `Pregnancy check due ${b.pregnancyCheckDueDate}`,
            dueDate: b.pregnancyCheckDueDate,
            cattleId: b.cattleId,
            cattleTag: tagOf(b.cattleId),
            actionLabel: "Record check result",
            disclaimer: DISCLAIMER,
          });
        }
      }
      if (b.expectedCalvingDate) {
        const lead = addCalendarDays(today, prefs.calvingLeadDays);
        if (b.expectedCalvingDate <= lead) {
          out.push({
            alertKey: `calving:${b.id}:${b.expectedCalvingDate}`,
            type: "EXPECTED_CALVING",
            severity:
              b.expectedCalvingDate <= today ? "URGENT" : "WARNING",
            title: "Expected calving",
            message: `Expected calving ${b.expectedCalvingDate} (gestation ${prefs.gestationDays}d assumption)`,
            dueDate: b.expectedCalvingDate,
            cattleId: b.cattleId,
            cattleTag: tagOf(b.cattleId),
            actionLabel: "Record calving",
            disclaimer: DISCLAIMER,
          });
        }
      }
      if (b.eventType === "HEAT") {
        const nextHeat = addCalendarDays(b.eventDate, prefs.heatCycleDays);
        if (nextHeat <= addCalendarDays(today, 3) && nextHeat >= today) {
          out.push({
            alertKey: `heat:${b.cattleId}:${nextHeat}`,
            type: "BREEDING_REMINDER",
            severity: "INFO",
            title: "Breeding / heat reminder",
            message: `Possible heat window around ${nextHeat} (${prefs.heatCycleDays}-day cycle)`,
            dueDate: nextHeat,
            cattleId: b.cattleId,
            cattleTag: tagOf(b.cattleId),
            actionLabel: "Record heat/breeding",
            disclaimer: DISCLAIMER,
          });
        }
      }
    }

    // Missing expected production for ACTIVE milking cattle
    const active = animals.filter((a) => a.status === "ACTIVE");
    const lookback = prefs.missingProductionLookbackDays;
    for (let i = 1; i <= lookback; i++) {
      const day = addCalendarDays(today, -i);
      for (const a of active) {
        const [row] = await this.db
          .select({ n: sql<number>`count(*)::int` })
          .from(milkProductions)
          .where(
            and(
              eq(milkProductions.farmId, farmId),
              eq(milkProductions.cattleId, a.id),
              eq(milkProductions.productionDate, day),
              isNull(milkProductions.voidedAt),
              isNull(milkProductions.deletedAt),
            ),
          );
        if ((row?.n ?? 0) === 0) {
          out.push({
            alertKey: `missing_prod:${a.id}:${day}`,
            type: "MISSING_PRODUCTION",
            severity: "WARNING",
            title: "Missing production entry",
            message: `No production recorded for ${a.tag} on ${day}`,
            dueDate: day,
            cattleId: a.id,
            cattleTag: a.tag,
            actionLabel: "Add production",
            disclaimer: DISCLAIMER,
          });
        }
      }
    }

    // Production drop vs 7-day trailing average (yesterday)
    const yesterday = addCalendarDays(today, -1);
    const weekStart = addCalendarDays(yesterday, -6);
    for (const a of active) {
      const week = await this.db
        .select({
          day: milkProductions.productionDate,
          litres: sql<string>`coalesce(sum(${milkProductions.litres}), 0)`,
        })
        .from(milkProductions)
        .where(
          and(
            eq(milkProductions.farmId, farmId),
            eq(milkProductions.cattleId, a.id),
            isNull(milkProductions.voidedAt),
            isNull(milkProductions.deletedAt),
            gte(milkProductions.productionDate, weekStart),
            lte(milkProductions.productionDate, yesterday),
          ),
        )
        .groupBy(milkProductions.productionDate);
      const yRow = week.find((w) => w.day === yesterday);
      if (!yRow || week.length < 3) continue;
      const prior = week.filter((w) => w.day !== yesterday);
      if (prior.length === 0) continue;
      const avg =
        prior.reduce((acc, w) => acc.plus(d(w.litres)), d(0)).div(prior.length);
      const y = d(yRow.litres);
      const threshold = d(prefs.productionDropThreshold);
      if (avg.gt(0) && y.lt(avg.times(d(1).minus(threshold)))) {
        out.push({
          alertKey: `prod_drop:${a.id}:${yesterday}`,
          type: "PRODUCTION_DROP",
          severity: "WARNING",
          title: "Unusual production drop",
          message: `${a.tag}: ${volume3(y)} L yesterday vs ~${volume3(avg)} L avg (threshold ${(Number(prefs.productionDropThreshold) * 100).toFixed(0)}%)`,
          dueDate: yesterday,
          cattleId: a.id,
          cattleTag: a.tag,
          actionLabel: "Review production",
          disclaimer: DISCLAIMER,
        });
      }
    }

    // Unique by alertKey
    const seen = new Set<string>();
    return out.filter((a) => {
      if (seen.has(a.alertKey)) return false;
      seen.add(a.alertKey);
      return true;
    });
  }
}
