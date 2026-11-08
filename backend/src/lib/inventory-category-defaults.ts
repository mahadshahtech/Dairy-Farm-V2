export const DEFAULT_INVENTORY_CATEGORIES = [
  { slug: "feed", name: "Feed" },
  { slug: "medication", name: "Medication" },
  { slug: "supplements", name: "Supplements" },
  { slug: "supplies", name: "Supplies" },
  { slug: "other", name: "Other" },
] as const;

export type DefaultInventoryCategory =
  (typeof DEFAULT_INVENTORY_CATEGORIES)[number];
