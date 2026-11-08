/**
 * Prevent spreadsheet formula injection when exporting user-controlled text.
 * Prefixes values that Excel/LibreOffice would treat as formulas.
 */
export function sanitizeSpreadsheetCell(value: unknown): string | number | null {
  if (value == null) return null;
  if (typeof value === "number" && Number.isFinite(value)) return value;
  const s = String(value);
  if (s.length === 0) return "";
  const trimmed = s.trimStart();
  if (/^[=+\-@]/.test(trimmed) || trimmed.startsWith("\t")) {
    return `'${s}`;
  }
  return s;
}

export function assertYmd(value: string, field: string): void {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) {
    throw new Error(`${field} must be YYYY-MM-DD`);
  }
}
