import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { ApiError } from "@/api/client";
import { resources, restUpsert } from "@/api/resources";
import { useAuth } from "@/auth/AuthContext";
import { Badge } from "@/components/ui/Badge";
import { Button } from "@/components/ui/Button";
import { FieldError, Input, Label, Select } from "@/components/ui/Input";
import { Modal } from "@/components/ui/Modal";
import { Card, CardTitle } from "@/components/ui/Card";
import { Table, THead, Th, Td } from "@/components/ui/Table";
import { EmptyState, ErrorState, PageHeader, Spinner } from "@/components/ui/States";
import { formatQty, todayIso } from "@/lib/format";
import { can } from "@/lib/permissions";
import { asRows, str } from "@/lib/lists";

type MoveKind = "receive" | "adjust" | null;

export function InventoryPage() {
  const { membership } = useAuth();
  const qc = useQueryClient();
  const canAdjust = can(membership?.permissions, "inventoryAdjust") || can(membership?.permissions, "inventoryEdit");
  const [moveModal, setMoveModal] = useState<MoveKind>(null);
  const [selectedItemId, setSelectedItemId] = useState("");
  const [qty, setQty] = useState("");
  const [businessDate, setBusinessDate] = useState(todayIso());
  const [moveType, setMoveType] = useState("ADJUSTMENT");
  const [formError, setFormError] = useState<string>();

  const categoriesQ = useQuery({
    queryKey: ["inventory-categories"],
    queryFn: () => resources.inventoryCategories(),
  });
  const itemsQ = useQuery({
    queryKey: ["inventory-items"],
    queryFn: () => resources.inventoryItems(),
  });

  const recordMovement = useMutation({
    mutationFn: () => {
      const item = items.find((i) => str(i, "id") === selectedItemId);
      const unit = String(item?.baseUnit ?? "kg");
      return restUpsert("/v1/inventory/movements", {
        itemId: selectedItemId,
        movementType: moveModal === "receive" ? "RECEIPT" : moveType,
        businessDate,
        entryQty: qty.trim(),
        entryUnit: unit,
      });
    },
    onSuccess: async () => {
      setMoveModal(null);
      setQty("");
      await qc.invalidateQueries({ queryKey: ["inventory-items"] });
      await qc.invalidateQueries({ queryKey: ["low-stock"] });
    },
    onError: (e) => setFormError(e instanceof ApiError ? e.message : "Movement failed"),
  });

  if (categoriesQ.isLoading || itemsQ.isLoading) return <Spinner label="Loading inventory" />;
  if (categoriesQ.isError || itemsQ.isError) {
    const err = categoriesQ.error ?? itemsQ.error;
    return (
      <ErrorState
        message={err instanceof Error ? err.message : "Failed to load inventory"}
        onRetry={() => {
          void categoriesQ.refetch();
          void itemsQ.refetch();
        }}
      />
    );
  }

  const categories = asRows(categoriesQ.data, ["categories"]);
  const items = asRows(itemsQ.data, ["items"]);

  return (
    <div>
      <PageHeader title="Inventory" subtitle="Stock on hand and movements" />

      <div className="mb-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        {categories.slice(0, 8).map((cat) => (
          <Card key={str(cat, "id")}>
            <CardTitle>{str(cat, "name")}</CardTitle>
            <p className="mt-1 text-xs text-muted">{str(cat, "kind", "Category")}</p>
          </Card>
        ))}
      </div>

      <div className="mb-3 flex flex-wrap gap-2">
        {canAdjust ? (
          <>
            <Button
              variant="secondary"
              onClick={() => {
                setFormError(undefined);
                setMoveModal("receive");
              }}
            >
              Receive stock
            </Button>
            <Button
              variant="secondary"
              onClick={() => {
                setFormError(undefined);
                setMoveModal("adjust");
                setMoveType("ADJUSTMENT");
              }}
            >
              Adjust stock
            </Button>
          </>
        ) : null}
      </div>

      {items.length === 0 ? (
        <EmptyState title="No inventory items" description="Items appear when feed, medicine, or supplies are set up." />
      ) : (
        <Table>
          <THead>
            <tr>
              <Th>Item</Th>
              <Th>Category</Th>
              <Th>On hand</Th>
              <Th>Status</Th>
            </tr>
          </THead>
          <tbody>
            {items.map((row) => {
              const cat = categories.find((c) => str(c, "id") === str(row, "categoryId"));
              return (
                <tr key={str(row, "id")}>
                  <Td className="font-medium">{str(row, "name")}</Td>
                  <Td>{cat ? str(cat, "name") : "—"}</Td>
                  <Td>{formatQty(row.onHand, String(row.baseUnit ?? ""))}</Td>
                  <Td>
                    {row.lowStock ? <Badge tone="warn">Low</Badge> : <Badge tone="success">OK</Badge>}
                  </Td>
                </tr>
              );
            })}
          </tbody>
        </Table>
      )}

      <Modal
        open={moveModal !== null}
        title={moveModal === "receive" ? "Receive stock" : "Adjust stock"}
        onClose={() => setMoveModal(null)}
        footer={
          <>
            <Button variant="secondary" onClick={() => setMoveModal(null)}>Cancel</Button>
            <Button
              disabled={!selectedItemId || !qty.trim() || recordMovement.isPending}
              onClick={() => recordMovement.mutate()}
            >
              Save movement
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <div>
            <Label htmlFor="item">Item</Label>
            <Select id="item" value={selectedItemId} onChange={(e) => setSelectedItemId(e.target.value)}>
              <option value="">Select…</option>
              {items.map((i) => (
                <option key={str(i, "id")} value={str(i, "id")}>{str(i, "name")}</option>
              ))}
            </Select>
          </div>
          <div>
            <Label htmlFor="bdate">Business date</Label>
            <Input id="bdate" type="date" value={businessDate} onChange={(e) => setBusinessDate(e.target.value)} />
          </div>
          {moveModal === "adjust" ? (
            <div>
              <Label htmlFor="mtype">Movement type</Label>
              <Select id="mtype" value={moveType} onChange={(e) => setMoveType(e.target.value)}>
                <option value="ADJUSTMENT">Adjustment</option>
                <option value="WASTE">Waste</option>
                <option value="CORRECTION">Correction</option>
              </Select>
            </div>
          ) : null}
          <div>
            <Label htmlFor="qty">Quantity</Label>
            <Input id="qty" value={qty} onChange={(e) => setQty(e.target.value)} placeholder="Use negative for reductions on adjust" />
          </div>
          <FieldError message={formError} />
        </div>
      </Modal>
    </div>
  );
}
