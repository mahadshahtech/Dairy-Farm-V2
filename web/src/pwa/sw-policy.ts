/** Paths that must never be cached by the service worker (API + probes). */
export const NETWORK_ONLY_PATH_PREFIXES = ["/v1/"] as const;

export const NETWORK_ONLY_EXACT_PATHS = ["/health", "/live", "/ready"] as const;

export function mustNeverCachePath(pathname: string): boolean {
  if (NETWORK_ONLY_EXACT_PATHS.includes(pathname as (typeof NETWORK_ONLY_EXACT_PATHS)[number])) {
    return true;
  }
  return NETWORK_ONLY_PATH_PREFIXES.some((prefix) => pathname.startsWith(prefix));
}
