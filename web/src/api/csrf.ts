const CSRF_COOKIE = "df_csrf";

/** Read readable CSRF cookie (not HttpOnly). Tokens never go to localStorage. */
export function readCsrfToken(): string | undefined {
  if (typeof document === "undefined") return undefined;
  const parts = document.cookie.split(";").map((p) => p.trim());
  for (const part of parts) {
    if (part.startsWith(`${CSRF_COOKIE}=`)) {
      return decodeURIComponent(part.slice(CSRF_COOKIE.length + 1));
    }
  }
  return undefined;
}
