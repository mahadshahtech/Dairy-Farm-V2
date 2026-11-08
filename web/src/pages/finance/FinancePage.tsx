import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { resources } from "@/api/resources";
import { useAuth } from "@/auth/AuthContext";
import { Card, CardTitle } from "@/components/ui/Card";
import { Input, Label } from "@/components/ui/Input";
import { Table, THead, Th, Td } from "@/components/ui/Table";
import { ErrorState, PageHeader, Spinner } from "@/components/ui/States";
import { formatMoney, formatQty, todayIso } from "@/lib/format";
import { asRows, str } from "@/lib/lists";

function monthStart(iso: string): string {
  return `${iso.slice(0, 7)}-01`;
}

export function FinancePage() {
  const { farm } = useAuth();
  const currency = farm?.currencyCode ?? "PKR";
  const today = todayIso();
  const [date, setDate] = useState(today);
  const [from, setFrom] = useState(monthStart(today));
  const [to, setTo] = useState(today);

  const dailyQ = useQuery({
    queryKey: ["finance-daily", date],
    queryFn: () => resources.financeDaily(date),
  });
  const pnlQ = useQuery({
    queryKey: ["finance-pnl", from, to],
    queryFn: () => resources.financePnl(from, to),
    enabled: Boolean(from && to),
  });

  const daily = dailyQ.data as Record<string, unknown> | undefined;
  const pnl = pnlQ.data as Record<string, unknown> | undefined;
  const expenseRows = Array.isArray(pnl?.expenses)
    ? (pnl.expenses as Record<string, unknown>[])
    : asRows(pnl, ["expenses"]);

  return (
    <div>
      <PageHeader title="Finance" subtitle="Daily snapshot and period P&amp;L" />

      <div className="mb-4 grid gap-3 lg:grid-cols-2">
        <Card>
          <CardTitle>Daily view</CardTitle>
          <div className="mt-3">
            <Label htmlFor="f-date">Date</Label>
            <Input id="f-date" type="date" className="max-w-xs" value={date} onChange={(e) => setDate(e.target.value)} />
          </div>
          {dailyQ.isLoading ? (
            <Spinner label="Loading daily finance" />
          ) : dailyQ.isError ? (
            <ErrorState message={dailyQ.error instanceof Error ? dailyQ.error.message : "Failed"} onRetry={() => void dailyQ.refetch()} />
          ) : (
            <dl className="mt-4 grid gap-2 text-sm sm:grid-cols-2">
              <div>
                <dt className="text-muted">Billed revenue</dt>
                <dd className="font-semibold">{formatMoney(String(daily?.billedRevenue ?? "0"), currency)}</dd>
              </div>
              <div>
                <dt className="text-muted">Payments</dt>
                <dd className="font-semibold">{formatMoney(String(daily?.paymentsCollected ?? "0"), currency)}</dd>
              </div>
              <div>
                <dt className="text-muted">Expenses</dt>
                <dd className="font-semibold">{formatMoney(String(daily?.operatingExpenses ?? "0"), currency)}</dd>
              </div>
              <div>
                <dt className="text-muted">Operating profit</dt>
                <dd className="font-semibold">{formatMoney(String(daily?.operatingProfit ?? "0"), currency)}</dd>
              </div>
              <div>
                <dt className="text-muted">Litres sold</dt>
                <dd className="font-semibold">{formatQty(daily?.litresSold, farm?.volumeUnit ?? "L")}</dd>
              </div>
              <div>
                <dt className="text-muted">Litres produced</dt>
                <dd className="font-semibold">{formatQty(daily?.litresProduced, farm?.volumeUnit ?? "L")}</dd>
              </div>
            </dl>
          )}
        </Card>

        <Card>
          <CardTitle>P&amp;L range</CardTitle>
          <div className="mt-3 grid max-w-md grid-cols-2 gap-2">
            <div>
              <Label htmlFor="from">From</Label>
              <Input id="from" type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
            </div>
            <div>
              <Label htmlFor="to">To</Label>
              <Input id="to" type="date" value={to} onChange={(e) => setTo(e.target.value)} />
            </div>
          </div>
          {pnlQ.isLoading ? (
            <Spinner label="Loading P&amp;L" />
          ) : pnlQ.isError ? (
            <ErrorState message={pnlQ.error instanceof Error ? pnlQ.error.message : "Failed"} onRetry={() => void pnlQ.refetch()} />
          ) : (
            <dl className="mt-4 space-y-2 text-sm">
              <div className="flex justify-between">
                <dt className="text-muted">Revenue</dt>
                <dd className="font-semibold">{formatMoney(String(pnl?.billedRevenue ?? "0"), currency)}</dd>
              </div>
              <div className="flex justify-between">
                <dt className="text-muted">Expense total</dt>
                <dd className="font-semibold">{formatMoney(String(pnl?.expenseTotal ?? pnl?.operatingExpenses ?? "0"), currency)}</dd>
              </div>
              <div className="flex justify-between">
                <dt className="text-muted">Operating profit</dt>
                <dd className="font-semibold">{formatMoney(String(pnl?.operatingProfit ?? "0"), currency)}</dd>
              </div>
            </dl>
          )}
        </Card>
      </div>

      {pnlQ.isSuccess && expenseRows.length > 0 ? (
        <>
          <PageHeader title="Expense breakdown" />
          <Table>
            <THead>
              <tr>
                <Th>Category</Th>
                <Th>Count</Th>
                <Th>Total</Th>
              </tr>
            </THead>
            <tbody>
              {expenseRows.map((row) => (
                <tr key={str(row, "categoryId")}>
                  <Td>{str(row, "categoryName")}</Td>
                  <Td>{str(row, "count", "0")}</Td>
                  <Td>{formatMoney(String(row.totalAmount ?? ""), currency)}</Td>
                </tr>
              ))}
            </tbody>
          </Table>
        </>
      ) : null}
    </div>
  );
}
