import { and, eq, gte, isNull, lte, sql } from "drizzle-orm";
import type { Database } from "../db/client.js";
import { milkProductions } from "../db/schema/index.js";
import { d, money2, volume3 } from "./money.js";

export async function sumLitresProduced(
  db: Database,
  farmId: string,
  fromDate: string,
  toDate: string,
): Promise<string> {
  const [row] = await db
    .select({
      litres: sql<string>`coalesce(sum(${milkProductions.litres}), 0)`,
    })
    .from(milkProductions)
    .where(
      and(
        eq(milkProductions.farmId, farmId),
        isNull(milkProductions.voidedAt),
        isNull(milkProductions.deletedAt),
        gte(milkProductions.productionDate, fromDate),
        lte(milkProductions.productionDate, toDate),
      ),
    );
  return volume3(row?.litres ?? "0");
}

/** Operating expenses ÷ litres produced. Null when production is zero. */
export function costPerLitreProduced(
  operatingExpenses: string,
  litresProduced: string,
): string | null {
  if (d(litresProduced).lte(0)) return null;
  return money2(d(operatingExpenses).div(d(litresProduced)));
}
