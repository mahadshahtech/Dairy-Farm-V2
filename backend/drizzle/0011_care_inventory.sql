CREATE TABLE "care_activities" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"activity_type" text NOT NULL,
	"business_date" date NOT NULL,
	"business_at" timestamp with time zone,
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
CREATE TABLE "care_activity_lines" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"activity_id" uuid NOT NULL,
	"cattle_id" uuid NOT NULL,
	"item_id" uuid NOT NULL,
	"entry_qty" numeric(14, 6) NOT NULL,
	"entry_unit" text NOT NULL,
	"qty_base" numeric(14, 6) NOT NULL,
	"dosage_note" text,
	"sort_order" integer DEFAULT 0 NOT NULL,
	"version" bigint DEFAULT 1 NOT NULL,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	"voided_at" timestamp with time zone,
	"deleted_at" timestamp with time zone
);
--> statement-breakpoint
ALTER TABLE "inventory_movements" ADD COLUMN "activity_id" uuid;
--> statement-breakpoint
ALTER TABLE "inventory_movements" ADD COLUMN "activity_line_id" uuid;
--> statement-breakpoint
ALTER TABLE "care_activities" ADD CONSTRAINT "care_activities_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;
--> statement-breakpoint
ALTER TABLE "care_activities" ADD CONSTRAINT "care_activities_created_by_users_id_fk" FOREIGN KEY ("created_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;
--> statement-breakpoint
ALTER TABLE "care_activities" ADD CONSTRAINT "care_activities_updated_by_users_id_fk" FOREIGN KEY ("updated_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;
--> statement-breakpoint
ALTER TABLE "care_activity_lines" ADD CONSTRAINT "care_activity_lines_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;
--> statement-breakpoint
ALTER TABLE "care_activity_lines" ADD CONSTRAINT "care_activity_lines_activity_id_care_activities_id_fk" FOREIGN KEY ("activity_id") REFERENCES "public"."care_activities"("id") ON DELETE cascade ON UPDATE no action;
--> statement-breakpoint
ALTER TABLE "care_activity_lines" ADD CONSTRAINT "care_activity_lines_cattle_id_cattle_id_fk" FOREIGN KEY ("cattle_id") REFERENCES "public"."cattle"("id") ON DELETE restrict ON UPDATE no action;
--> statement-breakpoint
ALTER TABLE "care_activity_lines" ADD CONSTRAINT "care_activity_lines_item_id_inventory_items_id_fk" FOREIGN KEY ("item_id") REFERENCES "public"."inventory_items"("id") ON DELETE restrict ON UPDATE no action;
--> statement-breakpoint
CREATE INDEX "care_activities_farm_idx" ON "care_activities" USING btree ("farm_id");
--> statement-breakpoint
CREATE INDEX "care_activities_farm_date_idx" ON "care_activities" USING btree ("farm_id","business_date");
--> statement-breakpoint
CREATE INDEX "care_activities_farm_updated_idx" ON "care_activities" USING btree ("farm_id","updated_at");
--> statement-breakpoint
CREATE INDEX "care_activity_lines_farm_idx" ON "care_activity_lines" USING btree ("farm_id");
--> statement-breakpoint
CREATE INDEX "care_activity_lines_activity_idx" ON "care_activity_lines" USING btree ("activity_id");
--> statement-breakpoint
CREATE INDEX "care_activity_lines_cattle_idx" ON "care_activity_lines" USING btree ("farm_id","cattle_id");
--> statement-breakpoint
CREATE UNIQUE INDEX "care_activity_lines_activity_line_uidx" ON "care_activity_lines" USING btree ("activity_id","id");
--> statement-breakpoint
CREATE INDEX "inventory_movements_activity_idx" ON "inventory_movements" USING btree ("farm_id","activity_id");
