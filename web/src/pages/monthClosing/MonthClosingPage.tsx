import { useQuery } from "@tanstack/react-query";
import { resources } from "@/api/resources";
import { Badge } from "@/components/ui/Badge";
import { Card, CardTitle } from "@/components/ui/Card";
import { Table, THead, Th, Td } from "@/components/ui/Table";
import { EmptyState, ErrorState, PageHeader, Spinner } from "@/components/ui/States";
import { formatDateTime } from "@/lib/format";
import { asRows, str } from "@/lib/lists";

export function MonthClosingPage() {
  const monthsQ = useQuery({
    queryKey: ["month-closing-months"],
    queryFn: () => resources.monthClosingMonths(),
  });
  const settingsQ = useQuery({
    queryKey: ["month-closing-settings"],
    queryFn: () => resources.monthClosingSettings(),
  });

  if (monthsQ.isLoading || settingsQ.isLoading) return <Spinner label="Loading month closing" />;
  if (monthsQ.isError || settingsQ.isError) {
    const err = monthsQ.error ?? settingsQ.error;
    return (
      <ErrorState
        message={err instanceof Error ? err.message : "Failed to load"}
        onRetry={() => {
          void monthsQ.refetch();
          void settingsQ.refetch();
        }}
      />
    );
  }

  const months = asRows(monthsQ.data, ["months"]);
  const settings = (settingsQ.data ?? {}) as Record<string, unknown>;

  const statusTone = (status: string) => {
    if (status === "CLOSED") return "success" as const;
    if (status === "CLOSING") return "warn" as const;
    return "neutral" as const;
  };

  return (
    <div>
      <PageHeader title="Month closing" subtitle="Financial period status and automation" />

      <Card className="mb-4 max-w-xl">
        <CardTitle>Closing settings</CardTitle>
        <dl className="mt-3 grid gap-2 text-sm sm:grid-cols-2">
          <div>
            <dt className="text-muted">Auto-close</dt>
            <dd className="font-medium">{settings.autoCloseEnabled ? "Enabled" : "Disabled"}</dd>
          </div>
          <div>
            <dt className="text-muted">Grace days</dt>
            <dd className="font-medium">{str(settings, "graceDays", "—")}</dd>
          </div>
          <div>
            <dt className="text-muted">Require device acks</dt>
            <dd className="font-medium">{settings.requireDeviceAcks ? "Yes" : "No"}</dd>
          </div>
          <div>
            <dt className="text-muted">Device staleness (hours)</dt>
            <dd className="font-medium">{str(settings, "deviceStalenessHours", "—")}</dd>
          </div>
        </dl>
      </Card>

      {months.length === 0 ? (
        <EmptyState title="No months" description="Period rows appear as you operate the farm." />
      ) : (
        <Table>
          <THead>
            <tr>
              <Th>Month</Th>
              <Th>Status</Th>
              <Th>Closed at</Th>
              <Th>Snapshot</Th>
            </tr>
          </THead>
          <tbody>
            {months.map((row) => (
              <tr key={str(row, "yearMonth")}>
                <Td className="font-medium">{str(row, "yearMonth")}</Td>
                <Td>
                  <Badge tone={statusTone(str(row, "status"))}>{str(row, "status")}</Badge>
                </Td>
                <Td>{row.closedAt ? formatDateTime(String(row.closedAt)) : "—"}</Td>
                <Td>v{str(row, "currentSnapshotVersion", "0")}</Td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}
    </div>
  );
}
