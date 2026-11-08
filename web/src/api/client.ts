import { readCsrfToken } from "./csrf";
import type { ApiErrorBody } from "./types";

export class ApiError extends Error {
  status: number;
  body: ApiErrorBody;

  constructor(status: number, body: ApiErrorBody) {
    super(body.message || body.error || `HTTP ${status}`);
    this.status = status;
    this.body = body;
  }
}

type RequestOptions = {
  method?: string;
  body?: unknown;
  headers?: Record<string, string>;
  /** Skip CSRF for GET-like or public auth bootstrap */
  skipCsrf?: boolean;
};

const MUTATING = new Set(["POST", "PUT", "PATCH", "DELETE"]);

export async function apiRequest<T>(
  path: string,
  options: RequestOptions = {},
): Promise<T> {
  const method = options.method ?? (options.body ? "POST" : "GET");

  // Honest offline gate: never queue mutations; avoid duplicate submits on reconnect.
  if (
    typeof navigator !== "undefined" &&
    !navigator.onLine &&
    MUTATING.has(method)
  ) {
    throw new ApiError(503, {
      error: "offline",
      message:
        "You are offline. Changes were not sent. Reconnect and try again — nothing was queued.",
    });
  }

  const headers: Record<string, string> = {
    Accept: "application/json",
    ...options.headers,
  };

  if (options.body !== undefined) {
    headers["Content-Type"] = "application/json";
  }

  if (MUTATING.has(method) && !options.skipCsrf) {
    const csrf = readCsrfToken();
    if (csrf) headers["X-CSRF-Token"] = csrf;
  }

  let response: Response;
  try {
    response = await fetch(path, {
      method,
      headers,
      credentials: "include",
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
    });
  } catch {
    throw new ApiError(503, {
      error: "network_unavailable",
      message: "Network unavailable. Check your connection and try again.",
    });
  }

  if (response.status === 204) {
    return undefined as T;
  }

  const text = await response.text();
  let parsed: unknown = null;
  if (text) {
    try {
      parsed = JSON.parse(text);
    } catch {
      parsed = { message: text };
    }
  }

  if (!response.ok) {
    throw new ApiError(response.status, (parsed as ApiErrorBody) ?? {});
  }

  return parsed as T;
}

export function apiGet<T>(path: string): Promise<T> {
  return apiRequest<T>(path, { method: "GET" });
}

export function apiPost<T>(path: string, body?: unknown, skipCsrf = false): Promise<T> {
  return apiRequest<T>(path, { method: "POST", body, skipCsrf });
}

export function apiPatch<T>(path: string, body?: unknown): Promise<T> {
  return apiRequest<T>(path, { method: "PATCH", body });
}

export function apiDelete<T>(path: string, body?: unknown): Promise<T> {
  return apiRequest<T>(path, { method: "DELETE", body });
}
