export const SYNC_ENTITY_TYPES = [
  "sync_probe",
  "customer",
  "milk_sale",
  "customer_payment",
  "expense_category",
  "inventory_category",
  "inventory_item",
  "expense",
  "inventory_movement",
  "care_activity",
  "cattle",
  "milk_production",
  "feed_type",
  "feed_consumption",
  "health_event",
  "breeding_event",
] as const;
export type SyncEntityType = (typeof SYNC_ENTITY_TYPES)[number];

export type SyncPushOperation = {
  operationId: string;
  entityType: string;
  op: "upsert" | "delete";
  entityId: string;
  expectedVersion?: number | null;
  payload?: Record<string, unknown>;
};

export type SyncOpResult =
  | {
      operationId: string;
      status: "applied" | "duplicate";
      entityType: SyncEntityType;
      entityId: string;
      version: number;
      deleted: boolean;
      record?: Record<string, unknown>;
    }
  | {
      operationId: string;
      status: "conflict" | "rejected";
      entityType: string;
      entityId: string;
      code: string;
      message: string;
      serverVersion?: number;
      serverRecord?: Record<string, unknown> | null;
    };

export class SyncOpError extends Error {
  constructor(readonly syncResult: SyncOpResult) {
    super(
      syncResult.status === "conflict" || syncResult.status === "rejected"
        ? syncResult.message
        : "sync_operation_error",
    );
  }
}

export function isEntityType(value: string): value is SyncEntityType {
  return (SYNC_ENTITY_TYPES as readonly string[]).includes(value);
}

export function entityPriority(entityType: string): number {
  switch (entityType) {
    case "customer":
      return 0;
    case "expense_category":
      return 1;
    case "inventory_category":
      return 2;
    case "inventory_item":
      return 3;
    case "cattle":
      return 4;
    case "milk_sale":
      return 5;
    case "customer_payment":
      return 6;
    case "expense":
      return 7;
    case "inventory_movement":
      return 8;
    case "care_activity":
      return 9;
    case "milk_production":
      return 10;
    case "feed_type":
      return 11;
    case "feed_consumption":
      return 12;
    case "health_event":
      return 13;
    case "breeding_event":
      return 14;
    case "sync_probe":
      return 15;
    default:
      return 99;
  }
}
