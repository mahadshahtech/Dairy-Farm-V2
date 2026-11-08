import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useMemo, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { ApiError } from "@/api/client";
import { resources, restUpsert } from "@/api/resources";
import { useAuth } from "@/auth/AuthContext";
import { Button } from "@/components/ui/Button";
import { FieldError, Input, Label, Select } from "@/components/ui/Input";
import { Modal } from "@/components/ui/Modal";
import { Table, THead, Th, Td } from "@/components/ui/Table";
import { EmptyState, ErrorState, PageHeader, Spinner } from "@/components/ui/States";
import { formatDate, todayIso } from "@/lib/format";
import { can } from "@/lib/permissions";
import { asRows, str } from "@/lib/lists";
import { cn } from "@/lib/cn";

type CreateKind = "health" | "breeding" | null;

export function CarePage() {
  const { membership } = useAuth();
  const [params] = useSearchParams();
  const filterCattleId = params.get("cattleId") ?? "";
  const qc = useQueryClient();
  const [tab, setTab] = useState<"activities" | "health" | "breeding">("activities");
  const [createKind, setCreateKind] = useState<CreateKind>(null);
  const [error, setError] = useState<string>();

  const canHealth = can(membership?.permissions, "healthEdit");
  const canBreed = can(membership?.permissions, "breedingEdit");

  const cattleQ = useQuery({ queryKey: ["cattle"], queryFn: () => resources.cattle() });
  const careQ = useQuery({ queryKey: ["care-activities"], queryFn: () => resources.careActivities() });
  const healthQ = useQuery({ queryKey: ["health-events"], queryFn: () => resources.healthEvents() });
  const breedQ = useQuery({ queryKey: ["breeding-events"], queryFn: () => resources.breedingEvents() });

  const cattle = asRows(cattleQ.data, ["cattle"]);

  const [healthForm, setHealthForm] = useState({
    cattleId: filterCattleId,
    eventType: "VACCINATION",
    eventDate: todayIso(),
    title: "",
  });
  const [breedForm, setBreedForm] = useState({
    cattleId: filterCattleId,
    eventType: "INSEMINATION",
    eventDate: todayIso(),
    method: "AI",
  });

  const filterByCattle = useMemo(
    () => (rows: Record<string, unknown>[]) =>
      filterCattleId ? rows.filter((r) => str(r, "cattleId") === filterCattleId) : rows,
    [filterCattleId],
  );

  const createHealth = useMutation({
    mutationFn: () =>
      restUpsert("/v1/health-events", {
        cattleId: healthForm.cattleId,
        eventType: healthForm.eventType,
        eventDate: healthForm.eventDate,
        title: healthForm.title.trim(),
      }),
    onSuccess: async () => {
      setCreateKind(null);
      await qc.invalidateQueries({ queryKey: ["health-events"] });
    },
    onError: (e) => setError(e instanceof ApiError ? e.message : "Save failed"),
  });

  const createBreed = useMutation({
    mutationFn: () =>
      restUpsert("/v1/breeding-events", {
        cattleId: breedForm.cattleId,
        eventType: breedForm.eventType,
        eventDate: breedForm.eventDate,
        method: breedForm.method,
      }),
    onSuccess: async () => {
      setCreateKind(null);
      await qc.invalidateQueries({ queryKey: ["breeding-events"] });
    },
    onError: (e) => setError(e instanceof ApiError ? e.message : "Save failed"),
  });

  const loading =
    (tab === "activities" && careQ.isLoading) ||
    (tab === "health" && healthQ.isLoading) ||
    (tab === "breeding" && breedQ.isLoading);

  const tabError =
    (tab === "activities" && careQ.error) ||
    (tab === "health" && healthQ.error) ||
    (tab === "breeding" && breedQ.error);

  const careRows = filterByCattle(asRows(careQ.data));
  const healthRows = filterByCattle(asRows(healthQ.data));
  const breedRows = filterByCattle(asRows(breedQ.data));

  const cowLabel = (id: string) => {
    const c = cattle.find((x) => str(x, "id") === id);
    return c ? `${str(c, "tag")} · ${str(c, "name")}` : id;
  };

  return (
    <div>
      <PageHeader
        title="Care"
        subtitle={filterCattleId ? `Filtered to ${cowLabel(filterCattleId)}` : "Health, breeding, and care activities"}
      />

      <div className="mb-4 flex flex-wrap gap-2">
        {(["activities", "health", "breeding"] as const).map((t) => (
          <button
            key={t}
            type="button"
            className={cn(
              "rounded-md px-3 py-1.5 text-sm font-semibold capitalize",
              tab === t ? "bg-forest text-cream" : "border border-outline bg-white text-forest",
            )}
            onClick={() => setTab(t)}
          >
            {t}
          </button>
        ))}
        {tab === "health" && canHealth ? (
          <Button className="ml-auto" onClick={() => { setError(undefined); setCreateKind("health"); }}>
            Add health event
          </Button>
        ) : null}
        {tab === "breeding" && canBreed ? (
          <Button className="ml-auto" onClick={() => { setError(undefined); setCreateKind("breeding"); }}>
            Add breeding event
          </Button>
        ) : null}
      </div>

      {loading ? <Spinner label="Loading" /> : null}
      {tabError ? (
        <ErrorState message={tabError instanceof Error ? tabError.message : "Request failed"} />
      ) : null}

      {!loading && !tabError && tab === "activities" ? (
        careRows.length === 0 ? (
          <EmptyState title="No care activities" />
        ) : (
          <Table>
            <THead>
              <tr>
                <Th>Date</Th>
                <Th>Type</Th>
                <Th>Notes</Th>
              </tr>
            </THead>
            <tbody>
              {careRows.map((row) => (
                <tr key={str(row, "id")}>
                  <Td>{formatDate(str(row, "businessDate"))}</Td>
                  <Td>{str(row, "activityType")}</Td>
                  <Td>{str(row, "notes", "—")}</Td>
                </tr>
              ))}
            </tbody>
          </Table>
        )
      ) : null}

      {!loading && !tabError && tab === "health" ? (
        healthRows.length === 0 ? (
          <EmptyState title="No health events" />
        ) : (
          <Table>
            <THead>
              <tr>
                <Th>Date</Th>
                <Th>Cattle</Th>
                <Th>Type</Th>
                <Th>Title</Th>
              </tr>
            </THead>
            <tbody>
              {healthRows.map((row) => (
                <tr key={str(row, "id")}>
                  <Td>{formatDate(str(row, "eventDate"))}</Td>
                  <Td>{cowLabel(str(row, "cattleId"))}</Td>
                  <Td>{str(row, "eventType")}</Td>
                  <Td>{str(row, "title")}</Td>
                </tr>
              ))}
            </tbody>
          </Table>
        )
      ) : null}

      {!loading && !tabError && tab === "breeding" ? (
        breedRows.length === 0 ? (
          <EmptyState title="No breeding events" />
        ) : (
          <Table>
            <THead>
              <tr>
                <Th>Date</Th>
                <Th>Cattle</Th>
                <Th>Type</Th>
                <Th>Method</Th>
              </tr>
            </THead>
            <tbody>
              {breedRows.map((row) => (
                <tr key={str(row, "id")}>
                  <Td>{formatDate(str(row, "eventDate"))}</Td>
                  <Td>{cowLabel(str(row, "cattleId"))}</Td>
                  <Td>{str(row, "eventType")}</Td>
                  <Td>{str(row, "method")}</Td>
                </tr>
              ))}
            </tbody>
          </Table>
        )
      ) : null}

      <Modal
        open={createKind === "health"}
        title="Health event"
        onClose={() => setCreateKind(null)}
        footer={
          <>
            <Button variant="secondary" onClick={() => setCreateKind(null)}>Cancel</Button>
            <Button
              disabled={!healthForm.cattleId || !healthForm.title.trim() || createHealth.isPending}
              onClick={() => createHealth.mutate()}
            >
              Save
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <div>
            <Label htmlFor="h-cattle">Cattle</Label>
            <Select id="h-cattle" value={healthForm.cattleId} onChange={(e) => setHealthForm((f) => ({ ...f, cattleId: e.target.value }))}>
              <option value="">Select…</option>
              {cattle.map((c) => (
                <option key={str(c, "id")} value={str(c, "id")}>{cowLabel(str(c, "id"))}</option>
              ))}
            </Select>
          </div>
          <div>
            <Label htmlFor="h-type">Event type</Label>
            <Select id="h-type" value={healthForm.eventType} onChange={(e) => setHealthForm((f) => ({ ...f, eventType: e.target.value }))}>
              <option value="VACCINATION">Vaccination</option>
              <option value="ILLNESS">Illness</option>
              <option value="INJURY">Injury</option>
              <option value="CHECKUP">Checkup</option>
            </Select>
          </div>
          <div>
            <Label htmlFor="h-date">Event date</Label>
            <Input id="h-date" type="date" value={healthForm.eventDate} onChange={(e) => setHealthForm((f) => ({ ...f, eventDate: e.target.value }))} />
          </div>
          <div>
            <Label htmlFor="h-title">Title</Label>
            <Input id="h-title" value={healthForm.title} onChange={(e) => setHealthForm((f) => ({ ...f, title: e.target.value }))} />
          </div>
          <FieldError message={error} />
        </div>
      </Modal>

      <Modal
        open={createKind === "breeding"}
        title="Breeding event"
        onClose={() => setCreateKind(null)}
        footer={
          <>
            <Button variant="secondary" onClick={() => setCreateKind(null)}>Cancel</Button>
            <Button
              disabled={!breedForm.cattleId || createBreed.isPending}
              onClick={() => createBreed.mutate()}
            >
              Save
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <div>
            <Label htmlFor="b-cattle">Cattle</Label>
            <Select id="b-cattle" value={breedForm.cattleId} onChange={(e) => setBreedForm((f) => ({ ...f, cattleId: e.target.value }))}>
              <option value="">Select…</option>
              {cattle.map((c) => (
                <option key={str(c, "id")} value={str(c, "id")}>{cowLabel(str(c, "id"))}</option>
              ))}
            </Select>
          </div>
          <div>
            <Label htmlFor="b-type">Event type</Label>
            <Select id="b-type" value={breedForm.eventType} onChange={(e) => setBreedForm((f) => ({ ...f, eventType: e.target.value }))}>
              <option value="INSEMINATION">Insemination</option>
              <option value="NATURAL">Natural</option>
              <option value="PREGNANCY_CHECK">Pregnancy check</option>
            </Select>
          </div>
          <div>
            <Label htmlFor="b-date">Event date</Label>
            <Input id="b-date" type="date" value={breedForm.eventDate} onChange={(e) => setBreedForm((f) => ({ ...f, eventDate: e.target.value }))} />
          </div>
          <div>
            <Label htmlFor="b-method">Method</Label>
            <Select id="b-method" value={breedForm.method} onChange={(e) => setBreedForm((f) => ({ ...f, method: e.target.value }))}>
              <option value="AI">AI</option>
              <option value="NATURAL">Natural</option>
            </Select>
          </div>
          <FieldError message={error} />
        </div>
      </Modal>
    </div>
  );
}
