import { apiGet, apiPost } from "./client";
import type { AuthSession, MeResponse, MembershipListItem } from "./types";

export function login(identifier: string, password: string, membershipId?: string) {
  return apiPost<AuthSession>(
    "/v1/auth/login",
    {
      identifier,
      password,
      membershipId,
      client: "web",
      cookieSession: true,
    },
    true,
  );
}

export function refreshSession() {
  return apiPost<AuthSession>(
    "/v1/auth/refresh",
    { client: "web", cookieSession: true },
    true,
  );
}

export function logout() {
  return apiPost<void>("/v1/auth/logout", { client: "web" }, true);
}

export function fetchMe() {
  return apiGet<MeResponse>("/v1/me");
}

export function fetchMemberships() {
  return apiGet<{ memberships: MembershipListItem[] }>("/v1/me/memberships");
}

export function switchFarm(membershipId: string) {
  return apiPost<AuthSession>("/v1/auth/switch-farm", {
    membershipId,
    client: "web",
    cookieSession: true,
  });
}
