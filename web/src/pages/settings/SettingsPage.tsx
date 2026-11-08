import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { ApiError } from "@/api/client";
import { resources } from "@/api/resources";
import { useAuth } from "@/auth/AuthContext";
import { Button } from "@/components/ui/Button";
import { FieldError, Input, Label } from "@/components/ui/Input";
import { Card, CardTitle } from "@/components/ui/Card";
import { ErrorState, PageHeader, Spinner } from "@/components/ui/States";
import { can } from "@/lib/permissions";

export function SettingsPage() {
  const { membership, farm: sessionFarm } = useAuth();
  const qc = useQueryClient();
  const canEdit = can(membership?.permissions, "settingsFarm");

  const farmQ = useQuery({ queryKey: ["farm"], queryFn: () => resources.farm() });
  const [form, setForm] = useState({
    name: "",
    address: "",
    timezone: "",
    currencyCode: "",
    volumeUnit: "",
    defaultMilkRate: "",
    herdSizeEstimate: "",
    contactPhone: "",
    contactEmail: "",
  });
  const [error, setError] = useState<string>();
  const [saved, setSaved] = useState(false);

  useEffect(() => {
    const f = (farmQ.data ?? sessionFarm) as Record<string, unknown> | null | undefined;
    if (!f) return;
    setForm({
      name: String(f.name ?? ""),
      address: String(f.address ?? ""),
      timezone: String(f.timezone ?? ""),
      currencyCode: String(f.currencyCode ?? ""),
      volumeUnit: String(f.volumeUnit ?? ""),
      defaultMilkRate: String(f.defaultMilkRate ?? ""),
      herdSizeEstimate: f.herdSizeEstimate != null ? String(f.herdSizeEstimate) : "",
      contactPhone: String(f.contactPhone ?? ""),
      contactEmail: String(f.contactEmail ?? ""),
    });
  }, [farmQ.data, sessionFarm]);

  const save = useMutation({
    mutationFn: () =>
      resources.patchFarm({
        name: form.name.trim() || undefined,
        address: form.address.trim() || null,
        timezone: form.timezone.trim() || undefined,
        currencyCode: form.currencyCode.trim() || undefined,
        volumeUnit: form.volumeUnit.trim() || undefined,
        defaultMilkRate: form.defaultMilkRate.trim() || null,
        herdSizeEstimate: form.herdSizeEstimate ? Number(form.herdSizeEstimate) : null,
        contactPhone: form.contactPhone.trim() || null,
        contactEmail: form.contactEmail.trim() || null,
      }),
    onSuccess: async () => {
      setSaved(true);
      setError(undefined);
      await qc.invalidateQueries({ queryKey: ["farm"] });
    },
    onError: (e) => {
      setSaved(false);
      setError(e instanceof ApiError ? e.message : "Save failed");
    },
  });

  if (farmQ.isLoading && !sessionFarm) return <Spinner label="Loading settings" />;
  if (farmQ.isError) {
    return (
      <ErrorState
        message={farmQ.error instanceof Error ? farmQ.error.message : "Failed to load farm"}
        onRetry={() => void farmQ.refetch()}
      />
    );
  }

  return (
    <div>
      <PageHeader title="Farm settings" subtitle="Profile shown across web and mobile" />

      <Card className="max-w-2xl">
        <CardTitle>Details</CardTitle>
        <form
          className="mt-4 space-y-3"
          onSubmit={(e) => {
            e.preventDefault();
            if (!canEdit) return;
            setSaved(false);
            save.mutate();
          }}
        >
          <div>
            <Label htmlFor="name">Farm name</Label>
            <Input id="name" value={form.name} disabled={!canEdit} onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))} />
          </div>
          <div>
            <Label htmlFor="address">Address</Label>
            <Input id="address" value={form.address} disabled={!canEdit} onChange={(e) => setForm((f) => ({ ...f, address: e.target.value }))} />
          </div>
          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <Label htmlFor="tz">Timezone</Label>
              <Input id="tz" value={form.timezone} disabled={!canEdit} onChange={(e) => setForm((f) => ({ ...f, timezone: e.target.value }))} />
            </div>
            <div>
              <Label htmlFor="currency">Currency</Label>
              <Input id="currency" value={form.currencyCode} disabled={!canEdit} onChange={(e) => setForm((f) => ({ ...f, currencyCode: e.target.value }))} />
            </div>
          </div>
          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <Label htmlFor="volume">Volume unit</Label>
              <Input id="volume" value={form.volumeUnit} disabled={!canEdit} onChange={(e) => setForm((f) => ({ ...f, volumeUnit: e.target.value }))} />
            </div>
            <div>
              <Label htmlFor="rate">Default milk rate</Label>
              <Input id="rate" value={form.defaultMilkRate} disabled={!canEdit} onChange={(e) => setForm((f) => ({ ...f, defaultMilkRate: e.target.value }))} />
            </div>
          </div>
          <div>
            <Label htmlFor="herd">Herd size estimate</Label>
            <Input id="herd" type="number" value={form.herdSizeEstimate} disabled={!canEdit} onChange={(e) => setForm((f) => ({ ...f, herdSizeEstimate: e.target.value }))} />
          </div>
          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <Label htmlFor="phone">Contact phone</Label>
              <Input id="phone" value={form.contactPhone} disabled={!canEdit} onChange={(e) => setForm((f) => ({ ...f, contactPhone: e.target.value }))} />
            </div>
            <div>
              <Label htmlFor="email">Contact email</Label>
              <Input id="email" type="email" value={form.contactEmail} disabled={!canEdit} onChange={(e) => setForm((f) => ({ ...f, contactEmail: e.target.value }))} />
            </div>
          </div>

          <FieldError message={error} />
          {saved ? <p className="text-sm font-medium text-profit">Settings saved.</p> : null}
          {canEdit ? (
            <Button type="submit" disabled={save.isPending}>
              {save.isPending ? "Saving…" : "Save changes"}
            </Button>
          ) : (
            <p className="text-sm text-muted">You do not have permission to edit farm settings.</p>
          )}
        </form>
      </Card>
    </div>
  );
}
