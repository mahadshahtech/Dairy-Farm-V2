import { and, asc, desc, eq, gte, sql } from "drizzle-orm";
import type { Database } from "../db/client.js";
import {
  farmDeviceHeartbeats,
  farmDeviceSyncAcks,
  farmFinancialPeriods,
  farmMonthCloseSettings,
  farmMonthSnapshots,
  farmPeriodEvents,
  farms,
} from "../db/schema/index.js";
import {
  assertYearMonth,
  farmLocalDate,
  monthRange,
  shiftYearMonth,
} from "../lib/farm-dates.js";
import {
  badRequest,
  conflict,
  forbidden,
  notFound,
} from "../lib/http-error.js";
import { d, money2, subtractMoney } from "../lib/money.js";
import { AuditService } from "./audit-service.js";
import { FinanceService } from "./finance-service.js";
import {
  type ActiveMembership,
  requireActiveMembership,
} from "./membership-guard.js";
import { lockOrCreatePeriod } from "./period-lock-service.js";

const ASSUMPTION_NOTES = [
  "Accrual-style: billed revenue includes unpaid credit sales.",
  "Payments collected are cash in the period — not counted as revenue.",
  "Outstanding receivables = billed sales ≤ period end − payments ≤ period end (valid records only).",
  "Operating profit = billed revenue − operating expenses for the month.",
  "Voided sales, payments, and expenses are excluded.",
  "Cost per litre produced = operating expenses ÷ litres produced (operational ratio).",
  "Farm calendar month boundaries use the farm timezone for 'today'; period dates are YYYY-MM calendar months.",
];

function assertOwner(membership: ActiveMembership) {
  if (membership.role !== "OWNER") {
    throw forbidden("Only the farm Owner may close or reopen financial months");
  }
}

function serializeSnapshot(row: typeof farmMonthSnapshots.$inferSelect) {
  return {
    id: row.id,
    farmId: row.farmId,
    yearMonth: row.yearMonth,
    snapshotVersion: row.snapshotVersion,
    closureMode: row.closureMode,
    closedAt: row.closedAt.toISOString(),
    closedByUserId: row.closedByUserId,
    closedByMembershipId: row.closedByMembershipId,
    timezone: row.timezone,
    periodFrom: row.periodFrom,
    periodTo: row.periodTo,
    billedRevenue: money2(row.billedRevenue),
    paymentsCollected: money2(row.paymentsCollected),
    operatingExpenses: money2(row.operatingExpenses),
    operatingProfit: money2(row.operatingProfit),
    litresSold: row.litresSold,
    litresProduced: row.litresProduced,
    costPerLitreSold: row.costPerLitreSold
      ? money2(row.costPerLitreSold)
      : null,
    costPerLitreProduced: row.costPerLitreProduced
      ? money2(row.costPerLitreProduced)
      : null,
    outstandingReceivables: money2(row.outstandingReceivables),
    assumptions: row.assumptions,
    recordCounts: row.recordCounts,
    reconciliation: row.reconciliation,
    createdAt: row.createdAt.toISOString(),
  };
}

export class MonthClosingService {
  private readonly finance: FinanceService;
  private readonly audit: AuditService;

  constructor(private readonly db: Database) {
    this.finance = new FinanceService(db);
    this.audit = new AuditService(db);
  }

  private async authorizeOwner(params: {
    userId: string;
    farmId: string;
    membershipId: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertOwner(membership);
    return membership;
  }

  private async authorizeMember(params: {
    userId: string;
    farmId: string;
    membershipId: string;
  }) {
    return requireActiveMembership(this.db, params);
  }

  private async farmTimezone(farmId: string): Promise<string> {
    const [farm] = await this.db
      .select({ timezone: farms.timezone })
      .from(farms)
      .where(eq(farms.id, farmId))
      .limit(1);
    return farm?.timezone ?? "Asia/Karachi";
  }

  private async getOrDefaultSettings(farmId: string) {
    const [row] = await this.db
      .select()
      .from(farmMonthCloseSettings)
      .where(eq(farmMonthCloseSettings.farmId, farmId))
      .limit(1);
    if (row) return row;
    return {
      farmId,
      autoCloseEnabled: false,
      graceDays: 3,
      requireDeviceAcks: true,
      deviceStalenessHours: 336,
      updatedAt: new Date(),
      updatedByUserId: null as string | null,
    };
  }

  async listMonths(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    months?: number;
  }) {
    await this.authorizeMember(params);
    const timezone = await this.farmTimezone(params.farmId);
    const today = farmLocalDate(timezone);
    const count = Math.min(Math.max(params.months ?? 12, 1), 36);
    const currentYm = today.slice(0, 7);

    const periodRows = await this.db
      .select()
      .from(farmFinancialPeriods)
      .where(eq(farmFinancialPeriods.farmId, params.farmId));
    const byYm = new Map(periodRows.map((p) => [p.yearMonth, p]));

    const items = [];
    for (let i = 0; i < count; i++) {
      const ym = shiftYearMonth(currentYm, -i);
      const period = byYm.get(ym);
      items.push({
        yearMonth: ym,
        ...monthRange(ym),
        status: period?.status ?? "OPEN",
        currentSnapshotVersion: period?.currentSnapshotVersion ?? 0,
        closedAt: period?.closedAt?.toISOString() ?? null,
      });
    }
    return { timezone, today, months: items };
  }

  async getMonth(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    yearMonth: string;
  }) {
    await this.authorizeMember(params);
    const yearMonth = assertYearMonth(params.yearMonth);
    const timezone = await this.farmTimezone(params.farmId);
    const range = monthRange(yearMonth);
    const [period] = await this.db
      .select()
      .from(farmFinancialPeriods)
      .where(
        and(
          eq(farmFinancialPeriods.farmId, params.farmId),
          eq(farmFinancialPeriods.yearMonth, yearMonth),
        ),
      )
      .limit(1);
    const snapshots = await this.db
      .select()
      .from(farmMonthSnapshots)
      .where(
        and(
          eq(farmMonthSnapshots.farmId, params.farmId),
          eq(farmMonthSnapshots.yearMonth, yearMonth),
        ),
      )
      .orderBy(desc(farmMonthSnapshots.snapshotVersion));
    const events = await this.db
      .select()
      .from(farmPeriodEvents)
      .where(
        and(
          eq(farmPeriodEvents.farmId, params.farmId),
          eq(farmPeriodEvents.yearMonth, yearMonth),
        ),
      )
      .orderBy(desc(farmPeriodEvents.createdAt))
      .limit(50);

    const live = await this.finance.computeRangeForSnapshot(
      params.farmId,
      range,
      { outstandingAsOf: range.toDate },
    );
    const counts = await this.finance.countPeriodRecords(params.farmId, range);

    return {
      yearMonth,
      timezone,
      period: range,
      status: period?.status ?? "OPEN",
      currentSnapshotVersion: period?.currentSnapshotVersion ?? 0,
      closedAt: period?.closedAt?.toISOString() ?? null,
      liveTotals: live,
      recordCounts: {
        milkSales: counts.milkSales,
        customerPayments: counts.customerPayments,
        expenses: counts.expenses,
        milkProductionEntries: counts.milkProductionEntries,
      },
      snapshots: snapshots.map(serializeSnapshot),
      events: events.map((e) => ({
        id: e.id,
        action: e.action,
        reason: e.reason,
        snapshotVersion: e.snapshotVersion,
        overrideAcks: e.overrideAcks,
        metadata: e.metadata,
        actorUserId: e.actorUserId,
        createdAt: e.createdAt.toISOString(),
      })),
    };
  }

  async previewClose(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    yearMonth: string;
  }) {
    const membership = await this.authorizeOwner(params);
    return this.buildPreview(membership.farmId, assertYearMonth(params.yearMonth));
  }

  private async buildPreview(farmId: string, yearMonth: string) {
    const timezone = await this.farmTimezone(farmId);
    const today = farmLocalDate(timezone);
    const range = monthRange(yearMonth);
    const settings = await this.getOrDefaultSettings(farmId);
    const [period] = await this.db
      .select()
      .from(farmFinancialPeriods)
      .where(
        and(
          eq(farmFinancialPeriods.farmId, farmId),
          eq(farmFinancialPeriods.yearMonth, yearMonth),
        ),
      )
      .limit(1);

    if (period?.status === "CLOSED") {
      throw conflict("Month is already closed");
    }

    const live = await this.finance.computeRangeForSnapshot(farmId, range, {
      outstandingAsOf: range.toDate,
    });
    const counts = await this.finance.countPeriodRecords(farmId, range);
    const syncStatus = await this.evaluateSyncAcknowledgments(
      farmId,
      yearMonth,
      settings,
    );

    const monthEnded = yearMonth < today.slice(0, 7);
    const warnings: string[] = [
      "The server cannot automatically detect offline operations still on disconnected devices.",
      "Do not assume all devices are synchronized without device acknowledgments or recent heartbeats.",
      "Delayed employee entries rejected after close remain in NEEDS_ATTENTION until the Owner reopens.",
    ];
    if (!monthEnded && yearMonth === today.slice(0, 7)) {
      warnings.unshift(
        "You are closing the current calendar month before it has ended in the farm timezone.",
      );
    }

    return {
      yearMonth,
      timezone,
      today,
      period: range,
      status: period?.status ?? "OPEN",
      totals: live,
      recordCounts: {
        milkSales: counts.milkSales,
        customerPayments: counts.customerPayments,
        expenses: counts.expenses,
        milkProductionEntries: counts.milkProductionEntries,
      },
      assumptions: ASSUMPTION_NOTES,
      sync: syncStatus,
      warnings,
      canCloseWithoutOverride: syncStatus.blockingDevices.length === 0,
      policy: {
        requireDeviceAcks: settings.requireDeviceAcks,
        deviceStalenessHours: settings.deviceStalenessHours,
        disclosure:
          "Closing uses server-visible heartbeats and Owner/device acknowledgments. Offline queues on devices that never contacted the server remain invisible.",
      },
    };
  }

  private async evaluateSyncAcknowledgments(
    farmId: string,
    yearMonth: string,
    settings: Awaited<ReturnType<MonthClosingService["getOrDefaultSettings"]>>,
  ) {
    const staleBefore = new Date(
      Date.now() - settings.deviceStalenessHours * 3600_000,
    );
    const heartbeats = await this.db
      .select()
      .from(farmDeviceHeartbeats)
      .where(
        and(
          eq(farmDeviceHeartbeats.farmId, farmId),
          gte(farmDeviceHeartbeats.lastSeenAt, staleBefore),
        ),
      );
    const acks = await this.db
      .select()
      .from(farmDeviceSyncAcks)
      .where(
        and(
          eq(farmDeviceSyncAcks.farmId, farmId),
          eq(farmDeviceSyncAcks.yearMonth, yearMonth),
        ),
      );
    const ackByDevice = new Map(acks.map((a) => [a.deviceId, a]));

    const devices = heartbeats.map((h) => {
      const ack = ackByDevice.get(h.deviceId);
      const pending = ack?.pendingOpsCount ?? null;
      const conflicts = ack?.unresolvedConflicts ?? null;
      const acknowledged = Boolean(ack);
      const clean =
        acknowledged &&
        (pending ?? 0) === 0 &&
        (conflicts ?? 0) === 0;
      return {
        deviceId: h.deviceId,
        label: h.label,
        lastSeenAt: h.lastSeenAt.toISOString(),
        acknowledged,
        acknowledgedAt: ack?.acknowledgedAt.toISOString() ?? null,
        pendingOpsCount: pending,
        unresolvedConflicts: conflicts,
        ready: clean,
      };
    });

    const blockingDevices = settings.requireDeviceAcks
      ? devices.filter((d) => !d.ready)
      : [];

    return {
      knownActiveDevices: devices,
      acknowledgments: acks.map((a) => ({
        deviceId: a.deviceId,
        label: a.label,
        pendingOpsCount: a.pendingOpsCount,
        unresolvedConflicts: a.unresolvedConflicts,
        acknowledgedAt: a.acknowledgedAt.toISOString(),
      })),
      blockingDevices,
      requireDeviceAcks: settings.requireDeviceAcks,
    };
  }

  async closeMonth(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    yearMonth: string;
    overrideMissingAcks?: boolean;
    overrideReason?: string;
    requestId?: string | null;
    closureMode?: "MANUAL" | "AUTOMATIC";
  }) {
    const membership = await this.authorizeOwner(params);
    const yearMonth = assertYearMonth(params.yearMonth);
    const preview = await this.buildPreview(membership.farmId, yearMonth);

    if (preview.sync.blockingDevices.length > 0) {
      if (!params.overrideMissingAcks) {
        throw conflict(
          "Device synchronization acknowledgments are missing or report pending work. Acknowledge devices, sync them, or provide an audited Owner override.",
        );
      }
      if (!params.overrideReason || params.overrideReason.trim().length < 8) {
        throw badRequest(
          "overrideReason (min 8 characters) is required when overriding missing device acknowledgments",
        );
      }
    }

    const range = monthRange(yearMonth);
    const timezone = preview.timezone;
    const closedAt = new Date();

    const snapshot = await this.db.transaction(async (tx) => {
      const period = await lockOrCreatePeriod(
        tx as unknown as Database,
        membership.farmId,
        yearMonth,
      );
      if (period.status === "CLOSED") {
        throw conflict("Month is already closed");
      }

      // Re-check acks under lock (best-effort; heartbeats may still change)
      const settings = await this.getOrDefaultSettings(membership.farmId);
      const syncStatus = await this.evaluateSyncAcknowledgments(
        membership.farmId,
        yearMonth,
        settings,
      );
      if (
        syncStatus.blockingDevices.length > 0 &&
        !params.overrideMissingAcks
      ) {
        throw conflict(
          "Device acknowledgments became incomplete during close; aborting",
        );
      }

      const financeTx = new FinanceService(tx as unknown as Database);
      const totals = await financeTx.computeRangeForSnapshot(
        membership.farmId,
        range,
        { outstandingAsOf: range.toDate },
      );
      const counts = await financeTx.countPeriodRecords(
        membership.farmId,
        range,
      );

      const nextVersion = period.currentSnapshotVersion + 1;
      let reconciliation: {
        previousSnapshotVersion: number | null;
        deltas: Record<string, string> | null;
      } = { previousSnapshotVersion: null, deltas: null };

      if (period.currentSnapshotVersion > 0) {
        const [prev] = await tx
          .select()
          .from(farmMonthSnapshots)
          .where(
            and(
              eq(farmMonthSnapshots.farmId, membership.farmId),
              eq(farmMonthSnapshots.yearMonth, yearMonth),
              eq(
                farmMonthSnapshots.snapshotVersion,
                period.currentSnapshotVersion,
              ),
            ),
          )
          .limit(1);
        if (prev) {
          reconciliation = {
            previousSnapshotVersion: prev.snapshotVersion,
            deltas: {
              billedRevenue: subtractMoney(
                totals.billedRevenue,
                prev.billedRevenue,
              ),
              paymentsCollected: subtractMoney(
                totals.paymentsCollected,
                prev.paymentsCollected,
              ),
              operatingExpenses: subtractMoney(
                totals.operatingExpenses,
                prev.operatingExpenses,
              ),
              operatingProfit: subtractMoney(
                totals.operatingProfit,
                prev.operatingProfit,
              ),
              outstandingReceivables: subtractMoney(
                totals.outstandingReceivables,
                prev.outstandingReceivables,
              ),
              litresSold: d(totals.litresSold)
                .minus(d(prev.litresSold))
                .toFixed(3),
              litresProduced: d(totals.litresProduced)
                .minus(d(prev.litresProduced))
                .toFixed(3),
            },
          };
        }
      }

      const snapshotId = crypto.randomUUID();
      const [created] = await tx
        .insert(farmMonthSnapshots)
        .values({
          id: snapshotId,
          farmId: membership.farmId,
          yearMonth,
          snapshotVersion: nextVersion,
          closureMode: params.closureMode ?? "MANUAL",
          closedAt,
          closedByUserId: membership.userId,
          closedByMembershipId: membership.id,
          timezone,
          periodFrom: range.fromDate,
          periodTo: range.toDate,
          billedRevenue: totals.billedRevenue,
          paymentsCollected: totals.paymentsCollected,
          operatingExpenses: totals.operatingExpenses,
          operatingProfit: totals.operatingProfit,
          litresSold: totals.litresSold,
          litresProduced: totals.litresProduced,
          costPerLitreSold: totals.costPerLitreSold,
          costPerLitreProduced: totals.costPerLitreProduced,
          outstandingReceivables: totals.outstandingReceivables,
          assumptions: {
            notes: ASSUMPTION_NOTES,
            outstandingReceivablesAsOf: range.toDate,
          },
          recordCounts: {
            milkSales: counts.milkSales,
            customerPayments: counts.customerPayments,
            expenses: counts.expenses,
            milkProductionEntries: counts.milkProductionEntries,
          },
          reconciliation,
        })
        .returning();

      await tx
        .update(farmFinancialPeriods)
        .set({
          status: "CLOSED",
          currentSnapshotVersion: nextVersion,
          closedAt,
          closedByUserId: membership.userId,
          closedByMembershipId: membership.id,
          updatedAt: closedAt,
        })
        .where(
          and(
            eq(farmFinancialPeriods.farmId, membership.farmId),
            eq(farmFinancialPeriods.yearMonth, yearMonth),
          ),
        );

      await tx.insert(farmPeriodEvents).values({
        id: crypto.randomUUID(),
        farmId: membership.farmId,
        yearMonth,
        action: "CLOSE",
        actorUserId: membership.userId,
        actorMembershipId: membership.id,
        reason: params.overrideReason?.trim() || null,
        snapshotVersion: nextVersion,
        overrideAcks: Boolean(params.overrideMissingAcks),
        metadata: {
          closureMode: params.closureMode ?? "MANUAL",
          blockingDeviceCount: syncStatus.blockingDevices.length,
          totals: {
            billedRevenue: totals.billedRevenue,
            operatingProfit: totals.operatingProfit,
          },
        },
        requestId: params.requestId ?? null,
      });

      return created;
    });

    await this.audit.append({
      farmId: membership.farmId,
      actorUserId: membership.userId,
      actorMembershipId: membership.id,
      action: "period.closed",
      entityType: "financial_period",
      entityId: null,
      after: {
        yearMonth,
        snapshotVersion: snapshot.snapshotVersion,
        closureMode: snapshot.closureMode,
        overrideAcks: Boolean(params.overrideMissingAcks),
      },
      requestId: params.requestId ?? null,
    });

    return { snapshot: serializeSnapshot(snapshot) };
  }

  async reopenMonth(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    yearMonth: string;
    reason: string;
    requestId?: string | null;
  }) {
    const membership = await this.authorizeOwner(params);
    const yearMonth = assertYearMonth(params.yearMonth);
    if (!params.reason || params.reason.trim().length < 8) {
      throw badRequest("reason is required (min 8 characters)");
    }

    await this.db.transaction(async (tx) => {
      const period = await lockOrCreatePeriod(
        tx as unknown as Database,
        membership.farmId,
        yearMonth,
      );
      if (period.status !== "CLOSED") {
        throw conflict("Month is not closed");
      }
      const now = new Date();
      await tx
        .update(farmFinancialPeriods)
        .set({
          status: "OPEN",
          lastReopenedAt: now,
          lastReopenedByUserId: membership.userId,
          updatedAt: now,
          closedAt: null,
          closedByUserId: null,
          closedByMembershipId: null,
        })
        .where(
          and(
            eq(farmFinancialPeriods.farmId, membership.farmId),
            eq(farmFinancialPeriods.yearMonth, yearMonth),
          ),
        );

      await tx.insert(farmPeriodEvents).values({
        id: crypto.randomUUID(),
        farmId: membership.farmId,
        yearMonth,
        action: "REOPEN",
        actorUserId: membership.userId,
        actorMembershipId: membership.id,
        reason: params.reason.trim(),
        snapshotVersion: period.currentSnapshotVersion,
        overrideAcks: false,
        metadata: {
          preservedSnapshotVersion: period.currentSnapshotVersion,
        },
        requestId: params.requestId ?? null,
      });
    });

    await this.audit.append({
      farmId: membership.farmId,
      actorUserId: membership.userId,
      actorMembershipId: membership.id,
      action: "period.reopened",
      entityType: "financial_period",
      after: { yearMonth, reason: params.reason.trim() },
      requestId: params.requestId ?? null,
    });

    return { yearMonth, status: "OPEN" as const };
  }

  async listSnapshots(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    yearMonth: string;
  }) {
    await this.authorizeMember(params);
    const yearMonth = assertYearMonth(params.yearMonth);
    const rows = await this.db
      .select()
      .from(farmMonthSnapshots)
      .where(
        and(
          eq(farmMonthSnapshots.farmId, params.farmId),
          eq(farmMonthSnapshots.yearMonth, yearMonth),
        ),
      )
      .orderBy(asc(farmMonthSnapshots.snapshotVersion));
    return { yearMonth, snapshots: rows.map(serializeSnapshot) };
  }

  async listEvents(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    yearMonth?: string;
    limit?: number;
  }) {
    await this.authorizeOwner(params);
    const limit = Math.min(Math.max(params.limit ?? 50, 1), 200);
    const conditions = [eq(farmPeriodEvents.farmId, params.farmId)];
    if (params.yearMonth) {
      conditions.push(
        eq(farmPeriodEvents.yearMonth, assertYearMonth(params.yearMonth)),
      );
    }
    const rows = await this.db
      .select()
      .from(farmPeriodEvents)
      .where(and(...conditions))
      .orderBy(desc(farmPeriodEvents.createdAt))
      .limit(limit);
    return {
      events: rows.map((e) => ({
        id: e.id,
        yearMonth: e.yearMonth,
        action: e.action,
        reason: e.reason,
        snapshotVersion: e.snapshotVersion,
        overrideAcks: e.overrideAcks,
        metadata: e.metadata,
        actorUserId: e.actorUserId,
        createdAt: e.createdAt.toISOString(),
      })),
    };
  }

  async getSettings(params: {
    userId: string;
    farmId: string;
    membershipId: string;
  }) {
    await this.authorizeOwner(params);
    const settings = await this.getOrDefaultSettings(params.farmId);
    return {
      settings: {
        autoCloseEnabled: settings.autoCloseEnabled,
        graceDays: settings.graceDays,
        requireDeviceAcks: settings.requireDeviceAcks,
        deviceStalenessHours: settings.deviceStalenessHours,
        updatedAt: settings.updatedAt.toISOString(),
      },
      notes: [
        "Automatic closing defaults OFF.",
        "Scheduled auto-close processing is available via process-auto-close API for an external cron; no in-process scheduler is started by the API.",
        "Auto-close never reopens months and skips when acknowledgments or validations fail.",
      ],
    };
  }

  async updateSettings(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    autoCloseEnabled?: boolean;
    graceDays?: number;
    requireDeviceAcks?: boolean;
    deviceStalenessHours?: number;
  }) {
    const membership = await this.authorizeOwner(params);
    const graceDays = params.graceDays ?? 3;
    const deviceStalenessHours = params.deviceStalenessHours ?? 336;
    if (graceDays < 0 || graceDays > 31) {
      throw badRequest("graceDays must be 0–31");
    }
    if (deviceStalenessHours < 24 || deviceStalenessHours > 720) {
      throw badRequest("deviceStalenessHours must be 24–720");
    }
    const now = new Date();
    const existing = await this.getOrDefaultSettings(membership.farmId);
    await this.db
      .insert(farmMonthCloseSettings)
      .values({
        farmId: membership.farmId,
        autoCloseEnabled: params.autoCloseEnabled ?? existing.autoCloseEnabled,
        graceDays:
          params.graceDays !== undefined ? graceDays : existing.graceDays,
        requireDeviceAcks:
          params.requireDeviceAcks ?? existing.requireDeviceAcks,
        deviceStalenessHours:
          params.deviceStalenessHours !== undefined
            ? deviceStalenessHours
            : existing.deviceStalenessHours,
        updatedAt: now,
        updatedByUserId: membership.userId,
      })
      .onConflictDoUpdate({
        target: farmMonthCloseSettings.farmId,
        set: {
          autoCloseEnabled:
            params.autoCloseEnabled ?? existing.autoCloseEnabled,
          graceDays:
            params.graceDays !== undefined ? graceDays : existing.graceDays,
          requireDeviceAcks:
            params.requireDeviceAcks ?? existing.requireDeviceAcks,
          deviceStalenessHours:
            params.deviceStalenessHours !== undefined
              ? deviceStalenessHours
              : existing.deviceStalenessHours,
          updatedAt: now,
          updatedByUserId: membership.userId,
        },
      });

    await this.audit.append({
      farmId: membership.farmId,
      actorUserId: membership.userId,
      actorMembershipId: membership.id,
      action: "period.settings_updated",
      entityType: "month_close_settings",
      after: {
        autoCloseEnabled: params.autoCloseEnabled,
        graceDays: params.graceDays,
        requireDeviceAcks: params.requireDeviceAcks,
      },
    });

    return this.getSettings(params);
  }

  /**
   * Idempotent auto-close pass for prior months past grace period.
   * Safe to call from external cron; does not start a background job itself.
   */
  async processAutoClose(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    requestId?: string | null;
  }) {
    const membership = await this.authorizeOwner(params);
    const settings = await this.getOrDefaultSettings(membership.farmId);
    if (!settings.autoCloseEnabled) {
      return {
        processed: [] as string[],
        skipped: [] as Array<{ yearMonth: string; reason: string }>,
        note: "autoCloseEnabled is false",
      };
    }

    const timezone = await this.farmTimezone(membership.farmId);
    const today = farmLocalDate(timezone);
    const currentYm = today.slice(0, 7);
    const candidates: string[] = [];
    for (let i = 1; i <= 6; i++) {
      const ym = shiftYearMonth(currentYm, -i);
      const range = monthRange(ym);
      const graceEnd = new Date(`${range.toDate}T23:59:59.999Z`);
      graceEnd.setUTCDate(graceEnd.getUTCDate() + settings.graceDays);
      if (Date.now() >= graceEnd.getTime()) {
        candidates.push(ym);
      }
    }

    const processed: string[] = [];
    const skipped: Array<{ yearMonth: string; reason: string }> = [];

    for (const yearMonth of candidates) {
      const [period] = await this.db
        .select()
        .from(farmFinancialPeriods)
        .where(
          and(
            eq(farmFinancialPeriods.farmId, membership.farmId),
            eq(farmFinancialPeriods.yearMonth, yearMonth),
          ),
        )
        .limit(1);
      if (period?.status === "CLOSED") {
        skipped.push({ yearMonth, reason: "already_closed" });
        continue;
      }
      try {
        const preview = await this.buildPreview(membership.farmId, yearMonth);
        if (preview.sync.blockingDevices.length > 0) {
          await this.db.insert(farmPeriodEvents).values({
            id: crypto.randomUUID(),
            farmId: membership.farmId,
            yearMonth,
            action: "AUTO_CLOSE_SKIPPED",
            actorUserId: membership.userId,
            actorMembershipId: membership.id,
            reason: "Unresolved device acknowledgments or pending sync",
            snapshotVersion: null,
            overrideAcks: false,
            metadata: {
              blockingDevices: preview.sync.blockingDevices.map((d) => d.deviceId),
            },
            requestId: params.requestId ?? null,
          });
          skipped.push({ yearMonth, reason: "acks_unresolved" });
          continue;
        }
        await this.closeMonth({
          ...params,
          yearMonth,
          closureMode: "AUTOMATIC",
          overrideMissingAcks: false,
        });
        processed.push(yearMonth);
      } catch (e) {
        skipped.push({
          yearMonth,
          reason: e instanceof Error ? e.message : "error",
        });
      }
    }

    return { processed, skipped };
  }

  async acknowledgeDevice(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    deviceId: string;
    yearMonth: string;
    pendingOpsCount?: number;
    unresolvedConflicts?: number;
    label?: string | null;
  }) {
    const membership = await this.authorizeMember(params);
    const yearMonth = assertYearMonth(params.yearMonth);
    const deviceId = params.deviceId.trim().slice(0, 64);
    if (!deviceId) throw badRequest("deviceId is required");
    const pending = Math.max(0, params.pendingOpsCount ?? 0);
    const conflicts = Math.max(0, params.unresolvedConflicts ?? 0);
    const now = new Date();

    await this.db
      .insert(farmDeviceHeartbeats)
      .values({
        farmId: membership.farmId,
        deviceId,
        membershipId: membership.id,
        userId: membership.userId,
        label: params.label?.slice(0, 120) ?? null,
        lastSeenAt: now,
      })
      .onConflictDoUpdate({
        target: [farmDeviceHeartbeats.farmId, farmDeviceHeartbeats.deviceId],
        set: {
          membershipId: membership.id,
          userId: membership.userId,
          label: params.label?.slice(0, 120) ?? sql`${farmDeviceHeartbeats.label}`,
          lastSeenAt: now,
        },
      });

    const id = crypto.randomUUID();
    await this.db
      .insert(farmDeviceSyncAcks)
      .values({
        id,
        farmId: membership.farmId,
        deviceId,
        yearMonth,
        membershipId: membership.id,
        userId: membership.userId,
        pendingOpsCount: pending,
        unresolvedConflicts: conflicts,
        acknowledgedAt: now,
        label: params.label?.slice(0, 120) ?? null,
      })
      .onConflictDoUpdate({
        target: [
          farmDeviceSyncAcks.farmId,
          farmDeviceSyncAcks.deviceId,
          farmDeviceSyncAcks.yearMonth,
        ],
        set: {
          membershipId: membership.id,
          userId: membership.userId,
          pendingOpsCount: pending,
          unresolvedConflicts: conflicts,
          acknowledgedAt: now,
          label: params.label?.slice(0, 120) ?? sql`${farmDeviceSyncAcks.label}`,
        },
      });

    return {
      deviceId,
      yearMonth,
      pendingOpsCount: pending,
      unresolvedConflicts: conflicts,
      acknowledgedAt: now.toISOString(),
      ready: pending === 0 && conflicts === 0,
    };
  }

  async touchDeviceHeartbeat(params: {
    farmId: string;
    membershipId: string;
    userId: string;
    deviceId: string;
    label?: string | null;
  }) {
    const deviceId = params.deviceId.trim().slice(0, 64);
    if (!deviceId) return;
    const now = new Date();
    await this.db
      .insert(farmDeviceHeartbeats)
      .values({
        farmId: params.farmId,
        deviceId,
        membershipId: params.membershipId,
        userId: params.userId,
        label: params.label?.slice(0, 120) ?? null,
        lastSeenAt: now,
      })
      .onConflictDoUpdate({
        target: [farmDeviceHeartbeats.farmId, farmDeviceHeartbeats.deviceId],
        set: {
          membershipId: params.membershipId,
          userId: params.userId,
          label:
            params.label != null
              ? params.label.slice(0, 120)
              : sql`${farmDeviceHeartbeats.label}`,
          lastSeenAt: now,
        },
      });
  }

  async getSnapshot(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    yearMonth: string;
    version: number;
  }) {
    await this.authorizeMember(params);
    const yearMonth = assertYearMonth(params.yearMonth);
    const [row] = await this.db
      .select()
      .from(farmMonthSnapshots)
      .where(
        and(
          eq(farmMonthSnapshots.farmId, params.farmId),
          eq(farmMonthSnapshots.yearMonth, yearMonth),
          eq(farmMonthSnapshots.snapshotVersion, params.version),
        ),
      )
      .limit(1);
    if (!row) throw notFound("Snapshot not found");
    return { snapshot: serializeSnapshot(row) };
  }
}
