import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Link } from "react-router-dom";
import { ApiError } from "@/api/client";
import { resources, restUpsert } from "@/api/resources";
import { useAuth } from "@/auth/AuthContext";
import { Badge } from "@/components/ui/Badge";
import { Button } from "@/components/ui/Button";
import { FieldError, Input, Label, Select } from "@/components/ui/Input";
import { Modal } from "@/components/ui/Modal";
import { Table, THead, Th, Td } from "@/components/ui/Table";
import { EmptyState, ErrorState, PageHeader, Spinner } from "@/components/ui/States";
import { can } from "@/lib/permissions";
import { asRows, str } from "@/lib/lists";

export function CattleListPage() {
  const { membership } = useAuth();
  const qc = useQueryClient();
  const canEdit = can(membership?.permissions, "cattleEdit");
  const [open, setOpen] = useState(false);
  const [form, setForm] = useState({
    tag: "",
    name: "",
    gender: "FEMALE",
    status: "ACTIVE",
    animalType: "COW",
  });
  const [formError, setFormError] = useState<string>();

  const list = useQuery({
    queryKey: ["cattle"],
    queryFn: () => resources.cattle(),
  });

  const create = useMutation({
    mutationFn: () =>
      restUpsert("/v1/cattle", {
        tag: form.tag.trim(),
        name: form.name.trim() || null,
        gender: form.gender,
        status: form.status,
        animalType: form.animalType,
      }),
    onSuccess: async () => {
      setOpen(false);
      setForm({ tag: "", name: "", gender: "FEMALE", status: "ACTIVE", animalType: "COW" });
      await qc.invalidateQueries({ queryKey: ["cattle"] });
    },
    onError: (err) => {
      setFormError(err instanceof ApiError ? err.message : "Could not add cattle");
    },
  });

  if (list.isLoading) return <Spinner label="Loading cattle" />;
  if (list.isError) {
    return (
      <ErrorState
        message={list.error instanceof Error ? list.error.message : "Failed to load cattle"}
        onRetry={() => void list.refetch()}
      />
    );
  }

  const rows = asRows(list.data, ["cattle"]);

  return (
    <div>
      <PageHeader
        title="Cattle"
        subtitle={`${rows.length} animal${rows.length === 1 ? "" : "s"}`}
        actions={
          canEdit && rows.length > 0 ? (
            <Button type="button" onClick={() => setOpen(true)}>
              Add cattle
            </Button>
          ) : undefined
        }
      />

      {rows.length === 0 ? (
        <EmptyState
          title="No cattle yet"
          description="Register animals to track production and care."
          action={
            canEdit ? (
              <Button type="button" onClick={() => setOpen(true)}>
                Add cattle
              </Button>
            ) : undefined
          }
        />
      ) : (
        <Table>
          <THead>
            <tr>
              <Th>Tag</Th>
              <Th>Name</Th>
              <Th>Type</Th>
              <Th>Gender</Th>
              <Th>Status</Th>
            </tr>
          </THead>
          <tbody>
            {rows.map((row) => (
              <tr key={str(row, "id")}>
                <Td>
                  <Link className="font-semibold text-leaf hover:underline" to={`/cattle/${str(row, "id")}`}>
                    {str(row, "tag")}
                  </Link>
                </Td>
                <Td>{str(row, "name")}</Td>
                <Td>{str(row, "animalType")}</Td>
                <Td>{str(row, "gender")}</Td>
                <Td>
                  <Badge tone={row.status === "ACTIVE" ? "success" : "neutral"}>{str(row, "status")}</Badge>
                </Td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}

      <Modal
        open={open}
        title="Add cattle"
        onClose={() => setOpen(false)}
        footer={
          <>
            <Button variant="secondary" onClick={() => setOpen(false)}>
              Cancel
            </Button>
            <Button
              disabled={!form.tag.trim() || create.isPending}
              onClick={() => {
                setFormError(undefined);
                create.mutate();
              }}
            >
              {create.isPending ? "Saving…" : "Save"}
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <div>
            <Label htmlFor="tag">Tag</Label>
            <Input id="tag" value={form.tag} onChange={(e) => setForm((f) => ({ ...f, tag: e.target.value }))} required />
          </div>
          <div>
            <Label htmlFor="name">Name</Label>
            <Input id="name" value={form.name} onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))} />
          </div>
          <div>
            <Label htmlFor="animalType">Animal type</Label>
            <Select
              id="animalType"
              value={form.animalType}
              onChange={(e) => setForm((f) => ({ ...f, animalType: e.target.value }))}
            >
              <option value="COW">Cow</option>
              <option value="BUFFALO">Buffalo</option>
              <option value="CALF">Calf</option>
              <option value="BULL">Bull</option>
            </Select>
          </div>
          <div>
            <Label htmlFor="gender">Gender</Label>
            <Select id="gender" value={form.gender} onChange={(e) => setForm((f) => ({ ...f, gender: e.target.value }))}>
              <option value="FEMALE">Female</option>
              <option value="MALE">Male</option>
            </Select>
          </div>
          <div>
            <Label htmlFor="status">Status</Label>
            <Select id="status" value={form.status} onChange={(e) => setForm((f) => ({ ...f, status: e.target.value }))}>
              <option value="ACTIVE">Active</option>
              <option value="SOLD">Sold</option>
              <option value="DECEASED">Deceased</option>
            </Select>
          </div>
          <FieldError message={formError} />
        </div>
      </Modal>
    </div>
  );
}
