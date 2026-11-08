import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { ApiError } from "@/api/client";
import { resources, restUpsert } from "@/api/resources";
import { useAuth } from "@/auth/AuthContext";
import { Button } from "@/components/ui/Button";
import { FieldError, Input, Label, Select } from "@/components/ui/Input";
import { Modal } from "@/components/ui/Modal";
import { Table, THead, Th, Td } from "@/components/ui/Table";
import { EmptyState, ErrorState, PageHeader, Spinner } from "@/components/ui/States";
import { formatDate, formatMoney, todayIso } from "@/lib/format";
import { can } from "@/lib/permissions";
import { asRows, str } from "@/lib/lists";

export function ExpensesPage() {
  const { membership, farm } = useAuth();
  const currency = farm?.currencyCode ?? "PKR";
  const qc = useQueryClient();
  const canEdit = can(membership?.permissions, "expensesEdit");
  const [open, setOpen] = useState(false);
  const [error, setError] = useState<string>();
  const [form, setForm] = useState({
    categoryId: "",
    expenseDate: todayIso(),
    description: "",
    quantity: "",
    unit: "kg",
    rate: "",
  });

  const expensesQ = useQuery({ queryKey: ["expenses"], queryFn: () => resources.expenses() });
  const catsQ = useQuery({ queryKey: ["expense-categories"], queryFn: () => resources.expenseCategories() });

  const create = useMutation({
    mutationFn: () =>
      restUpsert("/v1/expenses", {
        categoryId: form.categoryId,
        expenseDate: form.expenseDate,
        description: form.description.trim(),
        quantity: form.quantity.trim() || null,
        unit: form.unit.trim() || null,
        rate: form.rate.trim() || null,
      }),
    onSuccess: async () => {
      setOpen(false);
      await qc.invalidateQueries({ queryKey: ["expenses"] });
    },
    onError: (e) => setError(e instanceof ApiError ? e.message : "Save failed"),
  });

  if (expensesQ.isLoading || catsQ.isLoading) return <Spinner label="Loading expenses" />;
  if (expensesQ.isError || catsQ.isError) {
    const err = expensesQ.error ?? catsQ.error;
    return (
      <ErrorState
        message={err instanceof Error ? err.message : "Failed to load"}
        onRetry={() => {
          void expensesQ.refetch();
          void catsQ.refetch();
        }}
      />
    );
  }

  const rows = asRows(expensesQ.data);
  const categories = asRows(catsQ.data, ["categories"]);
  const catName = (id: string) => categories.find((c) => str(c, "id") === id)?.name as string | undefined;

  return (
    <div>
      <PageHeader
        title="Expenses"
        subtitle="Operating costs by category"
        actions={
          canEdit ? (
            <Button onClick={() => { setError(undefined); setOpen(true); }}>Add expense</Button>
          ) : undefined
        }
      />

      {rows.length === 0 ? (
        <EmptyState title="No expenses" description="Track feed, labour, and farm costs." />
      ) : (
        <Table>
          <THead>
            <tr>
              <Th>Date</Th>
              <Th>Category</Th>
              <Th>Description</Th>
              <Th>Amount</Th>
            </tr>
          </THead>
          <tbody>
            {rows.map((row) => (
              <tr key={str(row, "id")}>
                <Td>{formatDate(str(row, "expenseDate"))}</Td>
                <Td>{catName(str(row, "categoryId")) ?? "—"}</Td>
                <Td>{str(row, "description")}</Td>
                <Td>{formatMoney(String(row.amount ?? ""), currency)}</Td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}

      <Modal
        open={open}
        title="New expense"
        onClose={() => setOpen(false)}
        footer={
          <>
            <Button variant="secondary" onClick={() => setOpen(false)}>Cancel</Button>
            <Button
              disabled={!form.categoryId || !form.description.trim() || create.isPending}
              onClick={() => create.mutate()}
            >
              Save
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <div>
            <Label htmlFor="cat">Category</Label>
            <Select id="cat" value={form.categoryId} onChange={(e) => setForm((f) => ({ ...f, categoryId: e.target.value }))}>
              <option value="">Select…</option>
              {categories.map((c) => (
                <option key={str(c, "id")} value={str(c, "id")}>{str(c, "name")}</option>
              ))}
            </Select>
          </div>
          <div>
            <Label htmlFor="edate">Date</Label>
            <Input id="edate" type="date" value={form.expenseDate} onChange={(e) => setForm((f) => ({ ...f, expenseDate: e.target.value }))} />
          </div>
          <div>
            <Label htmlFor="desc">Description</Label>
            <Input id="desc" value={form.description} onChange={(e) => setForm((f) => ({ ...f, description: e.target.value }))} />
          </div>
          <div className="grid grid-cols-3 gap-2">
            <div>
              <Label htmlFor="qty">Qty</Label>
              <Input id="qty" value={form.quantity} onChange={(e) => setForm((f) => ({ ...f, quantity: e.target.value }))} />
            </div>
            <div>
              <Label htmlFor="unit">Unit</Label>
              <Input id="unit" value={form.unit} onChange={(e) => setForm((f) => ({ ...f, unit: e.target.value }))} />
            </div>
            <div>
              <Label htmlFor="rate">Rate</Label>
              <Input id="rate" value={form.rate} onChange={(e) => setForm((f) => ({ ...f, rate: e.target.value }))} />
            </div>
          </div>
          <FieldError message={error} />
        </div>
      </Modal>
    </div>
  );
}
