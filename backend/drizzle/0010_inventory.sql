CREATE TABLE "inventory_categories" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"name" text NOT NULL,
	"slug" text,
	"sort_order" bigint DEFAULT 0 NOT NULL,
	"is_system_default" boolean DEFAULT false NOT NULL,
	"status" text DEFAULT 'ACTIVE' NOT NULL,
	"version" bigint DEFAULT 1 NOT NULL,
	"created_by" uuid,
	"updated_by" uuid,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	"deleted_at" timestamp with time zone
);
--> statement-breakpoint
CREATE TABLE "inventory_items" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"category_id" uuid NOT NULL,
	"name" text NOT NULL,
	"base_unit" text NOT NULL,
	"conversion_factors" jsonb DEFAULT '{}'::jsonb NOT NULL,
	"reorder_level" numeric(14, 6) DEFAULT '0' NOT NULL,
	"notes" text,
	"status" text DEFAULT 'ACTIVE' NOT NULL,
	"version" bigint DEFAULT 1 NOT NULL,
	"created_by" uuid,
	"updated_by" uuid,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	"deleted_at" timestamp with time zone
);
--> statement-breakpoint
CREATE TABLE "inventory_movements" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"item_id" uuid NOT NULL,
	"movement_type" text NOT NULL,
	"business_date" date NOT NULL,
	"entry_qty" numeric(14, 6) NOT NULL,
	"entry_unit" text NOT NULL,
	"qty_delta_base" numeric(14, 6) NOT NULL,
	"unit_cost" numeric(14, 2),
	"line_cost" numeric(14, 2),
	"supplier" text,
	"notes" text,
	"linked_expense_id" uuid,
	"operation_id" uuid NOT NULL,
	"version" bigint DEFAULT 1 NOT NULL,
	"created_by" uuid,
	"updated_by" uuid,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	"voided_at" timestamp with time zone,
	"deleted_at" timestamp with time zone
);
--> statement-breakpoint
ALTER TABLE "inventory_categories" ADD CONSTRAINT "inventory_categories_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;
--> statement-breakpoint
ALTER TABLE "inventory_categories" ADD CONSTRAINT "inventory_categories_created_by_users_id_fk" FOREIGN KEY ("created_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;
--> statement-breakpoint
ALTER TABLE "inventory_categories" ADD CONSTRAINT "inventory_categories_updated_by_users_id_fk" FOREIGN KEY ("updated_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;
--> statement-breakpoint
ALTER TABLE "inventory_items" ADD CONSTRAINT "inventory_items_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;
--> statement-breakpoint
ALTER TABLE "inventory_items" ADD CONSTRAINT "inventory_items_category_id_inventory_categories_id_fk" FOREIGN KEY ("category_id") REFERENCES "public"."inventory_categories"("id") ON DELETE restrict ON UPDATE no action;
--> statement-breakpoint
ALTER TABLE "inventory_items" ADD CONSTRAINT "inventory_items_created_by_users_id_fk" FOREIGN KEY ("created_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;
--> statement-breakpoint
ALTER TABLE "inventory_items" ADD CONSTRAINT "inventory_items_updated_by_users_id_fk" FOREIGN KEY ("updated_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;
--> statement-breakpoint
ALTER TABLE "inventory_movements" ADD CONSTRAINT "inventory_movements_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;
--> statement-breakpoint
ALTER TABLE "inventory_movements" ADD CONSTRAINT "inventory_movements_item_id_inventory_items_id_fk" FOREIGN KEY ("item_id") REFERENCES "public"."inventory_items"("id") ON DELETE restrict ON UPDATE no action;
--> statement-breakpoint
ALTER TABLE "inventory_movements" ADD CONSTRAINT "inventory_movements_linked_expense_id_expenses_id_fk" FOREIGN KEY ("linked_expense_id") REFERENCES "public"."expenses"("id") ON DELETE set null ON UPDATE no action;
--> statement-breakpoint
ALTER TABLE "inventory_movements" ADD CONSTRAINT "inventory_movements_created_by_users_id_fk" FOREIGN KEY ("created_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;
--> statement-breakpoint
ALTER TABLE "inventory_movements" ADD CONSTRAINT "inventory_movements_updated_by_users_id_fk" FOREIGN KEY ("updated_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;
--> statement-breakpoint
CREATE INDEX "inventory_categories_farm_idx" ON "inventory_categories" USING btree ("farm_id");
--> statement-breakpoint
CREATE INDEX "inventory_categories_farm_updated_idx" ON "inventory_categories" USING btree ("farm_id","updated_at");
--> statement-breakpoint
CREATE UNIQUE INDEX "inventory_categories_farm_name_uidx" ON "inventory_categories" USING btree ("farm_id","name");
--> statement-breakpoint
CREATE INDEX "inventory_items_farm_idx" ON "inventory_items" USING btree ("farm_id");
--> statement-breakpoint
CREATE INDEX "inventory_items_farm_category_idx" ON "inventory_items" USING btree ("farm_id","category_id");
--> statement-breakpoint
CREATE INDEX "inventory_items_farm_updated_idx" ON "inventory_items" USING btree ("farm_id","updated_at");
--> statement-breakpoint
CREATE UNIQUE INDEX "inventory_items_farm_name_uidx" ON "inventory_items" USING btree ("farm_id","name");
--> statement-breakpoint
CREATE INDEX "inventory_movements_farm_idx" ON "inventory_movements" USING btree ("farm_id");
--> statement-breakpoint
CREATE INDEX "inventory_movements_farm_item_idx" ON "inventory_movements" USING btree ("farm_id","item_id");
--> statement-breakpoint
CREATE INDEX "inventory_movements_farm_date_idx" ON "inventory_movements" USING btree ("farm_id","business_date");
--> statement-breakpoint
CREATE INDEX "inventory_movements_farm_updated_idx" ON "inventory_movements" USING btree ("farm_id","updated_at");
--> statement-breakpoint
CREATE UNIQUE INDEX "inventory_movements_farm_operation_uidx" ON "inventory_movements" USING btree ("farm_id","operation_id");
