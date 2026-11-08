import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { ApiError, apiPost } from "@/api/client";
import { resources } from "@/api/resources";
import { Badge } from "@/components/ui/Badge";
import { Button } from "@/components/ui/Button";
import { FieldError, Input, Label, Select } from "@/components/ui/Input";
import { Modal } from "@/components/ui/Modal";
import { Table, THead, Th, Td } from "@/components/ui/Table";
import { EmptyState, ErrorState, PageHeader, Spinner } from "@/components/ui/States";
import { formatDateTime } from "@/lib/format";
import { asRows, str } from "@/lib/lists";

export function TeamPage() {
  const qc = useQueryClient();
  const [open, setOpen] = useState(false);
  const [error, setError] = useState<string>();
  const [form, setForm] = useState({ email: "", phone: "", role: "EMPLOYEE" as "MANAGER" | "EMPLOYEE" });

  const membersQ = useQuery({ queryKey: ["team-members"], queryFn: () => resources.teamMembers() });
  const invitesQ = useQuery({ queryKey: ["team-invitations"], queryFn: () => resources.teamInvitations() });

  const invite = useMutation({
    mutationFn: () =>
      apiPost("/v1/team/invitations", {
        email: form.email.trim() || undefined,
        phone: form.phone.trim() || undefined,
        role: form.role,
      }),
    onSuccess: async () => {
      setOpen(false);
      setForm({ email: "", phone: "", role: "EMPLOYEE" });
      await qc.invalidateQueries({ queryKey: ["team-invitations"] });
    },
    onError: (e) => setError(e instanceof ApiError ? e.message : "Invite failed"),
  });

  if (membersQ.isLoading || invitesQ.isLoading) return <Spinner label="Loading team" />;
  if (membersQ.isError || invitesQ.isError) {
    const err = membersQ.error ?? invitesQ.error;
    return (
      <ErrorState
        message={err instanceof Error ? err.message : "Failed to load team"}
        onRetry={() => {
          void membersQ.refetch();
          void invitesQ.refetch();
        }}
      />
    );
  }

  const members = asRows(membersQ.data);
  const invitations = asRows(invitesQ.data);

  return (
    <div>
      <PageHeader
        title="Team"
        subtitle="Members and pending invitations"
        actions={<Button onClick={() => { setError(undefined); setOpen(true); }}>Invite member</Button>}
      />

      <h2 className="mb-2 font-display text-lg text-forest">Members</h2>
      {members.length === 0 ? (
        <EmptyState title="No members" />
      ) : (
        <Table className="mb-6">
          <THead>
            <tr>
              <Th>Name</Th>
              <Th>Contact</Th>
              <Th>Role</Th>
              <Th>Status</Th>
            </tr>
          </THead>
          <tbody>
            {members.map((row) => (
              <tr key={str(row, "membershipId", str(row, "id"))}>
                <Td className="font-medium">{str(row, "fullName", str(row, "userName"))}</Td>
                <Td>{str(row, "email", str(row, "phone"))}</Td>
                <Td>{str(row, "role")}</Td>
                <Td>
                  <Badge tone={row.status === "ACTIVE" ? "success" : "neutral"}>{str(row, "status", "ACTIVE")}</Badge>
                </Td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}

      <h2 className="mb-2 font-display text-lg text-forest">Invitations</h2>
      {invitations.length === 0 ? (
        <p className="text-sm text-muted">No pending invitations.</p>
      ) : (
        <Table>
          <THead>
            <tr>
              <Th>Contact</Th>
              <Th>Role</Th>
              <Th>Status</Th>
              <Th>Expires</Th>
            </tr>
          </THead>
          <tbody>
            {invitations.map((row) => (
              <tr key={str(row, "id")}>
                <Td>{str(row, "email", str(row, "phone"))}</Td>
                <Td>{str(row, "role")}</Td>
                <Td>{str(row, "status")}</Td>
                <Td>{formatDateTime(str(row, "expiresAt"))}</Td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}

      <Modal
        open={open}
        title="Invite team member"
        onClose={() => setOpen(false)}
        footer={
          <>
            <Button variant="secondary" onClick={() => setOpen(false)}>Cancel</Button>
            <Button
              disabled={(!form.email.trim() && !form.phone.trim()) || invite.isPending}
              onClick={() => invite.mutate()}
            >
              Send invite
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <div>
            <Label htmlFor="email">Email</Label>
            <Input id="email" type="email" value={form.email} onChange={(e) => setForm((f) => ({ ...f, email: e.target.value }))} />
          </div>
          <div>
            <Label htmlFor="phone">Phone</Label>
            <Input id="phone" value={form.phone} onChange={(e) => setForm((f) => ({ ...f, phone: e.target.value }))} />
          </div>
          <div>
            <Label htmlFor="role">Role</Label>
            <Select id="role" value={form.role} onChange={(e) => setForm((f) => ({ ...f, role: e.target.value as "MANAGER" | "EMPLOYEE" }))}>
              <option value="EMPLOYEE">Employee</option>
              <option value="MANAGER">Manager</option>
            </Select>
          </div>
          <p className="text-xs text-muted">Provide email or phone (at least one).</p>
          <FieldError message={error} />
        </div>
      </Modal>
    </div>
  );
}
