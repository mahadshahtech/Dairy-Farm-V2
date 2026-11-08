import { NavLink, Outlet, useLocation, useNavigate } from "react-router-dom";
import { useMemo, useState } from "react";
import { useAuth } from "@/auth/AuthContext";
import { Button } from "@/components/ui/Button";
import { Select } from "@/components/ui/Input";
import { ConnectivityBanner } from "@/components/pwa/ConnectivityBanner";
import { InstallHelpButton } from "@/components/pwa/InstallHelp";
import { can } from "@/lib/permissions";
import { cn } from "@/lib/cn";
import { useOnline } from "@/pwa/online";

type NavItem = { to: string; label: string; short?: string; show?: boolean };

export function AppShell() {
  const { farm, membership, memberships, logout, switchFarm } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [open, setOpen] = useState(false);
  const online = useOnline();
  const perms = membership?.permissions;

  const items: NavItem[] = useMemo(
    () =>
      [
        { to: "/", label: "Dashboard", short: "Home" },
        { to: "/cattle", label: "Cattle", show: can(perms, "cattleView") },
        {
          to: "/milk",
          label: "Milk",
          show: can(perms, "milkSalesView") || can(perms, "customersView"),
        },
        { to: "/inventory", label: "Inventory", short: "Stock", show: can(perms, "inventoryView") },
        { to: "/expenses", label: "Expenses", show: can(perms, "expensesView") },
        { to: "/finance", label: "Finance", show: can(perms, "financeView") },
        { to: "/activity", label: "Activity" },
        { to: "/care", label: "Care", show: can(perms, "cattleView") },
        { to: "/reports", label: "Reports", show: can(perms, "reportsExport") },
        { to: "/team", label: "Team", show: can(perms, "teamManage") },
        { to: "/month-closing", label: "Month close", short: "Close", show: can(perms, "financeView") },
        { to: "/settings", label: "Settings", show: can(perms, "settingsFarm") },
      ].filter((i) => i.show !== false),
    [perms],
  );

  // Build bottom bar: Home, Cattle, Milk, Finance, More (opens drawer)
  const bottomItems = [
    items.find((i) => i.to === "/"),
    items.find((i) => i.to === "/cattle"),
    items.find((i) => i.to === "/milk"),
    items.find((i) => i.to === "/finance") ?? items.find((i) => i.to === "/expenses"),
  ].filter(Boolean) as NavItem[];

  const isMoreActive = !bottomItems.some(
    (i) => i.to === location.pathname || (i.to !== "/" && location.pathname.startsWith(i.to)),
  ) && location.pathname !== "/";

  return (
    <div className="mx-auto flex min-h-dvh max-w-[1600px]">
      <aside
        className={cn(
          "fixed inset-y-0 left-0 z-40 w-[min(18rem,88vw)] border-r border-outline bg-[#123026] text-cream transition-transform lg:static lg:translate-x-0",
          open ? "translate-x-0" : "-translate-x-full",
        )}
        style={{ paddingTop: "env(safe-area-inset-top)" }}
      >
        <div className="flex h-14 items-center justify-between px-4">
          <div className="min-w-0">
            <p className="font-display text-lg font-semibold tracking-tight">DairyFarm</p>
            <p className="truncate text-[11px] text-cream/70">{farm?.name}</p>
          </div>
          <button
            type="button"
            className="touch-target rounded-md px-2 text-cream lg:hidden"
            onClick={() => setOpen(false)}
            aria-label="Close menu"
          >
            ✕
          </button>
        </div>
        <nav className="flex flex-col gap-1 px-2 pb-8" aria-label="Main">
          {items.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.to === "/"}
              onClick={() => setOpen(false)}
              className={({ isActive }) =>
                cn(
                  "min-h-11 rounded-md px-3 py-2.5 text-sm font-medium text-cream/85 hover:bg-white/10",
                  isActive && "bg-white/15 text-white",
                )
              }
            >
              {item.label}
            </NavLink>
          ))}
        </nav>
      </aside>

      {open ? (
        <button
          type="button"
          className="fixed inset-0 z-30 bg-charcoal/40 lg:hidden"
          aria-label="Dismiss menu"
          onClick={() => setOpen(false)}
        />
      ) : null}

      <div className="flex min-w-0 flex-1 flex-col">
        <ConnectivityBanner />
        <header
          className="sticky top-0 z-20 flex min-h-14 items-center gap-2 border-b border-outline/80 bg-cream/90 px-3 backdrop-blur sm:gap-3 sm:px-5"
          style={{ paddingTop: "max(0px, env(safe-area-inset-top))" }}
        >
          <button
            type="button"
            className="touch-target hidden rounded-md border border-outline bg-white px-3 text-sm font-medium max-lg:inline-flex max-lg:items-center"
            onClick={() => setOpen(true)}
            aria-label="Open menu"
          >
            Menu
          </button>
          <div className="min-w-0 flex-1">
            <p className="truncate text-sm font-semibold text-forest">{farm?.name ?? "Farm"}</p>
            <p className="truncate text-xs text-muted">
              {membership?.role ?? "—"} · {farm?.timezone ?? "local time"}
              {!online ? " · Offline" : ""}
            </p>
          </div>
          {memberships.length > 1 ? (
            <Select
              aria-label="Switch farm"
              className="max-w-[42vw] sm:max-w-[180px]"
              value={membership?.id ?? ""}
              onChange={async (e) => {
                const id = e.target.value;
                if (!id || id === membership?.id) return;
                await switchFarm(id);
                navigate("/");
              }}
            >
              {memberships.map((m) => (
                <option key={m.id} value={m.id}>
                  {m.farm.name}
                </option>
              ))}
            </Select>
          ) : null}
          <InstallHelpButton />
          <Button
            variant="secondary"
            className="min-h-11"
            type="button"
            onClick={async () => {
              await logout();
              navigate("/login");
            }}
          >
            Log out
          </Button>
        </header>

        <main className="flex-1 px-3 py-4 pb-24 sm:px-5 sm:py-5 lg:pb-5">
          <Outlet />
        </main>

        {/* Mobile bottom navigation */}
        <nav
          className="fixed inset-x-0 bottom-0 z-30 border-t border-outline bg-white/95 backdrop-blur lg:hidden"
          aria-label="Primary"
          style={{ paddingBottom: "env(safe-area-inset-bottom)" }}
        >
          <div className="mx-auto grid max-w-[1600px] grid-cols-5 gap-1 px-1 py-1">
            {bottomItems.map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                end={item.to === "/"}
                className={({ isActive }) =>
                  cn(
                    "flex min-h-12 flex-col items-center justify-center rounded-md px-1 text-[11px] font-semibold text-muted",
                    isActive && "bg-soft-sage text-forest",
                  )
                }
              >
                {item.short ?? item.label}
              </NavLink>
            ))}
            <button
              type="button"
              className={cn(
                "flex min-h-12 flex-col items-center justify-center rounded-md px-1 text-[11px] font-semibold text-muted",
                (open || isMoreActive) && "bg-soft-sage text-forest",
              )}
              onClick={() => setOpen(true)}
            >
              More
            </button>
          </div>
        </nav>
      </div>
    </div>
  );
}
