import { createHash, randomBytes, timingSafeEqual } from "node:crypto";
import { HttpError } from "./http-error.js";

export function generateCsrfToken(): string {
  return randomBytes(32).toString("base64url");
}

export function assertCsrfMatch(
  headerToken: string | undefined,
  cookieToken: string | undefined,
): void {
  if (!headerToken || !cookieToken) {
    throw new HttpError(403, "csrf_required", "CSRF token required");
  }
  const a = Buffer.from(headerToken);
  const b = Buffer.from(cookieToken);
  if (a.length !== b.length || !timingSafeEqual(a, b)) {
    throw new HttpError(403, "csrf_invalid", "CSRF token mismatch");
  }
}

/** Hash helper for tests / logging without exposing raw tokens. */
export function csrfFingerprint(token: string): string {
  return createHash("sha256").update(token).digest("hex").slice(0, 12);
}
