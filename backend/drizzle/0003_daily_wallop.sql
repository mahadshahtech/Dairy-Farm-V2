CREATE TYPE "public"."customer_status" AS ENUM('ACTIVE', 'INACTIVE');--> statement-breakpoint
CREATE TYPE "public"."milk_sale_type" AS ENUM('CASH', 'CREDIT');--> statement-breakpoint
CREATE TYPE "public"."payment_method" AS ENUM('CASH', 'BANK', 'OTHER');--> statement-breakpoint
CREATE TABLE "customers" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"name" varchar(200) NOT NULL,
	"phone" varchar(32),
	"address" text,
	"notes" text,
	"status" "customer_status" DEFAULT 'ACTIVE' NOT NULL,
	"default_milk_rate" numeric(12, 2),
	"version" bigint DEFAULT 1 NOT NULL,
	"created_by" uuid,
	"updated_by" uuid,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	"deleted_at" timestamp with time zone
);
--> statement-breakpoint
CREATE TABLE "milk_sales" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"customer_id" uuid NOT NULL,
	"sale_date" date NOT NULL,
	"litres" numeric(12, 3) NOT NULL,
	"rate" numeric(12, 2) NOT NULL,
	"amount" numeric(14, 2) NOT NULL,
	"sale_type" "milk_sale_type" NOT NULL,
	"notes" text,
	"version" bigint DEFAULT 1 NOT NULL,
	"created_by" uuid,
	"updated_by" uuid,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	"voided_at" timestamp with time zone,
	"deleted_at" timestamp with time zone
);
--> statement-breakpoint
CREATE TABLE "customer_payments" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"customer_id" uuid NOT NULL,
	"milk_sale_id" uuid,
	"paid_on" date NOT NULL,
	"amount" numeric(14, 2) NOT NULL,
	"method" "payment_method" DEFAULT 'CASH' NOT NULL,
	"notes" text,
	"version" bigint DEFAULT 1 NOT NULL,
	"created_by" uuid,
	"updated_by" uuid,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	"voided_at" timestamp with time zone,
	"deleted_at" timestamp with time zone
);
--> statement-breakpoint
ALTER TABLE "customers" ADD CONSTRAINT "customers_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "customers" ADD CONSTRAINT "customers_created_by_users_id_fk" FOREIGN KEY ("created_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "customers" ADD CONSTRAINT "customers_updated_by_users_id_fk" FOREIGN KEY ("updated_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "milk_sales" ADD CONSTRAINT "milk_sales_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "milk_sales" ADD CONSTRAINT "milk_sales_customer_id_customers_id_fk" FOREIGN KEY ("customer_id") REFERENCES "public"."customers"("id") ON DELETE restrict ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "milk_sales" ADD CONSTRAINT "milk_sales_created_by_users_id_fk" FOREIGN KEY ("created_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "milk_sales" ADD CONSTRAINT "milk_sales_updated_by_users_id_fk" FOREIGN KEY ("updated_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "customer_payments" ADD CONSTRAINT "customer_payments_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "customer_payments" ADD CONSTRAINT "customer_payments_customer_id_customers_id_fk" FOREIGN KEY ("customer_id") REFERENCES "public"."customers"("id") ON DELETE restrict ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "customer_payments" ADD CONSTRAINT "customer_payments_milk_sale_id_milk_sales_id_fk" FOREIGN KEY ("milk_sale_id") REFERENCES "public"."milk_sales"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "customer_payments" ADD CONSTRAINT "customer_payments_created_by_users_id_fk" FOREIGN KEY ("created_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "customer_payments" ADD CONSTRAINT "customer_payments_updated_by_users_id_fk" FOREIGN KEY ("updated_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
CREATE INDEX "customers_farm_idx" ON "customers" USING btree ("farm_id");--> statement-breakpoint
CREATE INDEX "customers_farm_status_idx" ON "customers" USING btree ("farm_id","status");--> statement-breakpoint
CREATE INDEX "customers_farm_name_idx" ON "customers" USING btree ("farm_id","name");--> statement-breakpoint
CREATE INDEX "customers_farm_updated_idx" ON "customers" USING btree ("farm_id","updated_at");--> statement-breakpoint
CREATE INDEX "milk_sales_farm_idx" ON "milk_sales" USING btree ("farm_id");--> statement-breakpoint
CREATE INDEX "milk_sales_farm_date_idx" ON "milk_sales" USING btree ("farm_id","sale_date");--> statement-breakpoint
CREATE INDEX "milk_sales_customer_idx" ON "milk_sales" USING btree ("farm_id","customer_id");--> statement-breakpoint
CREATE INDEX "milk_sales_farm_updated_idx" ON "milk_sales" USING btree ("farm_id","updated_at");--> statement-breakpoint
CREATE INDEX "customer_payments_farm_idx" ON "customer_payments" USING btree ("farm_id");--> statement-breakpoint
CREATE INDEX "customer_payments_customer_idx" ON "customer_payments" USING btree ("farm_id","customer_id");--> statement-breakpoint
CREATE INDEX "customer_payments_sale_idx" ON "customer_payments" USING btree ("milk_sale_id");--> statement-breakpoint
CREATE INDEX "customer_payments_farm_updated_idx" ON "customer_payments" USING btree ("farm_id","updated_at");