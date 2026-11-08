import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { resources } from "@/api/resources";
import { Button } from "@/components/ui/Button";
import { Card, CardTitle } from "@/components/ui/Card";
import { Input, Label, Select } from "@/components/ui/Input";
import { ErrorState, PageHeader, Spinner } from "@/components/ui/States";

function buildExportUrl(base: string, reportType: string, params: Record<string, string>): string {
  const q = new URLSearchParams({ reportType, ...params });
  return `${base}?${q.toString()}`;
}

export function ReportsPage() {
  const [reportType, setReportType] = useState("");
  const [yearMonth, setYearMonth] = useState(new Date().toISOString().slice(0, 7));
  const [fromDate, setFromDate] = useState("");
  const [toDate, setToDate] = useState("");

  const typesQ = useQuery({
    queryKey: ["report-types"],
    queryFn: () => resources.reportTypes(),
  });

  if (typesQ.isLoading) return <Spinner label="Loading reports" />;
  if (typesQ.isError) {
    return (
      <ErrorState
        message={typesQ.error instanceof Error ? typesQ.error.message : "Failed to load report types"}
        onRetry={() => void typesQ.refetch()}
      />
    );
  }

  const data = typesQ.data ?? {};
  const xlsx = (data.xlsx as string[] | undefined) ?? [];
  const pdf = (data.pdf as string[] | undefined) ?? [];
  const allTypes = Array.from(new Set([...xlsx, ...pdf]));
  const selected = reportType || allTypes[0] || "";

  const queryParams: Record<string, string> = {};
  if (yearMonth) queryParams.yearMonth = yearMonth;
  if (fromDate) queryParams.fromDate = fromDate;
  if (toDate) queryParams.toDate = toDate;

  return (
    <div>
      <PageHeader title="Reports" subtitle="Export workbooks and PDFs" />

      <Card className="mb-4 max-w-xl">
        <CardTitle>Export options</CardTitle>
        <div className="mt-3 space-y-3">
          <div>
            <Label htmlFor="rtype">Report type</Label>
            <Select id="rtype" value={selected} onChange={(e) => setReportType(e.target.value)}>
              {allTypes.map((t) => (
                <option key={t} value={t}>
                  {t}
                </option>
              ))}
            </Select>
          </div>
          <div>
            <Label htmlFor="ym">Year-month</Label>
            <Input id="ym" type="month" value={yearMonth} onChange={(e) => setYearMonth(e.target.value)} />
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <Label htmlFor="from">From (optional)</Label>
              <Input id="from" type="date" value={fromDate} onChange={(e) => setFromDate(e.target.value)} />
            </div>
            <div>
              <Label htmlFor="to">To (optional)</Label>
              <Input id="to" type="date" value={toDate} onChange={(e) => setToDate(e.target.value)} />
            </div>
          </div>
          <div className="flex flex-wrap gap-2 pt-1">
            {xlsx.includes(selected) ? (
              <Button
                type="button"
                onClick={() => window.open(buildExportUrl("/v1/reports/export.xlsx", selected, queryParams), "_blank")}
              >
                Download XLSX
              </Button>
            ) : null}
            {pdf.includes(selected) ? (
              <Button
                type="button"
                variant="secondary"
                onClick={() => window.open(buildExportUrl("/v1/reports/export.pdf", selected, queryParams), "_blank")}
              >
                Download PDF
              </Button>
            ) : null}
          </div>
        </div>
      </Card>

      <div className="grid gap-3 sm:grid-cols-2">
        <Card>
          <CardTitle>Excel reports</CardTitle>
          <ul className="mt-2 list-inside list-disc text-sm text-muted">
            {xlsx.map((t) => (
              <li key={t}>{t}</li>
            ))}
          </ul>
        </Card>
        <Card>
          <CardTitle>PDF reports</CardTitle>
          <ul className="mt-2 list-inside list-disc text-sm text-muted">
            {pdf.map((t) => (
              <li key={t}>{t}</li>
            ))}
          </ul>
        </Card>
      </div>
    </div>
  );
}
