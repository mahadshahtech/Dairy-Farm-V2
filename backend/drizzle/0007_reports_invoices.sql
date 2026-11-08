CREATE TABLE "farm_invoice_sequences" (
	"farm_id" uuid NOT NULL,
	"year_month" varchar(7) NOT NULL,
	"next_seq" bigint DEFAULT 1 NOT NULL
);
--> statement-breakpoint
CREATE TABLE "sales_invoices" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"milk_sale_id" uuid NOT NULL,
	"customer_id" uuid NOT NULL,
	"invoice_number" varchar(32) NOT NULL,
	"issue_date" date NOT NULL,
	"sale_date" date NOT NULL,
	"litres" numeric(12, 3) NOT NULL,
	"rate" numeric(12, 2) NOT NULL,
	"total_amount" numeric(14, 2) NOT NULL,
	"paid_amount" numeric(14, 2) DEFAULT '0.00' NOT NULL,
	"remaining_balance" numeric(14, 2) NOT NULL,
	"payment_status" text DEFAULT 'UNPAID' NOT NULL,
	"notes" text,
	"version" bigint DEFAULT 1 NOT NULL,
	"created_by" uuid,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	"voided_at" timestamp with time zone
);
--> statement-breakpoint
ALTER TABLE "farm_invoice_sequences" ADD CONSTRAINT "farm_invoice_sequences_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "sales_invoices" ADD CONSTRAINT "sales_invoices_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "sales_invoices" ADD CONSTRAINT "sales_invoices_milk_sale_id_milk_sales_id_fk" FOREIGN KEY ("milk_sale_id") REFERENCES "public"."milk_sales"("id") ON DELETE restrict ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "sales_invoices" ADD CONSTRAINT "sales_invoices_customer_id_customers_id_fk" FOREIGN KEY ("customer_id") REFERENCES "public"."customers"("id") ON DELETE restrict ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "sales_invoices" ADD CONSTRAINT "sales_invoices_created_by_users_id_fk" FOREIGN KEY ("created_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
CREATE UNIQUE INDEX "farm_invoice_sequences_farm_ym_uidx" ON "farm_invoice_sequences" USING btree ("farm_id","year_month");--> statement-breakpoint
CREATE UNIQUE INDEX "sales_invoices_farm_number_uidx" ON "sales_invoices" USING btree ("farm_id","invoice_number");--> statement-breakpoint
CREATE UNIQUE INDEX "sales_invoices_farm_sale_uidx" ON "sales_invoices" USING btree ("farm_id","milk_sale_id");--> statement-breakpoint
CREATE INDEX "sales_invoices_farm_idx" ON "sales_invoices" USING btree ("farm_id");--> statement-breakpoint
CREATE INDEX "sales_invoices_customer_idx" ON "sales_invoices" USING btree ("farm_id","customer_id");
