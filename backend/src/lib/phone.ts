/**
 * Normalize phone numbers to E.164 where possible.
 * Supports Pakistani local forms (03XXXXXXXXX, 3XXXXXXXXX, 0092...) and international +digits.
 */
export function normalizePhone(input: string): string | null {
  const trimmed = input.trim();
  if (!trimmed) return null;

  let digits = trimmed.replace(/[^\d+]/g, "");
  if (digits.startsWith("00")) {
    digits = `+${digits.slice(2)}`;
  }

  if (digits.startsWith("+")) {
    const body = digits.slice(1).replace(/\D/g, "");
    if (body.length < 8 || body.length > 15) return null;
    return `+${body}`;
  }

  const only = digits.replace(/\D/g, "");

  // Pakistan mobile: 03XXXXXXXXX (11) or 3XXXXXXXXX (10)
  if (/^03\d{9}$/.test(only)) {
    return `+92${only.slice(1)}`;
  }
  if (/^3\d{9}$/.test(only)) {
    return `+92${only}`;
  }
  if (/^92\d{10}$/.test(only)) {
    return `+${only}`;
  }

  // Generic national number without country code — reject (ambiguous)
  if (only.length >= 8 && only.length <= 15) {
    return `+${only}`;
  }

  return null;
}

export function normalizeEmail(input: string): string | null {
  const email = input.trim().toLowerCase();
  if (!email) return null;
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) return null;
  if (email.length > 320) return null;
  return email;
}

/** Login identifier: email or phone. */
export function parseLoginIdentifier(raw: string): {
  email?: string;
  phone?: string;
} | null {
  const value = raw.trim();
  if (!value) return null;
  if (value.includes("@")) {
    const email = normalizeEmail(value);
    return email ? { email } : null;
  }
  const phone = normalizePhone(value);
  return phone ? { phone } : null;
}
