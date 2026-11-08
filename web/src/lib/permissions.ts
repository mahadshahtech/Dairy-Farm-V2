export type MembershipPermissions = {
  customersView?: boolean;
  customersEdit?: boolean;
  milkSalesView?: boolean;
  milkSalesEdit?: boolean;
  expensesView?: boolean;
  expensesEdit?: boolean;
  expenseCategoriesEdit?: boolean;
  cattleView?: boolean;
  cattleEdit?: boolean;
  productionEdit?: boolean;
  healthEdit?: boolean;
  breedingEdit?: boolean;
  feedEdit?: boolean;
  financeView?: boolean;
  reportsExport?: boolean;
  paymentsEdit?: boolean;
  settingsFarm?: boolean;
  teamManage?: boolean;
  inventoryView?: boolean;
  inventoryEdit?: boolean;
  inventoryAdjust?: boolean;
};

export type Role = "OWNER" | "MANAGER" | "EMPLOYEE";

export function can(
  permissions: MembershipPermissions | undefined,
  key: keyof MembershipPermissions,
): boolean {
  if (!permissions) return false;
  return Boolean(permissions[key]);
}

export function isOwner(role: Role | string | undefined): boolean {
  return role === "OWNER";
}
