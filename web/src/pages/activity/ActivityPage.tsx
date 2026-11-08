import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { resources } from "@/api/resources";
import { Badge } from "@/components/ui/Badge";
import { Card } from "@/components/ui/Card";
import { Input, Label, Select } from "@/components/ui/Input";
import { EmptyState, ErrorState, PageHeader, Spinner } from "@/components/ui/States";
import { formatDateTime, todayIso } from "@/lib/format";
import { asRows, str } from "@/lib/lists";

export function ActivityPage() {
  const today = todayIso();
  const [from, setFrom] = useState(today.slice(0, 8) + "01");
  const [to, setTo] = useState(today);
  const [kind, setKind] = useState("");

  const q = useQuery({
    queryKey: ["activities", from, to, kind],
    queryFn: () => {
      const params = new URLSearchParams();
      if (from) params.set("fromDate", from);
      if (to) params.set("toDate", to);
      if (kind) params.set("kind", kind);
      params.set("limit", "100");
      const qs = params.toString();
      return resources.activities(qs ? `?${qs}` : "");
    },
  });

  if (q.isLoading) return <Spinner label="Loading activity" />;
  if (q.isError) {
    return (
      <ErrorState
        message={q.error instanceof Error ? q.error.message : "Failed to load activity"}
        onRetry={() => void q.refetch()}
      />
    );
  }

  const rows = asRows(q.data);

  return (
    <div>
      <PageHeader title="Farm activity" subtitle="Unified timeline across modules" />

      <div className="mb-4 grid max-w-2xl grid-cols-1 gap-3 sm:grid-cols-3">
        <div>
          <Label htmlFor="a-from">From</Label>
          <Input id="a-from" type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
        </div>
        <div>
          <Label htmlFor="a-to">To</Label>
          <Input id="a-to" type="date" value={to} onChange={(e) => setTo(e.target.value)} />
        </div>
        <div>
          <Label htmlFor="a-kind">Kind</Label>
          <Select id="a-kind" value={kind} onChange={(e) => setKind(e.target.value)}>
            <option value="">All</option>
            <option value="CARE_FEED">Care feed</option>
            <option value="CARE_MEDICATION">Medication</option>
            <option value="HEALTH">Health</option>
            <option value="BREEDING">Breeding</option>
            <option value="MILK_PRODUCTION">Production</option>
            <option value="INVENTORY">Inventory</option>
          </Select>
        </div>
      </div>

      {rows.length === 0 ? (
        <EmptyState title="No activity" description="Try widening the date range or changing filters." />
      ) : (
        <ol className="relative space-y-3 border-l border-outline pl-4">
          {rows.map((row) => (
            <li key={str(row, "id")}>
              <Card>
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <div>
                    <p className="font-semibold text-charcoal">{str(row, "title", str(row, "kind"))}</p>
                    <p className="text-xs text-muted">{formatDateTime(str(row, "businessAt", str(row, "createdAt")))}</p>
                  </div>
                  <Badge tone="info">{str(row, "kind")}</Badge>
                </div>
                {row.subtitle ? <p className="mt-1 text-sm text-muted">{String(row.subtitle)}</p> : null}
              </Card>
            </li>
          ))}
        </ol>
      )}
    </div>
  );
}
