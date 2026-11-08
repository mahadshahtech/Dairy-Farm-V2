import { forbidden } from "../lib/http-error.js";
import type { MembershipPermissions } from "../db/schema/memberships.js";

export type PermissionSubject = {
  role: "OWNER" | "MANAGER" | "EMPLOYEE";
  permissions: Record<string, boolean>;
};

function ownerBypass(membership: PermissionSubject): boolean {
  return membership.role === "OWNER";
}

function flag(
  membership: PermissionSubject,
  key: keyof MembershipPermissions,
): boolean {
  if (ownerBypass(membership)) return true;
  return Boolean(membership.permissions?.[key]);
}

export function assertCanViewCustomers(m: PermissionSubject): void {
  if (!flag(m, "customersView") && !flag(m, "customersEdit")) {
    throw forbidden("Missing customersView permission");
  }
}

export function assertCanEditCustomers(m: PermissionSubject): void {
  if (!flag(m, "customersEdit")) {
    throw forbidden("Missing customersEdit permission");
  }
}

export function assertCanViewMilkSales(m: PermissionSubject): void {
  if (!flag(m, "milkSalesView") && !flag(m, "milkSalesEdit")) {
    throw forbidden("Missing milkSalesView permission");
  }
}

export function assertCanEditMilkSales(m: PermissionSubject): void {
  if (!flag(m, "milkSalesEdit")) {
    throw forbidden("Missing milkSalesEdit permission");
  }
}

export function assertCanViewPayments(m: PermissionSubject): void {
  if (
    !flag(m, "financeView") &&
    !flag(m, "paymentsEdit") &&
    !flag(m, "customersView")
  ) {
    throw forbidden("Missing payment view permission");
  }
}

export function assertCanEditPayments(m: PermissionSubject): void {
  if (!flag(m, "paymentsEdit")) {
    throw forbidden("Missing paymentsEdit permission");
  }
}

export function canEditPayments(m: PermissionSubject): boolean {
  return flag(m, "paymentsEdit");
}

export function canEditCustomers(m: PermissionSubject): boolean {
  return flag(m, "customersEdit");
}

export function canEditMilkSales(m: PermissionSubject): boolean {
  return flag(m, "milkSalesEdit");
}

export function assertCanViewExpenses(m: PermissionSubject): void {
  if (!flag(m, "expensesView") && !flag(m, "expensesEdit")) {
    throw forbidden("Missing expensesView permission");
  }
}

export function assertCanEditExpenses(m: PermissionSubject): void {
  if (!flag(m, "expensesEdit")) {
    throw forbidden("Missing expensesEdit permission");
  }
}

export function assertCanEditExpenseCategories(m: PermissionSubject): void {
  if (m.role === "OWNER") return;
  if (!flag(m, "expenseCategoriesEdit")) {
    throw forbidden("Missing expenseCategoriesEdit permission");
  }
}

export function assertCanViewFinance(m: PermissionSubject): void {
  if (m.role === "OWNER") return;
  if (!flag(m, "financeView")) {
    throw forbidden("Missing financeView permission");
  }
}

export function assertCanExportReports(m: PermissionSubject): void {
  if (m.role === "OWNER") return;
  if (!flag(m, "reportsExport")) {
    throw forbidden("Missing reportsExport permission");
  }
}

/** Owner always; Manager only with explicit teamManage. Employees never. */
export function assertCanManageTeam(m: PermissionSubject): void {
  if (m.role === "OWNER") return;
  if (m.role === "MANAGER" && flag(m, "teamManage")) return;
  throw forbidden("Missing teamManage permission");
}

export function assertCanEditFarmSettings(m: PermissionSubject): void {
  if (m.role === "OWNER") return;
  if (flag(m, "settingsFarm")) return;
  throw forbidden("Missing settingsFarm permission");
}

/**
 * Managers with teamManage may only administer EMPLOYEE memberships.
 * Only OWNER may manage MANAGER/OWNER roles or grant teamManage/settingsFarm.
 */
export function assertCanAdministerTarget(
  actor: PermissionSubject,
  targetRole: "OWNER" | "MANAGER" | "EMPLOYEE",
): void {
  assertCanManageTeam(actor);
  if (actor.role === "OWNER") return;
  if (targetRole !== "EMPLOYEE") {
    throw forbidden("Managers may only administer employees");
  }
}

export function assertCanViewCattle(m: PermissionSubject): void {
  if (!flag(m, "cattleView") && !flag(m, "cattleEdit")) {
    throw forbidden("Missing cattleView permission");
  }
}

export function assertCanEditCattle(m: PermissionSubject): void {
  if (!flag(m, "cattleEdit")) {
    throw forbidden("Missing cattleEdit permission");
  }
}

export function assertCanEditProduction(m: PermissionSubject): void {
  if (!flag(m, "productionEdit")) {
    throw forbidden("Missing productionEdit permission");
  }
}

/** Viewing production uses cattleView or productionEdit. */
export function assertCanViewProduction(m: PermissionSubject): void {
  if (
    !flag(m, "cattleView") &&
    !flag(m, "cattleEdit") &&
    !flag(m, "productionEdit")
  ) {
    throw forbidden("Missing production view permission");
  }
}

export function assertCanEditFeed(m: PermissionSubject): void {
  if (!flag(m, "feedEdit")) {
    throw forbidden("Missing feedEdit permission");
  }
}

export function assertCanViewFeed(m: PermissionSubject): void {
  if (!flag(m, "feedEdit") && !flag(m, "cattleView")) {
    throw forbidden("Missing feed view permission");
  }
}

export function assertCanEditHealth(m: PermissionSubject): void {
  if (!flag(m, "healthEdit")) {
    throw forbidden("Missing healthEdit permission");
  }
}

export function assertCanViewHealth(m: PermissionSubject): void {
  if (!flag(m, "healthEdit") && !flag(m, "cattleView")) {
    throw forbidden("Missing health view permission");
  }
}

export function assertCanEditBreeding(m: PermissionSubject): void {
  if (!flag(m, "breedingEdit")) {
    throw forbidden("Missing breedingEdit permission");
  }
}

export function assertCanViewBreeding(m: PermissionSubject): void {
  if (!flag(m, "breedingEdit") && !flag(m, "cattleView")) {
    throw forbidden("Missing breeding view permission");
  }
}

export function assertCanViewInventory(m: PermissionSubject): void {
  if (
    !flag(m, "inventoryView") &&
    !flag(m, "inventoryEdit") &&
    !flag(m, "inventoryAdjust")
  ) {
    throw forbidden("Missing inventoryView permission");
  }
}

export function assertCanEditInventory(m: PermissionSubject): void {
  if (!flag(m, "inventoryEdit")) {
    throw forbidden("Missing inventoryEdit permission");
  }
}

export function assertCanAdjustInventory(m: PermissionSubject): void {
  if (!flag(m, "inventoryAdjust")) {
    throw forbidden("Missing inventoryAdjust permission");
  }
}
