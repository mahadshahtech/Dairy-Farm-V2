import ExcelJS from "exceljs";
import PDFDocument from "pdfkit";
import {
  and,
  asc,
  desc,
  eq,
  gte,
  isNull,
  lte,
  sql,
} from "drizzle-orm";
import type { Database } from "../db/client.js";
import {
  breedingEvents,
  cattle,
  customers,
  expenseCategories,
  expenses,
  farms,
  feedConsumptions,
  feedTypes,
  healthEvents,
  milkProductions,
  milkSales,
} from "../db/schema/index.js";
import { badRequest } from "../lib/http-error.js";
import { farmLocalDate, monthRange } from "../lib/farm-dates.js";
import {
  d,
  displayMoney,
  displayVolume,
  excelMoneyNumber,
  excelVolumeNumber,
} from "../lib/money.js";
import { sanitizeSpreadsheetCell } from "../lib/spreadsheet-safe.js";
import { CattleService } from "./cattle-service.js";
import { FinanceService } from "./finance-service.js";
import { InvoiceService } from "./invoice-service.js";
import { LedgerService } from "./ledger-service.js";
import { requireActiveMembership } from "./membership-guard.js";
import {
  assertCanExportReports,
  assertCanViewBreeding,
  assertCanViewCattle,
  assertCanViewCustomers,
  assertCanViewExpenses,
  assertCanViewFeed,
  assertCanViewFinance,
  assertCanViewHealth,
  assertCanViewMilkSales,
  assertCanViewProduction,
} from "./permissions.js";
import { StatementService } from "./statement-service.js";

export const XLSX_REPORT_TYPES = [
  "milk_sales",
  "customer_balances",
  "expenses",
  "expense_categories",
  "pnl",
  "cattle",
  "milk_production",
  "feed_consumption",
  "veterinary",
  "breeding",
  "customer_statement",
] as const;

export const PDF_REPORT_TYPES = [
  "financial_summary",
  "pnl",
  "milk_sales",
  "expenses",
  "milk_production",
  "cattle_performance",
  "customer_statement",
  "invoice",
] as const;

export type XlsxReportType = (typeof XLSX_REPORT_TYPES)[number];
export type PdfReportType = (typeof PDF_REPORT_TYPES)[number];

export type ReportExportParams = {
  userId: string;
  farmId: string;
  membershipId: string;
  reportType: XlsxReportType | PdfReportType;
  fromDate?: string;
  toDate?: string;
  yearMonth?: string;
  customerId?: string;
  invoiceId?: string;
};

type FarmContext = {
  farmName: string;
  timezone: string;
  fromDate: string;
  toDate: string;
};

const XLSX_MIME =
  "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

function txt(value: unknown): string {
  const v = sanitizeSpreadsheetCell(value);
  if (v == null) return "";
  return String(v);
}

function safeFilenamePart(value: string): string {
  return value.replace(/[^a-zA-Z0-9_-]/g, "");
}

function buildFilename(
  reportType: string,
  fromDate: string,
  toDate: string,
  ext: "xlsx" | "pdf",
): string {
  return `DairyFarm_${safeFilenamePart(reportType)}_${safeFilenamePart(fromDate)}_${safeFilenamePart(toDate)}.${ext}`;
}

function pdfToBuffer(
  build: (doc: PDFKit.PDFDocument) => void,
): Promise<Buffer> {
  return new Promise((resolve, reject) => {
    const doc = new PDFDocument({ margin: 50, size: "A4" });
    const chunks: Buffer[] = [];
    doc.on("data", (chunk: Buffer) => chunks.push(chunk));
    doc.on("end", () => resolve(Buffer.concat(chunks)));
    doc.on("error", reject);
    build(doc);
    doc.end();
  });
}

export class ReportExportService {
  private readonly finance: FinanceService;
  private readonly statements: StatementService;
  private readonly invoices: InvoiceService;
  private readonly cattle: CattleService;
  private readonly ledger: LedgerService;

  constructor(private readonly db: Database) {
    this.finance = new FinanceService(db);
    this.statements = new StatementService(db);
    this.invoices = new InvoiceService(db);
    this.cattle = new CattleService(db);
    this.ledger = new LedgerService(db);
  }

  async exportWorkbook(params: ReportExportParams & { reportType: XlsxReportType }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanExportReports(membership);
    this.assertViewPermission(params.reportType, membership);

    const ctx = await this.resolveContext(params);
    const workbook = new ExcelJS.Workbook();
    workbook.creator = "DairyFarm";

    switch (params.reportType) {
      case "milk_sales":
        await this.workbookMilkSales(workbook, params, ctx);
        break;
      case "customer_balances":
        await this.workbookCustomerBalances(workbook, params, ctx);
        break;
      case "expenses":
        await this.workbookExpenses(workbook, params, ctx);
        break;
      case "expense_categories":
        await this.workbookExpenseCategories(workbook, params, ctx);
        break;
      case "pnl":
        await this.workbookPnl(workbook, params, ctx);
        break;
      case "cattle":
        await this.workbookCattle(workbook, params, ctx);
        break;
      case "milk_production":
        await this.workbookMilkProduction(workbook, params, ctx);
        break;
      case "feed_consumption":
        await this.workbookFeedConsumption(workbook, params, ctx);
        break;
      case "veterinary":
        await this.workbookVeterinary(workbook, params, ctx);
        break;
      case "breeding":
        await this.workbookBreeding(workbook, params, ctx);
        break;
      case "customer_statement":
        await this.workbookCustomerStatement(workbook, params, ctx);
        break;
      default:
        throw badRequest("Unsupported workbook report type");
    }

    const buffer = Buffer.from(await workbook.xlsx.writeBuffer());
    return {
      filename: buildFilename(params.reportType, ctx.fromDate, ctx.toDate, "xlsx"),
      contentType: XLSX_MIME,
      buffer,
    };
  }

  async exportPdf(params: ReportExportParams & { reportType: PdfReportType }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanExportReports(membership);
    this.assertViewPermission(params.reportType, membership);

    if (params.reportType === "invoice") {
      if (!params.invoiceId) {
        throw badRequest("invoiceId is required for invoice PDF");
      }
      const inv = await this.invoices.getInvoice({
        userId: params.userId,
        farmId: params.farmId,
        membershipId: params.membershipId,
        invoiceId: params.invoiceId,
      });
      const issueDate = inv.invoice.issueDate;
      const buffer = await this.pdfInvoice(inv);
      return {
        filename: buildFilename("invoice", issueDate, issueDate, "pdf"),
        contentType: "application/pdf",
        buffer,
      };
    }

    const ctx = await this.resolveContext(params);
    let buffer: Buffer;

    switch (params.reportType) {
      case "financial_summary":
        buffer = await this.pdfFinancialSummary(params, ctx);
        break;
      case "pnl":
        buffer = await this.pdfPnl(params, ctx);
        break;
      case "milk_sales":
        buffer = await this.pdfMilkSales(params, ctx);
        break;
      case "expenses":
        buffer = await this.pdfExpenses(params, ctx);
        break;
      case "milk_production":
        buffer = await this.pdfMilkProduction(params, ctx);
        break;
      case "cattle_performance":
        buffer = await this.pdfCattlePerformance(params, ctx);
        break;
      case "customer_statement":
        buffer = await this.pdfCustomerStatement(params, ctx);
        break;
      default:
        throw badRequest("Unsupported PDF report type");
    }

    return {
      filename: buildFilename(params.reportType, ctx.fromDate, ctx.toDate, "pdf"),
      contentType: "application/pdf",
      buffer,
    };
  }

  private assertViewPermission(
    reportType: XlsxReportType | PdfReportType,
    membership: Awaited<ReturnType<typeof requireActiveMembership>>,
  ) {
    switch (reportType) {
      case "milk_sales":
        assertCanViewMilkSales(membership);
        break;
      case "customer_balances":
      case "customer_statement":
        assertCanViewCustomers(membership);
        if (reportType === "customer_statement") {
          assertCanViewMilkSales(membership);
        }
        break;
      case "expenses":
      case "expense_categories":
        assertCanViewExpenses(membership);
        break;
      case "pnl":
      case "financial_summary":
        assertCanViewFinance(membership);
        break;
      case "cattle":
        assertCanViewCattle(membership);
        break;
      case "milk_production":
        assertCanViewProduction(membership);
        break;
      case "feed_consumption":
        assertCanViewFeed(membership);
        break;
      case "veterinary":
        assertCanViewHealth(membership);
        break;
      case "breeding":
        assertCanViewBreeding(membership);
        break;
      case "cattle_performance":
        assertCanViewProduction(membership);
        break;
      case "invoice":
        assertCanViewMilkSales(membership);
        break;
      default:
        break;
    }
  }

  private async resolveContext(
    params: ReportExportParams,
  ): Promise<FarmContext> {
    const [farm] = await this.db
      .select({ name: farms.name, timezone: farms.timezone })
      .from(farms)
      .where(eq(farms.id, params.farmId))
      .limit(1);

    const timezone = farm?.timezone ?? "Asia/Karachi";
    let fromDate = params.fromDate;
    let toDate = params.toDate;

    if (params.yearMonth) {
      const range = monthRange(params.yearMonth);
      fromDate = range.fromDate;
      toDate = range.toDate;
    } else if (!fromDate || !toDate) {
      const today = farmLocalDate(timezone);
      const range = monthRange(today.slice(0, 7));
      fromDate = range.fromDate;
      toDate = range.toDate;
    }

    if (!/^\d{4}-\d{2}-\d{2}$/.test(fromDate) || !/^\d{4}-\d{2}-\d{2}$/.test(toDate)) {
      throw badRequest("Dates must be YYYY-MM-DD");
    }
    if (fromDate > toDate) throw badRequest("fromDate must be <= toDate");

    return {
      farmName: farm?.name ?? "Farm",
      timezone,
      fromDate,
      toDate,
    };
  }

  private addSheetHeader(
    sheet: ExcelJS.Worksheet,
    ctx: FarmContext,
    title: string,
    headers: string[],
  ): number {
    sheet.addRow([txt(ctx.farmName)]);
    sheet.addRow([txt(`${title} (${ctx.fromDate} — ${ctx.toDate})`)]);
    const headerRow = sheet.addRow(headers.map((h) => txt(h)));
    headerRow.font = { bold: true };
    sheet.views = [{ state: "frozen", ySplit: headerRow.number }];
    return headerRow.number;
  }

  private async workbookMilkSales(
    workbook: ExcelJS.Workbook,
    params: ReportExportParams,
    ctx: FarmContext,
  ) {
    const sheet = workbook.addWorksheet("Milk Sales");
    this.addSheetHeader(sheet, ctx, "Milk Sales", [
      "sale_date",
      "customer",
      "litres",
      "rate",
      "amount",
      "sale_type",
      "notes",
    ]);

    const rows = await this.db
      .select({
        saleDate: milkSales.saleDate,
        customerName: customers.name,
        litres: milkSales.litres,
        rate: milkSales.rate,
        amount: milkSales.amount,
        saleType: milkSales.saleType,
        notes: milkSales.notes,
      })
      .from(milkSales)
      .innerJoin(customers, eq(customers.id, milkSales.customerId))
      .where(
        and(
          eq(milkSales.farmId, params.farmId),
          isNull(milkSales.voidedAt),
          isNull(milkSales.deletedAt),
          gte(milkSales.saleDate, ctx.fromDate),
          lte(milkSales.saleDate, ctx.toDate),
        ),
      )
      .orderBy(desc(milkSales.saleDate));

    let totalLitres = d(0);
    let totalAmount = d(0);
    for (const r of rows) {
      totalLitres = totalLitres.plus(d(r.litres));
      totalAmount = totalAmount.plus(d(r.amount));
      sheet.addRow([
        txt(r.saleDate),
        txt(r.customerName),
        excelVolumeNumber(r.litres),
        excelMoneyNumber(r.rate),
        excelMoneyNumber(r.amount),
        txt(r.saleType),
        txt(r.notes ?? ""),
      ]);
    }
    const totalRow = sheet.addRow([
      txt("TOTAL"),
      txt(""),
      excelVolumeNumber(totalLitres),
      txt(""),
      excelMoneyNumber(totalAmount),
      txt(""),
      txt(""),
    ]);
    totalRow.font = { bold: true };
  }

  private async workbookCustomerBalances(
    workbook: ExcelJS.Workbook,
    _params: ReportExportParams,
    ctx: FarmContext,
  ) {
    const sheet = workbook.addWorksheet("Customer Balances");
    this.addSheetHeader(sheet, ctx, "Customer Balances (all-time)", [
      "name",
      "phone",
      "status",
      "total_litres",
      "total_billed",
      "total_paid",
      "outstanding",
    ]);

    const custRows = await this.db
      .select()
      .from(customers)
      .where(
        and(eq(customers.farmId, _params.farmId), isNull(customers.deletedAt)),
      )
      .orderBy(asc(customers.name));

    let sumBilled = d(0);
    let sumPaid = d(0);
    let sumOutstanding = d(0);
    for (const c of custRows) {
      const led = await this.ledger.summarizeCustomer(_params.farmId, c.id);
      sumBilled = sumBilled.plus(d(led.totalBilled));
      sumPaid = sumPaid.plus(d(led.totalPaid));
      sumOutstanding = sumOutstanding.plus(d(led.outstanding));
      sheet.addRow([
        txt(c.name),
        txt(c.phone ?? ""),
        txt(c.status),
        excelVolumeNumber(led.totalLitres),
        excelMoneyNumber(led.totalBilled),
        excelMoneyNumber(led.totalPaid),
        excelMoneyNumber(led.outstanding),
      ]);
    }
    const totalRow = sheet.addRow([
      txt("TOTAL"),
      txt(""),
      txt(""),
      txt(""),
      excelMoneyNumber(sumBilled),
      excelMoneyNumber(sumPaid),
      excelMoneyNumber(sumOutstanding),
    ]);
    totalRow.font = { bold: true };
  }

  private async workbookExpenses(
    workbook: ExcelJS.Workbook,
    params: ReportExportParams,
    ctx: FarmContext,
  ) {
    const sheet = workbook.addWorksheet("Expenses");
    this.addSheetHeader(sheet, ctx, "Expenses", [
      "expense_date",
      "category",
      "description",
      "quantity",
      "unit",
      "rate",
      "amount",
      "notes",
    ]);

    const rows = await this.db
      .select({
        expenseDate: expenses.expenseDate,
        categoryName: expenseCategories.name,
        description: expenses.description,
        quantity: expenses.quantity,
        unit: expenses.unit,
        rate: expenses.rate,
        amount: expenses.amount,
        notes: expenses.notes,
      })
      .from(expenses)
      .innerJoin(
        expenseCategories,
        eq(expenseCategories.id, expenses.categoryId),
      )
      .where(
        and(
          eq(expenses.farmId, params.farmId),
          isNull(expenses.voidedAt),
          isNull(expenses.deletedAt),
          gte(expenses.expenseDate, ctx.fromDate),
          lte(expenses.expenseDate, ctx.toDate),
        ),
      )
      .orderBy(desc(expenses.expenseDate));

    let total = d(0);
    for (const r of rows) {
      total = total.plus(d(r.amount));
      sheet.addRow([
        txt(r.expenseDate),
        txt(r.categoryName),
        txt(r.description),
        excelVolumeNumber(r.quantity),
        txt(r.unit),
        excelMoneyNumber(r.rate),
        excelMoneyNumber(r.amount),
        txt(r.notes ?? ""),
      ]);
    }
    const totalRow = sheet.addRow([
      txt("TOTAL"),
      txt(""),
      txt(""),
      txt(""),
      txt(""),
      txt(""),
      excelMoneyNumber(total),
      txt(""),
    ]);
    totalRow.font = { bold: true };
  }

  private async workbookExpenseCategories(
    workbook: ExcelJS.Workbook,
    params: ReportExportParams,
    ctx: FarmContext,
  ) {
    const sheet = workbook.addWorksheet("Expense Categories");
    this.addSheetHeader(sheet, ctx, "Expenses by Category", [
      "category",
      "count",
      "total_amount",
    ]);

    const breakdown = await this.finance.expensesBreakdown({
      userId: params.userId,
      farmId: params.farmId,
      membershipId: params.membershipId,
      fromDate: ctx.fromDate,
      toDate: ctx.toDate,
    });

    for (const c of breakdown.categories) {
      sheet.addRow([
        txt(c.categoryName),
        Number(c.count),
        excelMoneyNumber(c.totalAmount),
      ]);
    }
    const totalRow = sheet.addRow([
      txt("TOTAL"),
      txt(""),
      excelMoneyNumber(breakdown.total),
    ]);
    totalRow.font = { bold: true };
  }

  private async workbookPnl(
    workbook: ExcelJS.Workbook,
    params: ReportExportParams,
    ctx: FarmContext,
  ) {
    const pnl = await this.finance.pnl({
      userId: params.userId,
      farmId: params.farmId,
      membershipId: params.membershipId,
      fromDate: ctx.fromDate,
      toDate: ctx.toDate,
    });

    const sheet = workbook.addWorksheet("P and L");
    sheet.addRow([txt(ctx.farmName)]);
    sheet.addRow([
      txt(`Profit & Loss (${ctx.fromDate} — ${ctx.toDate})`),
    ]);
    const headerRow = sheet.addRow([txt("Metric"), txt("Value")]);
    headerRow.font = { bold: true };
    sheet.views = [{ state: "frozen", ySplit: headerRow.number }];

    const metrics: [string, string | number][] = [
      ["Billed revenue", excelMoneyNumber(pnl.billedRevenue)],
      ["Payments collected", excelMoneyNumber(pnl.paymentsCollected)],
      ["Outstanding receivables", excelMoneyNumber(pnl.outstandingReceivables)],
      ["Operating expenses", excelMoneyNumber(pnl.operatingExpenses)],
      ["Operating profit", excelMoneyNumber(pnl.operatingProfit)],
      ["Profit margin %", pnl.profitMarginPercent ?? "—"],
      ["Litres sold", excelVolumeNumber(pnl.litresSold)],
      ["Litres produced", excelVolumeNumber(pnl.litresProduced)],
      [
        "Cost per litre sold",
        pnl.costPerLitreSold != null
          ? excelMoneyNumber(pnl.costPerLitreSold)
          : "—",
      ],
      [
        "Cost per litre produced",
        pnl.costPerLitreProduced != null
          ? excelMoneyNumber(pnl.costPerLitreProduced)
          : "—",
      ],
    ];
    for (const [label, value] of metrics) {
      sheet.addRow([
        txt(label),
        typeof value === "number" ? value : txt(value),
      ]);
    }

    sheet.addRow([]);
    const catHeader = sheet.addRow([
      txt("Expense category"),
      txt("Count"),
      txt("Amount"),
    ]);
    catHeader.font = { bold: true };
    let expenseTotal = d(0);
    for (const c of pnl.expenses) {
      expenseTotal = expenseTotal.plus(d(c.totalAmount));
      sheet.addRow([
        txt(c.categoryName),
        Number(c.count),
        excelMoneyNumber(c.totalAmount),
      ]);
    }
    const totalRow = sheet.addRow([
      txt("TOTAL"),
      txt(""),
      excelMoneyNumber(expenseTotal),
    ]);
    totalRow.font = { bold: true };
  }

  private async workbookCattle(
    workbook: ExcelJS.Workbook,
    params: ReportExportParams,
    ctx: FarmContext,
  ) {
    const sheet = workbook.addWorksheet("Cattle");
    this.addSheetHeader(sheet, ctx, "Cattle Register", [
      "tag",
      "name",
      "breed",
      "gender",
      "status",
      "dob",
      "lactation_status",
      "production_status",
    ]);

    const rows = await this.db
      .select()
      .from(cattle)
      .where(
        and(eq(cattle.farmId, params.farmId), isNull(cattle.deletedAt)),
      )
      .orderBy(asc(cattle.tag));

    for (const r of rows) {
      sheet.addRow([
        txt(r.tag),
        txt(r.name ?? ""),
        txt(r.breed ?? ""),
        txt(r.gender),
        txt(r.status),
        txt(r.dateOfBirth ?? ""),
        txt(r.lactationStatus ?? ""),
        txt(r.productionStatus ?? ""),
      ]);
    }
    const totalRow = sheet.addRow([txt(`TOTAL animals: ${rows.length}`)]);
    totalRow.font = { bold: true };
  }

  private async workbookMilkProduction(
    workbook: ExcelJS.Workbook,
    params: ReportExportParams,
    ctx: FarmContext,
  ) {
    const sheet = workbook.addWorksheet("Milk Production");
    this.addSheetHeader(sheet, ctx, "Milk Production", [
      "production_date",
      "tag",
      "name",
      "session",
      "litres",
      "notes",
    ]);

    const rows = await this.db
      .select({
        productionDate: milkProductions.productionDate,
        tag: cattle.tag,
        name: cattle.name,
        session: milkProductions.session,
        litres: milkProductions.litres,
        notes: milkProductions.notes,
      })
      .from(milkProductions)
      .innerJoin(cattle, eq(cattle.id, milkProductions.cattleId))
      .where(
        and(
          eq(milkProductions.farmId, params.farmId),
          isNull(milkProductions.voidedAt),
          isNull(milkProductions.deletedAt),
          gte(milkProductions.productionDate, ctx.fromDate),
          lte(milkProductions.productionDate, ctx.toDate),
        ),
      )
      .orderBy(desc(milkProductions.productionDate), asc(milkProductions.session));

    let total = d(0);
    for (const r of rows) {
      total = total.plus(d(r.litres));
      sheet.addRow([
        txt(r.productionDate),
        txt(r.tag),
        txt(r.name ?? ""),
        txt(r.session),
        excelVolumeNumber(r.litres),
        txt(r.notes ?? ""),
      ]);
    }
    const totalRow = sheet.addRow([
      txt("TOTAL"),
      txt(""),
      txt(""),
      txt(""),
      excelVolumeNumber(total),
      txt(""),
    ]);
    totalRow.font = { bold: true };
  }

  private async workbookFeedConsumption(
    workbook: ExcelJS.Workbook,
    params: ReportExportParams,
    ctx: FarmContext,
  ) {
    const sheet = workbook.addWorksheet("Feed Consumption");
    this.addSheetHeader(sheet, ctx, "Feed Consumption", [
      "consumed_on",
      "feed_type",
      "cattle_tag",
      "group_label",
      "quantity",
      "estimated_cost",
      "notes",
    ]);

    const rows = await this.db
      .select({
        consumedOn: feedConsumptions.consumedOn,
        feedName: feedTypes.name,
        tag: cattle.tag,
        groupLabel: feedConsumptions.groupLabel,
        quantity: feedConsumptions.quantity,
        estimatedCost: feedConsumptions.estimatedCost,
        notes: feedConsumptions.notes,
      })
      .from(feedConsumptions)
      .innerJoin(feedTypes, eq(feedTypes.id, feedConsumptions.feedTypeId))
      .leftJoin(cattle, eq(cattle.id, feedConsumptions.cattleId))
      .where(
        and(
          eq(feedConsumptions.farmId, params.farmId),
          isNull(feedConsumptions.voidedAt),
          isNull(feedConsumptions.deletedAt),
          gte(feedConsumptions.consumedOn, ctx.fromDate),
          lte(feedConsumptions.consumedOn, ctx.toDate),
        ),
      )
      .orderBy(desc(feedConsumptions.consumedOn));

    let totalQty = d(0);
    let totalCost = d(0);
    for (const r of rows) {
      totalQty = totalQty.plus(d(r.quantity));
      totalCost = totalCost.plus(d(r.estimatedCost ?? 0));
      sheet.addRow([
        txt(r.consumedOn),
        txt(r.feedName),
        txt(r.tag ?? ""),
        txt(r.groupLabel ?? ""),
        excelVolumeNumber(r.quantity),
        excelMoneyNumber(r.estimatedCost ?? "0"),
        txt(r.notes ?? ""),
      ]);
    }
    const totalRow = sheet.addRow([
      txt("TOTAL"),
      txt(""),
      txt(""),
      txt(""),
      excelVolumeNumber(totalQty),
      excelMoneyNumber(totalCost),
      txt(""),
    ]);
    totalRow.font = { bold: true };
  }

  private async workbookVeterinary(
    workbook: ExcelJS.Workbook,
    params: ReportExportParams,
    ctx: FarmContext,
  ) {
    const sheet = workbook.addWorksheet("Veterinary");
    this.addSheetHeader(sheet, ctx, "Health Events", [
      "event_date",
      "tag",
      "event_type",
      "title",
      "veterinarian",
      "treatment_cost",
      "follow_up_date",
    ]);

    const rows = await this.db
      .select({
        eventDate: healthEvents.eventDate,
        tag: cattle.tag,
        eventType: healthEvents.eventType,
        title: healthEvents.title,
        veterinarian: healthEvents.veterinarian,
        treatmentCost: healthEvents.treatmentCost,
        followUpDate: healthEvents.followUpDate,
      })
      .from(healthEvents)
      .innerJoin(cattle, eq(cattle.id, healthEvents.cattleId))
      .where(
        and(
          eq(healthEvents.farmId, params.farmId),
          isNull(healthEvents.voidedAt),
          isNull(healthEvents.deletedAt),
          gte(healthEvents.eventDate, ctx.fromDate),
          lte(healthEvents.eventDate, ctx.toDate),
        ),
      )
      .orderBy(desc(healthEvents.eventDate));

    let totalCost = d(0);
    for (const r of rows) {
      totalCost = totalCost.plus(d(r.treatmentCost ?? 0));
      sheet.addRow([
        txt(r.eventDate),
        txt(r.tag),
        txt(r.eventType),
        txt(r.title),
        txt(r.veterinarian ?? ""),
        excelMoneyNumber(r.treatmentCost ?? "0"),
        txt(r.followUpDate ?? ""),
      ]);
    }
    const totalRow = sheet.addRow([
      txt("TOTAL"),
      txt(""),
      txt(""),
      txt(""),
      txt(""),
      excelMoneyNumber(totalCost),
      txt(""),
    ]);
    totalRow.font = { bold: true };
  }

  private async workbookBreeding(
    workbook: ExcelJS.Workbook,
    params: ReportExportParams,
    ctx: FarmContext,
  ) {
    const sheet = workbook.addWorksheet("Breeding");
    this.addSheetHeader(sheet, ctx, "Breeding Events", [
      "event_date",
      "tag",
      "event_type",
      "method",
      "result",
      "expected_calving",
      "notes",
    ]);

    const rows = await this.db
      .select({
        eventDate: breedingEvents.eventDate,
        tag: cattle.tag,
        eventType: breedingEvents.eventType,
        method: breedingEvents.method,
        result: breedingEvents.result,
        expectedCalvingDate: breedingEvents.expectedCalvingDate,
        notes: breedingEvents.notes,
      })
      .from(breedingEvents)
      .innerJoin(cattle, eq(cattle.id, breedingEvents.cattleId))
      .where(
        and(
          eq(breedingEvents.farmId, params.farmId),
          isNull(breedingEvents.voidedAt),
          isNull(breedingEvents.deletedAt),
          gte(breedingEvents.eventDate, ctx.fromDate),
          lte(breedingEvents.eventDate, ctx.toDate),
        ),
      )
      .orderBy(desc(breedingEvents.eventDate));

    for (const r of rows) {
      sheet.addRow([
        txt(r.eventDate),
        txt(r.tag),
        txt(r.eventType),
        txt(r.method ?? ""),
        txt(r.result ?? ""),
        txt(r.expectedCalvingDate ?? ""),
        txt(r.notes ?? ""),
      ]);
    }
    const totalRow = sheet.addRow([txt(`TOTAL events: ${rows.length}`)]);
    totalRow.font = { bold: true };
  }

  private async workbookCustomerStatement(
    workbook: ExcelJS.Workbook,
    params: ReportExportParams,
    ctx: FarmContext,
  ) {
    if (!params.customerId) {
      throw badRequest("customerId is required for customer_statement export");
    }

    const stmt = await this.statements.buildCustomerStatement({
      userId: params.userId,
      farmId: params.farmId,
      membershipId: params.membershipId,
      customerId: params.customerId,
      fromDate: ctx.fromDate,
      toDate: ctx.toDate,
    });

    const sheet = workbook.addWorksheet("Statement");
    sheet.addRow([txt(stmt.farm.name)]);
    sheet.addRow([
      txt(
        `Customer statement: ${stmt.customer.name} (${stmt.period.fromDate} — ${stmt.period.toDate})`,
      ),
    ]);
    sheet.addRow([
      txt(`Opening balance: ${stmt.openingBalance}`),
      txt(`Closing balance: ${stmt.closingBalance}`),
    ]);

    const headerRow = sheet.addRow([
      txt("Date"),
      txt("Description"),
      txt("Litres"),
      txt("Rate"),
      txt("Billed"),
      txt("Collected"),
    ]);
    headerRow.font = { bold: true };
    sheet.views = [{ state: "frozen", ySplit: headerRow.number }];

    for (const line of stmt.lines) {
      sheet.addRow([
        txt(line.date),
        txt(line.description),
        line.litres != null && line.litres !== ""
          ? excelVolumeNumber(line.litres)
          : "",
        line.rate != null && line.rate !== ""
          ? excelMoneyNumber(line.rate)
          : "",
        line.billed != null && line.billed !== ""
          ? excelMoneyNumber(line.billed)
          : "",
        line.collected != null && line.collected !== ""
          ? excelMoneyNumber(line.collected)
          : "",
      ]);
    }
    const totalRow = sheet.addRow([
      txt("TOTAL"),
      txt(""),
      excelVolumeNumber(stmt.totalLitresSupplied),
      txt(""),
      excelMoneyNumber(stmt.totalBilled),
      excelMoneyNumber(stmt.totalCollected),
    ]);
    totalRow.font = { bold: true };
  }

  private pdfHeader(doc: PDFKit.PDFDocument, ctx: FarmContext, title: string): void {
    doc.fontSize(16).text(ctx.farmName, { align: "center" });
    doc.fontSize(12).text(title, { align: "center" });
    doc.fontSize(10).text(`${ctx.fromDate} — ${ctx.toDate}`, { align: "center" });
    doc.moveDown();
  }

  private ensureSpace(doc: PDFKit.PDFDocument, y: number, needed: number): number {
    const bottom = doc.page.height - doc.page.margins.bottom;
    if (y + needed > bottom) {
      doc.addPage();
      return doc.page.margins.top;
    }
    return y;
  }

  private async pdfFinancialSummary(
    params: ReportExportParams,
    ctx: FarmContext,
  ): Promise<Buffer> {
    const summary = await this.finance.summary({
      userId: params.userId,
      farmId: params.farmId,
      membershipId: params.membershipId,
      fromDate: ctx.fromDate,
      toDate: ctx.toDate,
      includePrevious: true,
    });

    return pdfToBuffer((doc) => {
      this.pdfHeader(doc, ctx, "Financial Summary");
      const lines: [string, string][] = [
        ["Billed revenue", `Rs. ${displayMoney(summary.billedRevenue)}`],
        ["Payments collected", `Rs. ${displayMoney(summary.paymentsCollected)}`],
        [
          "Outstanding receivables",
          `Rs. ${displayMoney(summary.outstandingReceivables)}`,
        ],
        ["Operating expenses", `Rs. ${displayMoney(summary.operatingExpenses)}`],
        ["Operating profit", `Rs. ${displayMoney(summary.operatingProfit)}`],
        ["Profit margin %", summary.profitMarginPercent ?? "—"],
        ["Litres sold", displayVolume(summary.litresSold)],
        ["Litres produced", displayVolume(summary.litresProduced)],
        [
          "Cost per litre sold",
          summary.costPerLitreSold != null
            ? `Rs. ${displayMoney(summary.costPerLitreSold)}`
            : "—",
        ],
        [
          "Net cash movement (est.)",
          `Rs. ${displayMoney(summary.netCashMovementEstimate)}`,
        ],
      ];
      for (const [label, value] of lines) {
        doc.fontSize(10).text(`${label}: ${value}`);
      }
      if (summary.previousPeriod) {
        doc.moveDown();
        doc.fontSize(11).text("Previous period", { underline: true });
        doc.fontSize(10).text(
          `Revenue: Rs. ${displayMoney(summary.previousPeriod.billedRevenue)} | Expenses: Rs. ${displayMoney(summary.previousPeriod.operatingExpenses)} | Profit: Rs. ${displayMoney(summary.previousPeriod.operatingProfit)}`,
        );
      }
    });
  }

  private async pdfPnl(
    params: ReportExportParams,
    ctx: FarmContext,
  ): Promise<Buffer> {
    const pnl = await this.finance.pnl({
      userId: params.userId,
      farmId: params.farmId,
      membershipId: params.membershipId,
      fromDate: ctx.fromDate,
      toDate: ctx.toDate,
    });

    return pdfToBuffer((doc) => {
      this.pdfHeader(doc, ctx, "Profit & Loss");
      doc
        .fontSize(10)
        .text(`Billed revenue: Rs. ${displayMoney(pnl.billedRevenue)}`);
      doc.text(`Operating expenses: Rs. ${displayMoney(pnl.operatingExpenses)}`);
      doc.text(`Operating profit: Rs. ${displayMoney(pnl.operatingProfit)}`);
      doc.moveDown();
      doc.fontSize(11).text("Expenses by category", { underline: true });
      for (const c of pnl.expenses) {
        doc
          .fontSize(10)
          .text(
            `${c.categoryName}: Rs. ${displayMoney(c.totalAmount)} (${c.count})`,
          );
      }
      doc.moveDown();
      doc
        .font("Helvetica-Bold")
        .text(`Total expenses: Rs. ${displayMoney(pnl.expenseTotal)}`);
    });
  }

  private async pdfMilkSales(
    params: ReportExportParams,
    ctx: FarmContext,
  ): Promise<Buffer> {
    const rows = await this.db
      .select({
        saleDate: milkSales.saleDate,
        customerName: customers.name,
        litres: milkSales.litres,
        rate: milkSales.rate,
        amount: milkSales.amount,
        saleType: milkSales.saleType,
      })
      .from(milkSales)
      .innerJoin(customers, eq(customers.id, milkSales.customerId))
      .where(
        and(
          eq(milkSales.farmId, params.farmId),
          isNull(milkSales.voidedAt),
          isNull(milkSales.deletedAt),
          gte(milkSales.saleDate, ctx.fromDate),
          lte(milkSales.saleDate, ctx.toDate),
        ),
      )
      .orderBy(desc(milkSales.saleDate))
      .limit(500);

    let totalLitres = d(0);
    let totalAmount = d(0);
    for (const r of rows) {
      totalLitres = totalLitres.plus(d(r.litres));
      totalAmount = totalAmount.plus(d(r.amount));
    }

    return pdfToBuffer((doc) => {
      this.pdfHeader(doc, ctx, "Milk Sales");
      let y = doc.y;
      const col = [50, 110, 220, 280, 330, 400];
      const headers = ["Date", "Customer", "L", "Rate", "Amount", "Type"];
      doc.font("Helvetica-Bold").fontSize(9);
      for (let i = 0; i < headers.length; i++) {
        doc.text(headers[i]!, col[i]!, y, { width: 90, lineBreak: false });
      }
      y += 14;
      doc.font("Helvetica").fontSize(8);
      for (const r of rows) {
        y = this.ensureSpace(doc, y, 14);
        doc.text(r.saleDate, col[0]!, y, { width: 55, lineBreak: false });
        doc.text(r.customerName.slice(0, 18), col[1]!, y, {
          width: 100,
          lineBreak: false,
        });
        doc.text(displayVolume(r.litres), col[2]!, y, {
          width: 50,
          lineBreak: false,
        });
        doc.text(displayMoney(r.rate), col[3]!, y, {
          width: 45,
          lineBreak: false,
        });
        doc.text(displayMoney(r.amount), col[4]!, y, {
          width: 55,
          lineBreak: false,
        });
        doc.text(r.saleType, col[5]!, y, { width: 50, lineBreak: false });
        y += 12;
      }
      y = this.ensureSpace(doc, y, 20);
      doc.font("Helvetica-Bold").fontSize(10);
      doc.text(
        `Totals: ${displayVolume(totalLitres)} L | Rs. ${displayMoney(totalAmount)}`,
        50,
        y,
      );
    });
  }

  private async pdfExpenses(
    params: ReportExportParams,
    ctx: FarmContext,
  ): Promise<Buffer> {
    const rows = await this.db
      .select({
        expenseDate: expenses.expenseDate,
        categoryName: expenseCategories.name,
        description: expenses.description,
        amount: expenses.amount,
      })
      .from(expenses)
      .innerJoin(
        expenseCategories,
        eq(expenseCategories.id, expenses.categoryId),
      )
      .where(
        and(
          eq(expenses.farmId, params.farmId),
          isNull(expenses.voidedAt),
          isNull(expenses.deletedAt),
          gte(expenses.expenseDate, ctx.fromDate),
          lte(expenses.expenseDate, ctx.toDate),
        ),
      )
      .orderBy(desc(expenses.expenseDate))
      .limit(500);

    let total = d(0);
    for (const r of rows) {
      total = total.plus(d(r.amount));
    }

    return pdfToBuffer((doc) => {
      this.pdfHeader(doc, ctx, "Expenses");
      let y = doc.y;
      const col = [50, 110, 250, 450];
      doc.font("Helvetica-Bold").fontSize(9);
      for (const [i, h] of ["Date", "Category", "Description", "Amount"].entries()) {
        doc.text(h, col[i]!, y, { width: 120, lineBreak: false });
      }
      y += 14;
      doc.font("Helvetica").fontSize(8);
      for (const r of rows) {
        y = this.ensureSpace(doc, y, 14);
        doc.text(r.expenseDate, col[0]!, y, { width: 55, lineBreak: false });
        doc.text((r.categoryName ?? "").slice(0, 20), col[1]!, y, {
          width: 130,
          lineBreak: false,
        });
        doc.text(r.description.slice(0, 40), col[2]!, y, {
          width: 190,
          lineBreak: false,
        });
        doc.text(`Rs. ${displayMoney(r.amount)}`, col[3]!, y, {
          width: 60,
          lineBreak: false,
        });
        y += 12;
      }
      y = this.ensureSpace(doc, y, 20);
      doc
        .font("Helvetica-Bold")
        .text(`Total: Rs. ${displayMoney(total)}`, 50, y);
    });
  }

  private async pdfMilkProduction(
    params: ReportExportParams,
    ctx: FarmContext,
  ): Promise<Buffer> {
    const [agg] = await this.db
      .select({
        total: sql<string>`coalesce(sum(${milkProductions.litres}), 0)`,
        entries: sql<number>`count(*)::int`,
      })
      .from(milkProductions)
      .where(
        and(
          eq(milkProductions.farmId, params.farmId),
          isNull(milkProductions.voidedAt),
          isNull(milkProductions.deletedAt),
          gte(milkProductions.productionDate, ctx.fromDate),
          lte(milkProductions.productionDate, ctx.toDate),
        ),
      );

    const daily = await this.db
      .select({
        productionDate: milkProductions.productionDate,
        litres: sql<string>`coalesce(sum(${milkProductions.litres}), 0)`,
      })
      .from(milkProductions)
      .where(
        and(
          eq(milkProductions.farmId, params.farmId),
          isNull(milkProductions.voidedAt),
          isNull(milkProductions.deletedAt),
          gte(milkProductions.productionDate, ctx.fromDate),
          lte(milkProductions.productionDate, ctx.toDate),
        ),
      )
      .groupBy(milkProductions.productionDate)
      .orderBy(asc(milkProductions.productionDate))
      .limit(400);

    return pdfToBuffer((doc) => {
      this.pdfHeader(doc, ctx, "Milk Production");
      doc.fontSize(10).text(
        `Total: ${displayVolume(agg?.total ?? "0")} L across ${agg?.entries ?? 0} entries`,
      );
      doc.moveDown();
      let y = doc.y;
      doc.font("Helvetica-Bold").fontSize(9);
      doc.text("Date", 50, y);
      doc.text("Litres", 200, y);
      y += 14;
      doc.font("Helvetica").fontSize(9);
      for (const row of daily) {
        y = this.ensureSpace(doc, y, 14);
        doc.text(row.productionDate, 50, y);
        doc.text(displayVolume(row.litres), 200, y);
        y += 12;
      }
    });
  }

  private async pdfCattlePerformance(
    params: ReportExportParams,
    ctx: FarmContext,
  ): Promise<Buffer> {
    const analytics = await this.cattle.analytics({
      userId: params.userId,
      farmId: params.farmId,
      membershipId: params.membershipId,
      fromDate: ctx.fromDate,
      toDate: ctx.toDate,
    });

    return pdfToBuffer((doc) => {
      this.pdfHeader(doc, ctx, "Cattle Performance");
      doc
        .fontSize(10)
        .text(
          `Total produced: ${displayVolume(analytics.totalLitresProduced)} L`,
        );
      doc.text(`Litres sold: ${displayVolume(analytics.litresSold)}`);
      doc.text(`Unreconciled: ${displayVolume(analytics.unreconciledVolume)}`);
      doc.moveDown();
      doc.fontSize(11).text("Top producers", { underline: true });
      let y = doc.y;
      doc.font("Helvetica-Bold").fontSize(9);
      doc.text("Tag", 50, y);
      doc.text("Name", 120, y);
      doc.text("Litres", 280, y);
      y += 14;
      doc.font("Helvetica").fontSize(9);
      for (const a of analytics.highestProducers) {
        y = this.ensureSpace(doc, y, 14);
        doc.text(a.tag, 50, y);
        doc.text((a.name ?? "").slice(0, 24), 120, y);
        doc.text(displayVolume(a.totalLitres), 280, y);
        y += 12;
      }
    });
  }

  private async pdfCustomerStatement(
    params: ReportExportParams,
    ctx: FarmContext,
  ): Promise<Buffer> {
    if (!params.customerId) {
      throw badRequest("customerId is required for customer_statement PDF");
    }

    const stmt = await this.statements.buildCustomerStatement({
      userId: params.userId,
      farmId: params.farmId,
      membershipId: params.membershipId,
      customerId: params.customerId,
      fromDate: ctx.fromDate,
      toDate: ctx.toDate,
    });

    return pdfToBuffer((doc) => {
      doc.fontSize(16).text(stmt.farm.name, { align: "center" });
      doc.fontSize(12).text("Customer Statement", { align: "center" });
      doc.fontSize(10).text(stmt.customer.name, { align: "center" });
      doc.text(`${stmt.period.fromDate} — ${stmt.period.toDate}`, {
        align: "center",
      });
      doc.moveDown();
      doc
        .fontSize(10)
        .text(`Opening balance: Rs. ${displayMoney(stmt.openingBalance)}`);
      doc.text(`Closing balance: Rs. ${displayMoney(stmt.closingBalance)}`);
      doc.moveDown();

      let y = doc.y;
      const col = [50, 100, 280, 330, 380, 440];
      doc.font("Helvetica-Bold").fontSize(8);
      for (const [i, h] of [
        "Date",
        "Description",
        "L",
        "Rate",
        "Billed",
        "Paid",
      ].entries()) {
        doc.text(h, col[i]!, y, { width: 70, lineBreak: false });
      }
      y += 14;
      doc.font("Helvetica").fontSize(8);
      for (const line of stmt.lines) {
        y = this.ensureSpace(doc, y, 14);
        doc.text(line.date, col[0]!, y, { width: 45, lineBreak: false });
        doc.text(line.description.slice(0, 28), col[1]!, y, {
          width: 170,
          lineBreak: false,
        });
        doc.text(
          line.litres ? displayVolume(line.litres) : "",
          col[2]!,
          y,
          { width: 45, lineBreak: false },
        );
        doc.text(line.rate ? displayMoney(line.rate) : "", col[3]!, y, {
          width: 45,
          lineBreak: false,
        });
        doc.text(line.billed ? displayMoney(line.billed) : "", col[4]!, y, {
          width: 55,
          lineBreak: false,
        });
        doc.text(
          line.collected ? displayMoney(line.collected) : "",
          col[5]!,
          y,
          { width: 55, lineBreak: false },
        );
        y += 12;
      }
      y = this.ensureSpace(doc, y, 24);
      doc.font("Helvetica-Bold").fontSize(10);
      doc.text(
        `Totals — Billed: Rs. ${displayMoney(stmt.totalBilled)} | Collected: Rs. ${displayMoney(stmt.totalCollected)} | Litres: ${displayVolume(stmt.totalLitresSupplied)}`,
        50,
        y,
      );
    });
  }

  private async pdfInvoice(
    inv: Awaited<ReturnType<InvoiceService["getInvoice"]>>,
  ): Promise<Buffer> {
    return pdfToBuffer((doc) => {
      const farmName = inv.farm?.name ?? "Farm";
      doc.fontSize(18).text(farmName, { align: "center" });
      doc.fontSize(14).text("Tax Invoice", { align: "center" });
      doc.moveDown();
      doc.fontSize(10);
      doc.text(`Invoice #: ${inv.invoice.invoiceNumber}`);
      doc.text(`Issue date: ${inv.invoice.issueDate}`);
      doc.text(`Sale date: ${inv.invoice.saleDate}`);
      doc.moveDown();
      if (inv.customer) {
        doc.text(`Customer: ${inv.customer.name}`);
        if (inv.customer.phone) doc.text(`Phone: ${inv.customer.phone}`);
        if (inv.customer.address) doc.text(`Address: ${inv.customer.address}`);
      }
      doc.moveDown();
      doc.text(`Litres: ${displayVolume(inv.invoice.litres)}`);
      doc.text(`Rate: Rs. ${displayMoney(inv.invoice.rate)}`);
      doc
        .font("Helvetica-Bold")
        .text(`Total: Rs. ${displayMoney(inv.invoice.totalAmount)}`);
      doc.font("Helvetica");
      doc.text(`Paid: Rs. ${displayMoney(inv.invoice.paidAmount)}`);
      doc.text(`Balance: Rs. ${displayMoney(inv.invoice.remainingBalance)}`);
      doc.text(`Status: ${inv.invoice.paymentStatus}`);
      if (inv.invoice.notes) {
        doc.moveDown();
        doc.text(`Notes: ${inv.invoice.notes}`);
      }
      doc.moveDown();
      doc.fontSize(8).fillColor("#666").text(inv.note);
    });
  }
}
