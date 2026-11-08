import { apiDelete, apiGet, apiPatch, apiPost } from "./client";
import type { SyncOpResult } from "./types";

export type ListEnvelope<T> = {
  items?: T[];
  customers?: T[];
  cattle?: T[];
  sales?: T[];
  payments?: T[];
  expenses?: T[];
  categories?: T[];
  itemsList?: T[];
  activities?: T[];
  members?: T[];
  invitations?: T[];
  [key: string]: unknown;
};

export function restUpsert(
  collectionPath: string,
  payload: Record<string, unknown>,
  id?: string,
) {
  return apiPost<SyncOpResult>(collectionPath, {
    id,
    expectedVersion: 0,
    payload: id ? { ...payload, id } : payload,
  });
}

export function restPatch(
  itemPath: string,
  payload: Record<string, unknown>,
  expectedVersion?: number | null,
) {
  return apiPatch<SyncOpResult>(itemPath, {
    expectedVersion,
    payload,
  });
}

export function restDelete(itemPath: string, expectedVersion?: number | null) {
  return apiDelete<SyncOpResult>(itemPath, { expectedVersion });
}

export const resources = {
  customers: () => apiGet<ListEnvelope<Record<string, unknown>>>("/v1/customers"),
  customer: (id: string) => apiGet<Record<string, unknown>>(`/v1/customers/${id}`),
  milkSales: (q = "") =>
    apiGet<ListEnvelope<Record<string, unknown>>>(`/v1/milk-sales${q}`),
  payments: (q = "") =>
    apiGet<ListEnvelope<Record<string, unknown>>>(`/v1/payments${q}`),
  expenses: (q = "") =>
    apiGet<ListEnvelope<Record<string, unknown>>>(`/v1/expenses${q}`),
  expenseCategories: () =>
    apiGet<ListEnvelope<Record<string, unknown>>>("/v1/expense-categories"),
  cattle: () => apiGet<ListEnvelope<Record<string, unknown>>>("/v1/cattle"),
  cattleOne: (id: string) => apiGet<Record<string, unknown>>(`/v1/cattle/${id}`),
  cattleProduction: (id: string) =>
    apiGet<ListEnvelope<Record<string, unknown>>>(`/v1/cattle/${id}/production`),
  productionDaily: (date: string) =>
    apiGet<Record<string, unknown>>(`/v1/production/daily?date=${date}`),
  inventoryCategories: () =>
    apiGet<ListEnvelope<Record<string, unknown>>>("/v1/inventory/categories"),
  inventoryItems: () =>
    apiGet<ListEnvelope<Record<string, unknown>>>("/v1/inventory/items"),
  inventoryMovements: (itemId: string) =>
    apiGet<ListEnvelope<Record<string, unknown>>>(
      `/v1/inventory/items/${itemId}/movements`,
    ),
  lowStock: () =>
    apiGet<ListEnvelope<Record<string, unknown>>>("/v1/inventory/alerts/low-stock"),
  careActivities: () =>
    apiGet<ListEnvelope<Record<string, unknown>>>("/v1/care/activities"),
  healthEvents: () =>
    apiGet<ListEnvelope<Record<string, unknown>>>("/v1/health-events"),
  breedingEvents: () =>
    apiGet<ListEnvelope<Record<string, unknown>>>("/v1/breeding-events"),
  feedTypes: () =>
    apiGet<ListEnvelope<Record<string, unknown>>>("/v1/feed-types"),
  feedConsumptions: () =>
    apiGet<ListEnvelope<Record<string, unknown>>>("/v1/feed-consumptions"),
  financeDaily: (date: string) =>
    apiGet<Record<string, unknown>>(`/v1/finance/daily?date=${date}`),
  financeDashboard: () => apiGet<Record<string, unknown>>("/v1/finance/dashboard"),
  financeSummary: (from: string, to: string) =>
    apiGet<Record<string, unknown>>(
      `/v1/finance/summary?from=${from}&to=${to}`,
    ),
  financePnl: (from: string, to: string) =>
    apiGet<Record<string, unknown>>(`/v1/finance/pnl?from=${from}&to=${to}`),
  activities: (q = "") =>
    apiGet<ListEnvelope<Record<string, unknown>>>(`/v1/activities${q}`),
  alerts: () => apiGet<ListEnvelope<Record<string, unknown>>>("/v1/alerts"),
  farm: () => apiGet<Record<string, unknown>>("/v1/farm"),
  patchFarm: (body: Record<string, unknown>) => apiPatch("/v1/farm", body),
  teamMembers: () =>
    apiGet<ListEnvelope<Record<string, unknown>>>("/v1/team/members"),
  teamInvitations: () =>
    apiGet<ListEnvelope<Record<string, unknown>>>("/v1/team/invitations"),
  reportTypes: () => apiGet<Record<string, unknown>>("/v1/reports/types"),
  monthClosingMonths: () =>
    apiGet<ListEnvelope<Record<string, unknown>>>("/v1/month-closing/months"),
  monthClosingSettings: () =>
    apiGet<Record<string, unknown>>("/v1/month-closing/settings"),
};
