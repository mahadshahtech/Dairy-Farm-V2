export const DEFAULT_EXPENSE_CATEGORIES = [
  { slug: "feed_fodder", name: "Feed & Fodder" },
  { slug: "medication_veterinary", name: "Medication & Veterinary" },
  { slug: "insemination_breeding", name: "Insemination & Breeding" },
  { slug: "labour_salaries", name: "Labour & Salaries" },
  { slug: "maintenance_repairs", name: "Maintenance & Repairs" },
  { slug: "electricity_utilities", name: "Electricity & Utilities" },
  { slug: "transport", name: "Transport" },
  { slug: "equipment", name: "Equipment" },
  { slug: "other_expenses", name: "Other Expenses" },
] as const;

export type DefaultExpenseCategory = (typeof DEFAULT_EXPENSE_CATEGORIES)[number];
