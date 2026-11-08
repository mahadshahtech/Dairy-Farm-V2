/** Normalize varied list envelopes from DairyFarm API responses. */
export function asRows(data: unknown, keys: string[] = []): Record<string, unknown>[] {
  if (!data) return [];
  if (Array.isArray(data)) return data as Record<string, unknown>[];
  if (typeof data !== "object") return [];
  const obj = data as Record<string, unknown>;
  for (const key of [
    ...keys,
    "items",
    "customers",
    "cattle",
    "productions",
    "sales",
    "payments",
    "expenses",
    "categories",
    "items",
    "activities",
    "members",
    "invitations",
    "alerts",
    "months",
    "events",
    "movements",
  ]) {
    const v = obj[key];
    if (Array.isArray(v)) return v as Record<string, unknown>[];
  }
  return [];
}

export function str(row: Record<string, unknown>, key: string, fallback = "—"): string {
  const v = row[key];
  if (v === null || v === undefined || v === "") return fallback;
  return String(v);
}
