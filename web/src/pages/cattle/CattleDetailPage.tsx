import { useQuery } from "@tanstack/react-query";
import { Link, useParams } from "react-router-dom";
import { resources } from "@/api/resources";
import { useAuth } from "@/auth/AuthContext";
import { Badge } from "@/components/ui/Badge";
import { Button } from "@/components/ui/Button";
import { Card, CardTitle } from "@/components/ui/Card";
import { Table, THead, Th, Td } from "@/components/ui/Table";
import { ErrorState, PageHeader, Spinner } from "@/components/ui/States";
import { formatDate, formatQty } from "@/lib/format";
import { asRows, str } from "@/lib/lists";

export function CattleDetailPage() {
  const { id } = useParams<{ id: string }>();
  const { farm } = useAuth();

  const detail = useQuery({
    queryKey: ["cattle", id],
    queryFn: () => resources.cattleOne(id!),
    enabled: Boolean(id),
  });
  const production = useQuery({
    queryKey: ["cattle-production", id],
    queryFn: () => resources.cattleProduction(id!),
    enabled: Boolean(id),
  });

  if (!id) return <ErrorState message="Missing cattle id" />;
  if (detail.isLoading) return <Spinner label="Loading cattle" />;
  if (detail.isError) {
    return (
      <ErrorState
        message={detail.error instanceof Error ? detail.error.message : "Failed to load cattle"}
        onRetry={() => void detail.refetch()}
      />
    );
  }

  const cow = detail.data ?? {};
  const prodRows = asRows(production.data, ["productions", "items"]);

  return (
    <div>
      <PageHeader
        title={str(cow, "name", str(cow, "tag"))}
        subtitle={`Tag ${str(cow, "tag")}`}
        actions={
          <Link to={`/care?cattleId=${id}`}>
            <Button variant="secondary" type="button">
              Care records
            </Button>
          </Link>
        }
      />

      <Card className="mb-4">
        <CardTitle>Profile</CardTitle>
        <dl className="mt-3 grid gap-2 text-sm sm:grid-cols-2">
          <div>
            <dt className="text-muted">Type</dt>
            <dd className="font-medium">{str(cow, "animalType")}</dd>
          </div>
          <div>
            <dt className="text-muted">Breed</dt>
            <dd className="font-medium">{str(cow, "breed")}</dd>
          </div>
          <div>
            <dt className="text-muted">Gender</dt>
            <dd className="font-medium">{str(cow, "gender")}</dd>
          </div>
          <div>
            <dt className="text-muted">Status</dt>
            <dd>
              <Badge tone={cow.status === "ACTIVE" ? "success" : "neutral"}>{str(cow, "status")}</Badge>
            </dd>
          </div>
          <div>
            <dt className="text-muted">Lactation</dt>
            <dd className="font-medium">{str(cow, "lactationStatus")}</dd>
          </div>
          <div>
            <dt className="text-muted">Born / acquired</dt>
            <dd className="font-medium">{formatDate(str(cow, "birthDate", str(cow, "acquiredDate", "")))}</dd>
          </div>
        </dl>
      </Card>

      <PageHeader title="Milk production" subtitle="Recorded sessions" />
      {production.isLoading ? (
        <Spinner label="Loading production" />
      ) : production.isError ? (
        <ErrorState
          message={production.error instanceof Error ? production.error.message : "Failed to load production"}
          onRetry={() => void production.refetch()}
        />
      ) : prodRows.length === 0 ? (
        <p className="text-sm text-muted">No production records yet.</p>
      ) : (
        <Table>
          <THead>
            <tr>
              <Th>Date</Th>
              <Th>Session</Th>
              <Th>Litres</Th>
            </tr>
          </THead>
          <tbody>
            {prodRows.map((row) => (
              <tr key={str(row, "id")}>
                <Td>{formatDate(str(row, "productionDate"))}</Td>
                <Td>{str(row, "session")}</Td>
                <Td>{formatQty(row.litres, farm?.volumeUnit ?? "L")}</Td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}
    </div>
  );
}
