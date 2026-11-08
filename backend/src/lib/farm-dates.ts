import { badRequest } from "./http-error.js";

/** Calendar date in farm timezone (YYYY-MM-DD). */
export function farmLocalDate(
  timeZone: string,
  instant: Date = new Date(),
): string {
  return new Intl.DateTimeFormat("en-CA", {
    timeZone,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).format(instant);
}

export function monthRange(yearMonth: string): {
  fromDate: string;
  toDate: string;
} {
  if (!/^\d{4}-\d{2}$/.test(yearMonth)) {
    throw badRequest("yearMonth must be YYYY-MM");
  }
  const [y, m] = yearMonth.split("-").map(Number);
  const lastDay = new Date(Date.UTC(y!, m!, 0)).getUTCDate();
  return {
    fromDate: `${yearMonth}-01`,
    toDate: `${yearMonth}-${String(lastDay).padStart(2, "0")}`,
  };
}

export function shiftYearMonth(yearMonth: string, deltaMonths: number): string {
  const [y, m] = yearMonth.split("-").map(Number);
  const d0 = new Date(Date.UTC(y!, m! - 1 + deltaMonths, 1));
  return `${d0.getUTCFullYear()}-${String(d0.getUTCMonth() + 1).padStart(2, "0")}`;
}

/** Accounting month (YYYY-MM) for a calendar date string. */
export function yearMonthOfDate(ymd: string): string {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(ymd)) {
    throw badRequest("date must be YYYY-MM-DD");
  }
  return ymd.slice(0, 7);
}

export function assertYearMonth(yearMonth: string): string {
  if (!/^\d{4}-\d{2}$/.test(yearMonth)) {
    throw badRequest("yearMonth must be YYYY-MM");
  }
  return yearMonth;
}
