import { format, parseISO, isValid } from "date-fns";

function toFiniteNumber(value: unknown): number | null {
  if (value === null || value === undefined || value === "") return null;
  const n = typeof value === "number" ? value : Number(value);
  return Number.isFinite(n) ? n : null;
}

export function formatMoney(value: unknown, currency = "PKR"): string {
  const n = toFiniteNumber(value);
  if (n === null) {
    if (value === null || value === undefined || value === "") return "—";
    return String(value);
  }
  return new Intl.NumberFormat(undefined, {
    style: "currency",
    currency,
    minimumFractionDigits: 0,
    maximumFractionDigits: 2,
  }).format(n);
}

export function formatQty(value: unknown, unit?: string | null): string {
  const n = toFiniteNumber(value);
  if (n === null) {
    if (value === null || value === undefined || value === "") return "—";
    return String(value);
  }
  const trimmed = new Intl.NumberFormat(undefined, {
    maximumFractionDigits: 2,
  }).format(n);
  return unit ? `${trimmed} ${unit}` : trimmed;
}

export function formatDate(value: string | null | undefined): string {
  if (!value) return "—";
  const d = value.includes("T") ? parseISO(value) : parseISO(`${value}T00:00:00`);
  if (!isValid(d)) return value;
  return format(d, "dd MMM yyyy");
}

export function formatDateTime(value: string | null | undefined): string {
  if (!value) return "—";
  const d = parseISO(value);
  if (!isValid(d)) return value;
  return format(d, "dd MMM yyyy · HH:mm");
}

export function todayIso(): string {
  return format(new Date(), "yyyy-MM-dd");
}
