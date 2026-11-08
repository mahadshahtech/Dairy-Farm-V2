import type { FastifyInstance, FastifyReply } from "fastify";
import { z } from "zod";
import type { Database } from "../db/client.js";
import { InvoiceService } from "../services/invoice-service.js";
import {
  PDF_REPORT_TYPES,
  ReportExportService,
  XLSX_REPORT_TYPES,
} from "../services/report-export-service.js";
import { StatementService } from "../services/statement-service.js";

const dateYmd = z.string().regex(/^\d{4}-\d{2}-\d{2}$/);
const yearMonth = z.string().regex(/^\d{4}-\d{2}$/);

const exportBaseQuery = z.object({
  fromDate: dateYmd.optional(),
  toDate: dateYmd.optional(),
  yearMonth: yearMonth.optional(),
  customerId: z.string().uuid().optional(),
  invoiceId: z.string().uuid().optional(),
});

function sendAttachment(
  reply: FastifyReply,
  result: { filename: string; contentType: string; buffer: Buffer },
) {
  return reply
    .header("Content-Type", result.contentType)
    .header(
      "Content-Disposition",
      `attachment; filename="${result.filename.replace(/"/g, "")}"`,
    )
    .header("Cache-Control", "private, no-store")
    .send(result.buffer);
}

export async function registerReportsRoutes(
  app: FastifyInstance,
  db: Database,
) {
  const exportService = new ReportExportService(db);
  const statementService = new StatementService(db);
  const invoiceService = new InvoiceService(db);

  app.get(
    "/v1/reports/types",
    { preHandler: [app.authenticate] },
    async (_request, reply) => {
      return reply.send({
        xlsx: [...XLSX_REPORT_TYPES],
        pdf: [...PDF_REPORT_TYPES],
      });
    },
  );

  app.get(
    "/v1/reports/statement",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          customerId: z.string().uuid(),
          fromDate: dateYmd.optional(),
          toDate: dateYmd.optional(),
          yearMonth: yearMonth.optional(),
        })
        .parse(request.query);

      const result = await statementService.buildCustomerStatement({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        customerId: query.customerId,
        fromDate: query.fromDate,
        toDate: query.toDate,
        yearMonth: query.yearMonth,
      });
      return reply.send(result);
    },
  );

  app.post(
    "/v1/reports/invoices",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const body = z
        .object({ milkSaleId: z.string().uuid() })
        .parse(request.body);

      const result = await invoiceService.createOrGetForSale({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        milkSaleId: body.milkSaleId,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/reports/invoices/:id",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z.object({ id: z.string().uuid() }).parse(request.params);
      const result = await invoiceService.getInvoice({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        invoiceId: params.id,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/reports/invoices/:id/pdf",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z.object({ id: z.string().uuid() }).parse(request.params);
      const result = await exportService.exportPdf({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        reportType: "invoice",
        invoiceId: params.id,
      });
      return sendAttachment(reply, result);
    },
  );

  app.get(
    "/v1/reports/export.xlsx",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = exportBaseQuery
        .extend({
          reportType: z.enum(XLSX_REPORT_TYPES),
        })
        .parse(request.query);

      const result = await exportService.exportWorkbook({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        reportType: query.reportType,
        fromDate: query.fromDate,
        toDate: query.toDate,
        yearMonth: query.yearMonth,
        customerId: query.customerId,
      });
      return sendAttachment(reply, result);
    },
  );

  app.get(
    "/v1/reports/export.pdf",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = exportBaseQuery
        .extend({
          reportType: z.enum(PDF_REPORT_TYPES),
        })
        .parse(request.query);

      const result = await exportService.exportPdf({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        reportType: query.reportType,
        fromDate: query.fromDate,
        toDate: query.toDate,
        yearMonth: query.yearMonth,
        customerId: query.customerId,
        invoiceId: query.invoiceId,
      });
      return sendAttachment(reply, result);
    },
  );
}
