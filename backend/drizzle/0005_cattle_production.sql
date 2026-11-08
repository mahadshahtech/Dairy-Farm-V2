CREATE TYPE "public"."cattle_gender" AS ENUM('FEMALE', 'MALE', 'UNKNOWN');--> statement-breakpoint
CREATE TYPE "public"."cattle_status" AS ENUM('ACTIVE', 'DRY', 'SOLD', 'DECEASED', 'ARCHIVED');--> statement-breakpoint
CREATE TYPE "public"."milk_production_session" AS ENUM('MORNING', 'AFTERNOON', 'EVENING');--> statement-breakpoint
CREATE TABLE "cattle" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"tag" text NOT NULL,
	"name" text,
	"animal_type" text DEFAULT 'COW' NOT NULL,
	"breed" text,
	"date_of_birth" date,
	"estimated_age_years" numeric(5, 1),
	"acquisition_date" date,
	"acquisition_cost" numeric(14, 2),
	"gender" "cattle_gender" DEFAULT 'FEMALE' NOT NULL,
	"lactation_status" text,
	"production_status" text,
	"weight_kg" numeric(8, 2),
	"notes" text,
	"identification_details" text,
	"status" "cattle_status" DEFAULT 'ACTIVE' NOT NULL,
	"photo_object_key" text,
	"photo_content_type" text,
	"version" bigint DEFAULT 1 NOT NULL,
	"created_by" uuid,
	"updated_by" uuid,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	"archived_at" timestamp with time zone,
	"deleted_at" timestamp with time zone
);
--> statement-breakpoint
CREATE TABLE "milk_productions" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"cattle_id" uuid NOT NULL,
	"production_date" date NOT NULL,
	"session" "milk_production_session" NOT NULL,
	"litres" numeric(12, 3) NOT NULL,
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
ALTER TABLE "cattle" ADD CONSTRAINT "cattle_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "cattle" ADD CONSTRAINT "cattle_created_by_users_id_fk" FOREIGN KEY ("created_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "cattle" ADD CONSTRAINT "cattle_updated_by_users_id_fk" FOREIGN KEY ("updated_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "milk_productions" ADD CONSTRAINT "milk_productions_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "milk_productions" ADD CONSTRAINT "milk_productions_cattle_id_cattle_id_fk" FOREIGN KEY ("cattle_id") REFERENCES "public"."cattle"("id") ON DELETE restrict ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "milk_productions" ADD CONSTRAINT "milk_productions_created_by_users_id_fk" FOREIGN KEY ("created_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "milk_productions" ADD CONSTRAINT "milk_productions_updated_by_users_id_fk" FOREIGN KEY ("updated_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
CREATE INDEX "cattle_farm_idx" ON "cattle" USING btree ("farm_id");--> statement-breakpoint
CREATE INDEX "cattle_farm_status_idx" ON "cattle" USING btree ("farm_id","status");--> statement-breakpoint
CREATE INDEX "cattle_farm_tag_idx" ON "cattle" USING btree ("farm_id","tag");--> statement-breakpoint
CREATE INDEX "cattle_farm_updated_idx" ON "cattle" USING btree ("farm_id","updated_at");--> statement-breakpoint
CREATE UNIQUE INDEX "cattle_farm_tag_active_uidx" ON "cattle" USING btree ("farm_id","tag") WHERE "cattle"."deleted_at" is null and "cattle"."status" in ('ACTIVE', 'DRY');--> statement-breakpoint
CREATE INDEX "milk_productions_farm_idx" ON "milk_productions" USING btree ("farm_id");--> statement-breakpoint
CREATE INDEX "milk_productions_farm_date_idx" ON "milk_productions" USING btree ("farm_id","production_date");--> statement-breakpoint
CREATE INDEX "milk_productions_cattle_idx" ON "milk_productions" USING btree ("farm_id","cattle_id");--> statement-breakpoint
CREATE INDEX "milk_productions_farm_updated_idx" ON "milk_productions" USING btree ("farm_id","updated_at");--> statement-breakpoint
CREATE UNIQUE INDEX "milk_productions_unique_session_uidx" ON "milk_productions" USING btree ("farm_id","cattle_id","production_date","session") WHERE "milk_productions"."voided_at" is null and "milk_productions"."deleted_at" is null;