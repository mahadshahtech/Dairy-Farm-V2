import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import {
  Bar,
  BarChart,
  CartesianGrid,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { apiGet } from "@/api/client";
import { resources } from "@/api/resources";
import { useAuth } from "@/auth/AuthContext";
import { Badge } from "@/components/ui/Badge";
import { Card, CardTitle } from "@/components/ui/Card";
import { EmptyState, ErrorState, PageHeader, Spinner } from "@/components/ui/States";
import { formatDateTime, formatMoney, formatQty, todayIso } from "@/lib/format";
import { asRows, str } from "@/lib/lists";

type TrendPoint = {
  yearMonth: string;
  billedRevenue: string;
  operatingProfit: string;
  litresSold: string;
};

export function DashboardPage() {
  const { farm } = useAuth();
  const date = todayIso();
  const currency = farm?.currencyCode ?? "PKR";

  const dashboard = useQuery({
    queryKey: ["finance-dashboard", date],
    queryFn: () => resources.financeDashboard(),
  });
  const daily = useQuery({
    queryKey: ["finance-daily", date],
    queryFn: () => resources.financeDaily(date),
  });
  const lowStock = useQuery({
    queryKey: ["low-stock"],
    queryFn: () => resources.lowStock(),
  });
  const activities = useQuery({
    queryKey: ["activities-recent"],
    queryFn: () => resources.activities("?limit=8"),
  });
  const trends = useQuery({
    queryKey: ["finance-trends"],
    queryFn: () =>
      apiGet<{ points?: TrendPoint[] }>("/v1/finance/trends?months=6"),
  });

  const pending =
    dashboard.isLoading || daily.isLoading || lowStock.isLoading || activities.isLoading;
  const err = dashboard.error ?? daily.error ?? lowStock.error ?? activities.error;

  if (pending) return <Spinner label="Loading dashboard" />;
  if (err) {
    return (
      <ErrorState
        message={err instanceof Error ? err.message : "Failed to load dashboard"}
        onRetry={() => {
          void dashboard.refetch();
          void daily.refetch();
          void lowStock.refetch();
          void activities.refetch();
        }}
      />
    );
  }

  const dash = dashboard.data ?? {};
  const day =
    (dash.day as Record<string, unknown> | undefined) ??
    (daily.data as Record<string, unknown> | undefined) ??
    {};
  const month = (dash.month as Record<string, unknown> | undefined) ?? {};
  const stockRows = asRows(lowStock.data, ["alerts"]);
  const activityRows = asRows(activities.data);
  const chartPoints = (trends.data?.points ?? []).map((p) => ({
    label: p.yearMonth,
    revenue: Number(p.billedRevenue),
    profit: Number(p.operatingProfit),
    litres: Number(p.litresSold),
  }));

  const stat = (label: string, value: string) => (
    <Card key={label}>
      <p className="text-xs text-muted">{label}</p>
      <p className="mt-1 font-display text-xl font-semibold text-forest">{value}</p>
    </Card>
  );

  return (
    <div>
      <PageHeader
        title="Dashboard"
        subtitle={`Today · ${date}${farm?.timezone ? ` (${farm.timezone})` : ""}`}
      />

      <div className="mb-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        {stat("Billed revenue", formatMoney(String(day.billedRevenue ?? "0"), currency))}
        {stat("Payments collected", formatMoney(String(day.paymentsCollected ?? "0"), currency))}
        {stat("Operating expenses", formatMoney(String(day.operatingExpenses ?? "0"), currency))}
        {stat("Operating profit", formatMoney(String(day.operatingProfit ?? "0"), currency))}
      </div>

      <div className="mb-4 grid gap-3 lg:grid-cols-3">
        <Card className="lg:col-span-2">
          <CardTitle>Monthly trend</CardTitle>
          {chartPoints.length === 0 ? (
            <EmptyState title="No trend data yet" description="Revenue trends appear after recorded sales." />
          ) : (
            <div className="mt-3 h-56">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={chartPoints}>
                  <CartesianGrid strokeDasharray="3 3" vertical={false} />
                  <XAxis dataKey="label" tick={{ fontSize: 11 }} />
                  <YAxis tick={{ fontSize: 11 }} width={48} />
                  <Tooltip
                    formatter={(v, name) =>
                      String(name) === "litres"
                        ? formatQty(v, farm?.volumeUnit ?? "L")
                        : formatMoney(v, currency)
                    }
                  />
                  <Bar dataKey="revenue" name="Revenue" fill="#2F6B56" radius={[4, 4, 0, 0]} />
                  <Bar dataKey="profit" name="Profit" fill="#6AB088" radius={[4, 4, 0, 0]} />
                </BarChart>
              </ResponsiveContainer>
            </div>
          )}
        </Card>

        <Card>
          <CardTitle>Month to date</CardTitle>
          <dl className="mt-3 space-y-2 text-sm">
            <div className="flex justify-between gap-2">
              <dt className="text-muted">Revenue</dt>
              <dd className="font-medium">{formatMoney(String(month.billedRevenue ?? "0"), currency)}</dd>
            </div>
            <div className="flex justify-between gap-2">
              <dt className="text-muted">Expenses</dt>
              <dd className="font-medium">{formatMoney(String(month.operatingExpenses ?? "0"), currency)}</dd>
            </div>
            <div className="flex justify-between gap-2">
              <dt className="text-muted">Litres sold</dt>
              <dd className="font-medium">{formatQty(month.litresSold, farm?.volumeUnit ?? "L")}</dd>
            </div>
            <div className="flex justify-between gap-2">
              <dt className="text-muted">Outstanding</dt>
              <dd className="font-medium">
                {formatMoney(String(dash.outstandingReceivables ?? "0"), currency)}
              </dd>
            </div>
          </dl>
          {chartPoints.length > 0 ? (
            <div className="mt-4 h-28">
              <ResponsiveContainer width="100%" height="100%">
                <LineChart data={chartPoints}>
                  <XAxis dataKey="label" hide />
                  <YAxis hide />
                  <Tooltip formatter={(v) => formatQty(v, farm?.volumeUnit ?? "L")} />
                  <Line type="monotone" dataKey="litres" stroke="#4A86C8" dot={false} strokeWidth={2} />
                </LineChart>
              </ResponsiveContainer>
            </div>
          ) : null}
        </Card>
      </div>

      <div className="grid gap-3 lg:grid-cols-2">
        <Card>
          <div className="mb-2 flex items-center justify-between">
            <CardTitle>Low stock</CardTitle>
            <Link className="text-xs font-semibold text-leaf hover:underline" to="/inventory">
              Inventory →
            </Link>
          </div>
          {stockRows.length === 0 ? (
            <p className="text-sm text-muted">All items above reorder level.</p>
          ) : (
            <ul className="space-y-2 text-sm">
              {stockRows.slice(0, 6).map((row) => (
                <li key={str(row, "itemId", str(row, "id"))} className="flex justify-between gap-2">
                  <span className="font-medium">{str(row, "name")}</span>
                  <Badge tone="warn">
                    {formatQty(row.onHand, String(row.baseUnit ?? ""))}
                  </Badge>
                </li>
              ))}
            </ul>
          )}
        </Card>

        <Card>
          <div className="mb-2 flex items-center justify-between">
            <CardTitle>Recent activity</CardTitle>
            <Link className="text-xs font-semibold text-leaf hover:underline" to="/activity">
              View all →
            </Link>
          </div>
          {activityRows.length === 0 ? (
            <p className="text-sm text-muted">No recent farm activity.</p>
          ) : (
            <ul className="space-y-2 text-sm">
              {activityRows.map((row) => (
                <li key={str(row, "id")} className="border-b border-outline/50 pb-2 last:border-0">
                  <p className="font-medium text-charcoal">{str(row, "title", str(row, "kind"))}</p>
                  <p className="text-xs text-muted">{formatDateTime(str(row, "businessAt", str(row, "createdAt")))}</p>
                </li>
              ))}
            </ul>
          )}
        </Card>
      </div>
    </div>
  );
}
