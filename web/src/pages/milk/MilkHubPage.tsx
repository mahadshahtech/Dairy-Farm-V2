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
import { formatDate, formatMoney, formatQty, todayIso } from "@/lib/format";
import { can } from "@/lib/permissions";
import { asRows, str } from "@/lib/lists";
import { cn } from "@/lib/cn";

type Tab = "customers" | "sales" | "payments";

export function MilkHubPage() {
  const { membership, farm } = useAuth();
  const currency = farm?.currencyCode ?? "PKR";
  const qc = useQueryClient();
  const [tab, setTab] = useState<Tab>("customers");
  const [modal, setModal] = useState<Tab | null>(null);
  const [error, setError] = useState<string>();

  const perms = membership?.permissions;
  const canCustomers = can(perms, "customersEdit");
  const canSales = can(perms, "milkSalesEdit");
  const canPayments = can(perms, "paymentsEdit");

  const customersQ = useQuery({ queryKey: ["customers"], queryFn: () => resources.customers() });
  const salesQ = useQuery({ queryKey: ["milk-sales"], queryFn: () => resources.milkSales() });
  const paymentsQ = useQuery({ queryKey: ["payments"], queryFn: () => resources.payments() });

  const [customerForm, setCustomerForm] = useState({ name: "", phone: "", defaultMilkRate: "" });
  const [saleForm, setSaleForm] = useState({
    customerId: "",
    saleDate: todayIso(),
    litres: "",
    rate: "",
    saleType: "CREDIT",
  });
  const [payForm, setPayForm] = useState({
    customerId: "",
    paidOn: todayIso(),
    amount: "",
    method: "CASH",
  });

  const invalidate = async () => {
    await Promise.all([
      qc.invalidateQueries({ queryKey: ["customers"] }),
      qc.invalidateQueries({ queryKey: ["milk-sales"] }),
      qc.invalidateQueries({ queryKey: ["payments"] }),
    ]);
  };

  const createCustomer = useMutation({
    mutationFn: () =>
      restUpsert("/v1/customers", {
        name: customerForm.name.trim(),
        phone: customerForm.phone.trim() || null,
        status: "ACTIVE",
        defaultMilkRate: customerForm.defaultMilkRate.trim() || null,
      }),
    onSuccess: async () => {
      setModal(null);
      setCustomerForm({ name: "", phone: "", defaultMilkRate: "" });
      await invalidate();
    },
    onError: (e) => setError(e instanceof ApiError ? e.message : "Save failed"),
  });

  const createSale = useMutation({
    mutationFn: () =>
      restUpsert("/v1/milk-sales", {
        customerId: saleForm.customerId,
        saleDate: saleForm.saleDate,
        litres: saleForm.litres.trim(),
        rate: saleForm.rate.trim(),
        saleType: saleForm.saleType,
      }),
    onSuccess: async () => {
      setModal(null);
      await invalidate();
    },
    onError: (e) => setError(e instanceof ApiError ? e.message : "Save failed"),
  });

  const createPayment = useMutation({
    mutationFn: () =>
      restUpsert("/v1/payments", {
        customerId: payForm.customerId,
        paidOn: payForm.paidOn,
        amount: payForm.amount.trim(),
        method: payForm.method,
      }),
    onSuccess: async () => {
      setModal(null);
      await invalidate();
    },
    onError: (e) => setError(e instanceof ApiError ? e.message : "Save failed"),
  });

  const customers = asRows(customersQ.data);
  const sales = asRows(salesQ.data, ["sales"]);
  const payments = asRows(paymentsQ.data);
  const customerName = (id: string) => customers.find((c) => str(c, "id") === id)?.name as string | undefined;

  const loading =
    (tab === "customers" && customersQ.isLoading) ||
    (tab === "sales" && salesQ.isLoading) ||
    (tab === "payments" && paymentsQ.isLoading);

  const tabErr =
    (tab === "customers" && customersQ.error) ||
    (tab === "sales" && salesQ.error) ||
    (tab === "payments" && paymentsQ.error);

  const tabs: { id: Tab; label: string; canAdd: boolean }[] = [
    { id: "customers", label: "Customers", canAdd: canCustomers },
    { id: "sales", label: "Sales", canAdd: canSales },
    { id: "payments", label: "Payments", canAdd: canPayments },
  ];

  return (
    <div>
      <PageHeader title="Milk hub" subtitle="Customers, sales, and collections" />

      <div className="mb-4 flex flex-wrap gap-2">
        {tabs.map((t) => (
          <button
            key={t.id}
            type="button"
            className={cn(
              "rounded-md px-3 py-1.5 text-sm font-semibold",
              tab === t.id ? "bg-forest text-cream" : "bg-white text-forest border border-outline",
            )}
            onClick={() => setTab(t.id)}
          >
            {t.label}
          </button>
        ))}
        {tabs.find((t) => t.id === tab)?.canAdd ? (
          <Button className="ml-auto" onClick={() => { setError(undefined); setModal(tab); }}>
            Add {tab === "customers" ? "customer" : tab.slice(0, -1)}
          </Button>
        ) : null}
      </div>

      {loading ? <Spinner label="Loading" /> : null}
      {tabErr ? (
        <ErrorState message={tabErr instanceof Error ? tabErr.message : "Request failed"} />
      ) : null}

      {!loading && !tabErr && tab === "customers" ? (
        customers.length === 0 ? (
          <EmptyState title="No customers" description="Add wholesale or household buyers." />
        ) : (
          <Table>
            <THead>
              <tr>
                <Th>Name</Th>
                <Th>Phone</Th>
                <Th>Rate</Th>
                <Th>Status</Th>
              </tr>
            </THead>
            <tbody>
              {customers.map((row) => (
                <tr key={str(row, "id")}>
                  <Td className="font-medium">{str(row, "name")}</Td>
                  <Td>{str(row, "phone")}</Td>
                  <Td>{formatMoney(String(row.defaultMilkRate ?? ""), currency)}</Td>
                  <Td>{str(row, "status")}</Td>
                </tr>
              ))}
            </tbody>
          </Table>
        )
      ) : null}

      {!loading && !tabErr && tab === "sales" ? (
        sales.length === 0 ? (
          <EmptyState title="No sales" description="Record daily milk deliveries." />
        ) : (
          <Table>
            <THead>
              <tr>
                <Th>Date</Th>
                <Th>Customer</Th>
                <Th>Litres</Th>
                <Th>Amount</Th>
                <Th>Type</Th>
              </tr>
            </THead>
            <tbody>
              {sales.map((row) => (
                <tr key={str(row, "id")}>
                  <Td>{formatDate(str(row, "saleDate"))}</Td>
                  <Td>{customerName(str(row, "customerId")) ?? str(row, "customerId")}</Td>
                  <Td>{formatQty(row.litres, farm?.volumeUnit ?? "L")}</Td>
                  <Td>{formatMoney(String(row.amount ?? ""), currency)}</Td>
                  <Td>{str(row, "saleType")}</Td>
                </tr>
              ))}
            </tbody>
          </Table>
        )
      ) : null}

      {!loading && !tabErr && tab === "payments" ? (
        payments.length === 0 ? (
          <EmptyState title="No payments" description="Log customer collections." />
        ) : (
          <Table>
            <THead>
              <tr>
                <Th>Date</Th>
                <Th>Customer</Th>
                <Th>Amount</Th>
                <Th>Method</Th>
              </tr>
            </THead>
            <tbody>
              {payments.map((row) => (
                <tr key={str(row, "id")}>
                  <Td>{formatDate(str(row, "paidOn"))}</Td>
                  <Td>{customerName(str(row, "customerId")) ?? str(row, "customerId")}</Td>
                  <Td>{formatMoney(String(row.amount ?? ""), currency)}</Td>
                  <Td>{str(row, "method")}</Td>
                </tr>
              ))}
            </tbody>
          </Table>
        )
      ) : null}

      <Modal
        open={modal === "customers"}
        title="New customer"
        onClose={() => setModal(null)}
        footer={
          <>
            <Button variant="secondary" onClick={() => setModal(null)}>Cancel</Button>
            <Button disabled={!customerForm.name.trim() || createCustomer.isPending} onClick={() => createCustomer.mutate()}>
              Save
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <div>
            <Label htmlFor="c-name">Name</Label>
            <Input id="c-name" value={customerForm.name} onChange={(e) => setCustomerForm((f) => ({ ...f, name: e.target.value }))} />
          </div>
          <div>
            <Label htmlFor="c-phone">Phone</Label>
            <Input id="c-phone" value={customerForm.phone} onChange={(e) => setCustomerForm((f) => ({ ...f, phone: e.target.value }))} />
          </div>
          <div>
            <Label htmlFor="c-rate">Default rate</Label>
            <Input id="c-rate" value={customerForm.defaultMilkRate} onChange={(e) => setCustomerForm((f) => ({ ...f, defaultMilkRate: e.target.value }))} />
          </div>
          <FieldError message={error} />
        </div>
      </Modal>

      <Modal
        open={modal === "sales"}
        title="New sale"
        onClose={() => setModal(null)}
        footer={
          <>
            <Button variant="secondary" onClick={() => setModal(null)}>Cancel</Button>
            <Button
              disabled={!saleForm.customerId || !saleForm.litres || createSale.isPending}
              onClick={() => createSale.mutate()}
            >
              Save
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <div>
            <Label htmlFor="s-customer">Customer</Label>
            <Select id="s-customer" value={saleForm.customerId} onChange={(e) => setSaleForm((f) => ({ ...f, customerId: e.target.value }))}>
              <option value="">Select…</option>
              {customers.map((c) => (
                <option key={str(c, "id")} value={str(c, "id")}>{str(c, "name")}</option>
              ))}
            </Select>
          </div>
          <div>
            <Label htmlFor="s-date">Sale date</Label>
            <Input id="s-date" type="date" value={saleForm.saleDate} onChange={(e) => setSaleForm((f) => ({ ...f, saleDate: e.target.value }))} />
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div>
              <Label htmlFor="s-litres">Litres</Label>
              <Input id="s-litres" value={saleForm.litres} onChange={(e) => setSaleForm((f) => ({ ...f, litres: e.target.value }))} />
            </div>
            <div>
              <Label htmlFor="s-rate">Rate</Label>
              <Input id="s-rate" value={saleForm.rate} onChange={(e) => setSaleForm((f) => ({ ...f, rate: e.target.value }))} />
            </div>
          </div>
          <div>
            <Label htmlFor="s-type">Sale type</Label>
            <Select id="s-type" value={saleForm.saleType} onChange={(e) => setSaleForm((f) => ({ ...f, saleType: e.target.value }))}>
              <option value="CREDIT">Credit</option>
              <option value="CASH">Cash</option>
            </Select>
          </div>
          <FieldError message={error} />
        </div>
      </Modal>

      <Modal
        open={modal === "payments"}
        title="Record payment"
        onClose={() => setModal(null)}
        footer={
          <>
            <Button variant="secondary" onClick={() => setModal(null)}>Cancel</Button>
            <Button
              disabled={!payForm.customerId || !payForm.amount || createPayment.isPending}
              onClick={() => createPayment.mutate()}
            >
              Save
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <div>
            <Label htmlFor="p-customer">Customer</Label>
            <Select id="p-customer" value={payForm.customerId} onChange={(e) => setPayForm((f) => ({ ...f, customerId: e.target.value }))}>
              <option value="">Select…</option>
              {customers.map((c) => (
                <option key={str(c, "id")} value={str(c, "id")}>{str(c, "name")}</option>
              ))}
            </Select>
          </div>
          <div>
            <Label htmlFor="p-date">Paid on</Label>
            <Input id="p-date" type="date" value={payForm.paidOn} onChange={(e) => setPayForm((f) => ({ ...f, paidOn: e.target.value }))} />
          </div>
          <div>
            <Label htmlFor="p-amount">Amount</Label>
            <Input id="p-amount" value={payForm.amount} onChange={(e) => setPayForm((f) => ({ ...f, amount: e.target.value }))} />
          </div>
          <div>
            <Label htmlFor="p-method">Method</Label>
            <Select id="p-method" value={payForm.method} onChange={(e) => setPayForm((f) => ({ ...f, method: e.target.value }))}>
              <option value="CASH">Cash</option>
              <option value="BANK">Bank</option>
              <option value="OTHER">Other</option>
            </Select>
          </div>
          <FieldError message={error} />
        </div>
      </Modal>
    </div>
  );
}
