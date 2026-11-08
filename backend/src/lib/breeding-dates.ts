/**
 * Documented breeding calendar helpers.
 * Defaults (override via farm_alert_preferences):
 * - gestationDays = 280
 * - pregnancyCheckDaysAfterBreeding = 30
 * - heatCycleDays = 21
 *
 * Dates are farm calendar YYYY-MM-DD; arithmetic uses UTC noon to avoid DST shifts.
 */
export function addCalendarDays(ymd: string, days: number): string {
  const d = new Date(`${ymd}T12:00:00.000Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

export function expectedCalvingDate(
  breedingOrInseminationDate: string,
  gestationDays: number,
): string {
  return addCalendarDays(breedingOrInseminationDate, gestationDays);
}

export function pregnancyCheckDueDate(
  breedingOrInseminationDate: string,
  pregnancyCheckDaysAfterBreeding: number,
): string {
  return addCalendarDays(
    breedingOrInseminationDate,
    pregnancyCheckDaysAfterBreeding,
  );
}
