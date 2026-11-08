import type { MembershipPermissions, Role } from "@/lib/permissions";

export type Farm = {
  id: string;
  name: string;
  currencyCode: string;
  volumeUnit: string;
  defaultMilkRate: string | null;
  herdSizeEstimate: number | null;
  address: string | null;
  farmType: string | null;
  timezone?: string | null;
  contactPhone?: string | null;
  contactEmail?: string | null;
};

export type Membership = {
  id: string;
  role: Role;
  permissions: MembershipPermissions;
};

export type User = {
  id: string;
  fullName: string;
  email: string | null;
  phone: string | null;
};

export type AuthSession = {
  accessToken: string;
  refreshToken: string;
  expiresIn: number;
  tokenType: "Bearer";
  csrfToken?: string;
  user: User;
  farm: Farm;
  membership: Membership;
};

export type MeResponse = {
  user: User;
  farm: Farm;
  membership: Membership;
};

export type MembershipListItem = {
  id: string;
  role: Role;
  permissions: MembershipPermissions;
  farm: Farm;
};

export type ApiErrorBody = {
  error?: string;
  message?: string;
  code?: string;
  details?: unknown;
};

export type SyncOpResult = {
  operationId: string;
  status: "applied" | "duplicate" | "conflict" | "rejected";
  entityType: string;
  entityId: string;
  version?: number;
  code?: string;
  message?: string;
  record?: Record<string, unknown>;
};
