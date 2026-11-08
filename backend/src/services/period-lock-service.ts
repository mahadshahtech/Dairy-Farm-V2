import { and, eq, inArray, sql } from "drizzle-orm";
import type { Database } from "../db/client.js";
import { farmFinancialPeriods } from "../db/schema/index.js";
import { HttpError } from "../lib/http-error.js";
import { yearMonthOfDate } from "../lib/farm-dates.js";

export const PERIOD_CLOSED_CODE = "period_closed";

export function periodClosedError(
  yearMonths: string[],
  message?: string,
): HttpError {
  const unique = [...new Set(yearMonths)].sort();
  return new HttpError(
    409,
    PERIOD_CLOSED_CODE,
    message ??
      `Accounting period ${unique.join(", ")} is closed. Owner must reopen before changes are allowed.`,
    {
      yearMonths: unique,
      hint: "Rejected writes stay in NEEDS_ATTENTION on the device until the Owner reopens the month and you resubmit.",
    },
  );
}

/**
 * Reject mutations whose accounting dates fall in a CLOSED farm month.
 * Validates original and proposed dates when a record moves between months.
 */
export async function assertAccountingDatesWritable(
  db: Database,
  farmId: string,
  dates: Array<string | null | undefined>,
): Promise<void> {
  const yearMonths = [
    ...new Set(
      dates
        .filter((d): d is string => typeof d === "string" && d.length >= 7)
        .map((d) => yearMonthOfDate(d)),
    ),
  ];
  if (yearMonths.length === 0) return;

  const rows = await db
    .select({
      yearMonth: farmFinancialPeriods.yearMonth,
      status: farmFinancialPeriods.status,
    })
    .from(farmFinancialPeriods)
    .where(
      and(
        eq(farmFinancialPeriods.farmId, farmId),
        inArray(farmFinancialPeriods.yearMonth, yearMonths),
        eq(farmFinancialPeriods.status, "CLOSED"),
      ),
    );

  if (rows.length > 0) {
    throw periodClosedError(rows.map((r) => r.yearMonth));
  }
}

/** Same check returning a sync-friendly result instead of throwing HttpError. */
export async function closedYearMonthsForDates(
  db: Database,
  farmId: string,
  dates: Array<string | null | undefined>,
): Promise<string[]> {
  const yearMonths = [
    ...new Set(
      dates
        .filter((d): d is string => typeof d === "string" && d.length >= 7)
        .map((d) => yearMonthOfDate(d)),
    ),
  ];
  if (yearMonths.length === 0) return [];

  const rows = await db
    .select({ yearMonth: farmFinancialPeriods.yearMonth })
    .from(farmFinancialPeriods)
    .where(
      and(
        eq(farmFinancialPeriods.farmId, farmId),
        inArray(farmFinancialPeriods.yearMonth, yearMonths),
        eq(farmFinancialPeriods.status, "CLOSED"),
      ),
    );
  return rows.map((r) => r.yearMonth);
}

/** Lock period row for update (creates OPEN stub if missing). */
export async function lockOrCreatePeriod(
  tx: Database,
  farmId: string,
  yearMonth: string,
) {
  await tx.execute(
    sql`insert into farm_financial_periods (farm_id, year_month, status)
        values (${farmId}::uuid, ${yearMonth}, 'OPEN')
        on conflict (farm_id, year_month) do nothing`,
  );
  const [row] = await tx
    .select()
    .from(farmFinancialPeriods)
    .where(
      and(
        eq(farmFinancialPeriods.farmId, farmId),
        eq(farmFinancialPeriods.yearMonth, yearMonth),
      ),
    )
    .for("update")
    .limit(1);
  if (!row) {
    throw new Error("Failed to lock financial period");
  }
  return row;
}
