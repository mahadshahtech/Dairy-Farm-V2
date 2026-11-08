import { Navigate, Route, Routes } from "react-router-dom";
import { useAuth } from "@/auth/AuthContext";
import { AppShell } from "@/components/layout/AppShell";
import { Spinner } from "@/components/ui/States";
import { LoginPage } from "@/pages/LoginPage";
import { DashboardPage } from "@/pages/DashboardPage";
import { CattleListPage } from "@/pages/cattle/CattleListPage";
import { CattleDetailPage } from "@/pages/cattle/CattleDetailPage";
import { MilkHubPage } from "@/pages/milk/MilkHubPage";
import { InventoryPage } from "@/pages/inventory/InventoryPage";
import { ExpensesPage } from "@/pages/expenses/ExpensesPage";
import { FinancePage } from "@/pages/finance/FinancePage";
import { ActivityPage } from "@/pages/activity/ActivityPage";
import { CarePage } from "@/pages/care/CarePage";
import { ReportsPage } from "@/pages/reports/ReportsPage";
import { TeamPage } from "@/pages/team/TeamPage";
import { SettingsPage } from "@/pages/settings/SettingsPage";
import { MonthClosingPage } from "@/pages/monthClosing/MonthClosingPage";

function Protected({ children }: { children: React.ReactNode }) {
  const { ready, user } = useAuth();
  if (!ready) {
    return (
      <div className="flex min-h-screen items-center justify-center">
        <Spinner label="Starting DairyFarm" />
      </div>
    );
  }
  if (!user) return <Navigate to="/login" replace />;
  return children;
}

export function AppRoutes() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route
        element={
          <Protected>
            <AppShell />
          </Protected>
        }
      >
        <Route index element={<DashboardPage />} />
        <Route path="cattle" element={<CattleListPage />} />
        <Route path="cattle/:id" element={<CattleDetailPage />} />
        <Route path="milk" element={<MilkHubPage />} />
        <Route path="inventory" element={<InventoryPage />} />
        <Route path="expenses" element={<ExpensesPage />} />
        <Route path="finance" element={<FinancePage />} />
        <Route path="activity" element={<ActivityPage />} />
        <Route path="care" element={<CarePage />} />
        <Route path="reports" element={<ReportsPage />} />
        <Route path="team" element={<TeamPage />} />
        <Route path="settings" element={<SettingsPage />} />
        <Route path="month-closing" element={<MonthClosingPage />} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
