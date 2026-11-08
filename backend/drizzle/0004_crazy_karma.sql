CREATE TYPE "public"."expense_category_status" AS ENUM('ACTIVE', 'INACTIVE');--> statement-breakpoint
CREATE TABLE "expense_categories" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"name" varchar(120) NOT NULL,
	"sort_order" integer DEFAULT 0 NOT NULL,
	"is_system_default" boolean DEFAULT false NOT NULL,
	"status" "expense_category_status" DEFAULT 'ACTIVE' NOT NULL,
	"version" bigint DEFAULT 1 NOT NULL,
	"created_by" uuid,
	"updated_by" uuid,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	"deleted_at" timestamp with time zone
);
--> statement-breakpoint
CREATE TABLE "expenses" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"category_id" uuid NOT NULL,
	"expense_date" date NOT NULL,
	"description" varchar(300) NOT NULL,
	"quantity" numeric(14, 3) NOT NULL,
	"unit" varchar(32) DEFAULT 'unit' NOT NULL,
	"rate" numeric(14, 2) NOT NULL,
	"amount" numeric(14, 2) NOT NULL,
	"notes" text,
	"receipt_object_key" varchar(512),
	"receipt_content_type" varchar(128),
	"version" bigint DEFAULT 1 NOT NULL,
	"created_by" uuid,
	"updated_by" uuid,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	"voided_at" timestamp with time zone,
	"deleted_at" timestamp with time zone
);
--> statement-breakpoint
ALTER TABLE "farm_memberships" ALTER COLUMN "permissions" SET DEFAULT '{"customersView":true,"customersEdit":false,"milkSalesView":true,"milkSalesEdit":true,"expensesView":true,"expensesEdit":true,"expenseCategoriesEdit":false,"cattleView":true,"cattleEdit":true,"productionEdit":true,"healthEdit":true,"breedingEdit":true,"feedEdit":true,"financeView":false,"reportsExport":false,"paymentsEdit":false,"settingsFarm":false,"teamManage":false}'::jsonb;--> statement-breakpoint
ALTER TABLE "expense_categories" ADD CONSTRAINT "expense_categories_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "expense_categories" ADD CONSTRAINT "expense_categories_created_by_users_id_fk" FOREIGN KEY ("created_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "expense_categories" ADD CONSTRAINT "expense_categories_updated_by_users_id_fk" FOREIGN KEY ("updated_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "expenses" ADD CONSTRAINT "expenses_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "expenses" ADD CONSTRAINT "expenses_category_id_expense_categories_id_fk" FOREIGN KEY ("category_id") REFERENCES "public"."expense_categories"("id") ON DELETE restrict ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "expenses" ADD CONSTRAINT "expenses_created_by_users_id_fk" FOREIGN KEY ("created_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "expenses" ADD CONSTRAINT "expenses_updated_by_users_id_fk" FOREIGN KEY ("updated_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
CREATE INDEX "expense_categories_farm_idx" ON "expense_categories" USING btree ("farm_id");--> statement-breakpoint
CREATE INDEX "expense_categories_farm_status_idx" ON "expense_categories" USING btree ("farm_id","status");--> statement-breakpoint
CREATE INDEX "expense_categories_farm_updated_idx" ON "expense_categories" USING btree ("farm_id","updated_at");--> statement-breakpoint
CREATE INDEX "expenses_farm_idx" ON "expenses" USING btree ("farm_id");--> statement-breakpoint
CREATE INDEX "expenses_farm_date_idx" ON "expenses" USING btree ("farm_id","expense_date");--> statement-breakpoint
CREATE INDEX "expenses_farm_category_idx" ON "expenses" USING btree ("farm_id","category_id");--> statement-breakpoint
CREATE INDEX "expenses_farm_updated_idx" ON "expenses" USING btree ("farm_id","updated_at");