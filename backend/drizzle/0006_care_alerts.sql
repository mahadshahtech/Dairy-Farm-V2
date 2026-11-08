CREATE TABLE "breeding_events" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"cattle_id" uuid NOT NULL,
	"event_type" text NOT NULL,
	"event_date" date NOT NULL,
	"method" text,
	"sire_or_semen_id" text,
	"result" text,
	"expected_calving_date" date,
	"pregnancy_check_due_date" date,
	"calf_tag" text,
	"calf_gender" text,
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
CREATE TABLE "farm_alert_preferences" (
	"farm_id" uuid PRIMARY KEY NOT NULL,
	"gestation_days" integer DEFAULT 280 NOT NULL,
	"pregnancy_check_days_after_breeding" integer DEFAULT 30 NOT NULL,
	"heat_cycle_days" integer DEFAULT 21 NOT NULL,
	"vaccination_lead_days" integer DEFAULT 7 NOT NULL,
	"follow_up_lead_days" integer DEFAULT 3 NOT NULL,
	"calving_lead_days" integer DEFAULT 14 NOT NULL,
	"production_drop_threshold" numeric(5, 2) DEFAULT '0.30' NOT NULL,
	"missing_production_lookback_days" integer DEFAULT 2 NOT NULL,
	"alerts_enabled" boolean DEFAULT true NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_by" uuid
);
--> statement-breakpoint
CREATE TABLE "farm_alert_states" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"alert_key" text NOT NULL,
	"status" text DEFAULT 'UNREAD' NOT NULL,
	"dismissed_at" timestamp with time zone,
	"read_at" timestamp with time zone,
	"version" bigint DEFAULT 1 NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL
);
--> statement-breakpoint
CREATE TABLE "feed_consumptions" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"feed_type_id" uuid NOT NULL,
	"cattle_id" uuid,
	"group_label" text,
	"consumed_on" date NOT NULL,
	"quantity" numeric(12, 3) NOT NULL,
	"estimated_cost" numeric(14, 2),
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
CREATE TABLE "feed_types" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"name" text NOT NULL,
	"category" text DEFAULT 'GENERAL' NOT NULL,
	"unit" text DEFAULT 'kg' NOT NULL,
	"unit_cost" numeric(14, 2),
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
CREATE TABLE "health_events" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"cattle_id" uuid NOT NULL,
	"event_type" text NOT NULL,
	"event_date" date NOT NULL,
	"title" text NOT NULL,
	"diagnosis" text,
	"medication" text,
	"dosage" text,
	"veterinarian" text,
	"notes" text,
	"treatment_cost" numeric(14, 2),
	"linked_expense_id" uuid,
	"follow_up_date" date,
	"next_due_date" date,
	"version" bigint DEFAULT 1 NOT NULL,
	"created_by" uuid,
	"updated_by" uuid,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	"voided_at" timestamp with time zone,
	"deleted_at" timestamp with time zone
);
--> statement-breakpoint
ALTER TABLE "breeding_events" ADD CONSTRAINT "breeding_events_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "breeding_events" ADD CONSTRAINT "breeding_events_cattle_id_cattle_id_fk" FOREIGN KEY ("cattle_id") REFERENCES "public"."cattle"("id") ON DELETE restrict ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "breeding_events" ADD CONSTRAINT "breeding_events_created_by_users_id_fk" FOREIGN KEY ("created_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "breeding_events" ADD CONSTRAINT "breeding_events_updated_by_users_id_fk" FOREIGN KEY ("updated_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_alert_preferences" ADD CONSTRAINT "farm_alert_preferences_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_alert_preferences" ADD CONSTRAINT "farm_alert_preferences_updated_by_users_id_fk" FOREIGN KEY ("updated_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_alert_states" ADD CONSTRAINT "farm_alert_states_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "feed_consumptions" ADD CONSTRAINT "feed_consumptions_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "feed_consumptions" ADD CONSTRAINT "feed_consumptions_feed_type_id_feed_types_id_fk" FOREIGN KEY ("feed_type_id") REFERENCES "public"."feed_types"("id") ON DELETE restrict ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "feed_consumptions" ADD CONSTRAINT "feed_consumptions_cattle_id_cattle_id_fk" FOREIGN KEY ("cattle_id") REFERENCES "public"."cattle"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "feed_consumptions" ADD CONSTRAINT "feed_consumptions_created_by_users_id_fk" FOREIGN KEY ("created_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "feed_consumptions" ADD CONSTRAINT "feed_consumptions_updated_by_users_id_fk" FOREIGN KEY ("updated_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "feed_types" ADD CONSTRAINT "feed_types_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "feed_types" ADD CONSTRAINT "feed_types_created_by_users_id_fk" FOREIGN KEY ("created_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "feed_types" ADD CONSTRAINT "feed_types_updated_by_users_id_fk" FOREIGN KEY ("updated_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "health_events" ADD CONSTRAINT "health_events_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "health_events" ADD CONSTRAINT "health_events_cattle_id_cattle_id_fk" FOREIGN KEY ("cattle_id") REFERENCES "public"."cattle"("id") ON DELETE restrict ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "health_events" ADD CONSTRAINT "health_events_linked_expense_id_expenses_id_fk" FOREIGN KEY ("linked_expense_id") REFERENCES "public"."expenses"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "health_events" ADD CONSTRAINT "health_events_created_by_users_id_fk" FOREIGN KEY ("created_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "health_events" ADD CONSTRAINT "health_events_updated_by_users_id_fk" FOREIGN KEY ("updated_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
CREATE INDEX "breeding_events_farm_idx" ON "breeding_events" USING btree ("farm_id");--> statement-breakpoint
CREATE INDEX "breeding_events_cattle_idx" ON "breeding_events" USING btree ("farm_id","cattle_id");--> statement-breakpoint
CREATE INDEX "breeding_events_farm_date_idx" ON "breeding_events" USING btree ("farm_id","event_date");--> statement-breakpoint
CREATE INDEX "breeding_events_expected_calving_idx" ON "breeding_events" USING btree ("farm_id","expected_calving_date");--> statement-breakpoint
CREATE INDEX "breeding_events_farm_updated_idx" ON "breeding_events" USING btree ("farm_id","updated_at");--> statement-breakpoint
CREATE UNIQUE INDEX "farm_alert_states_farm_key_uidx" ON "farm_alert_states" USING btree ("farm_id","alert_key");--> statement-breakpoint
CREATE INDEX "farm_alert_states_farm_idx" ON "farm_alert_states" USING btree ("farm_id");--> statement-breakpoint
CREATE INDEX "feed_consumptions_farm_idx" ON "feed_consumptions" USING btree ("farm_id");--> statement-breakpoint
CREATE INDEX "feed_consumptions_farm_date_idx" ON "feed_consumptions" USING btree ("farm_id","consumed_on");--> statement-breakpoint
CREATE INDEX "feed_consumptions_cattle_idx" ON "feed_consumptions" USING btree ("farm_id","cattle_id");--> statement-breakpoint
CREATE INDEX "feed_consumptions_farm_updated_idx" ON "feed_consumptions" USING btree ("farm_id","updated_at");--> statement-breakpoint
CREATE INDEX "feed_types_farm_idx" ON "feed_types" USING btree ("farm_id");--> statement-breakpoint
CREATE INDEX "feed_types_farm_updated_idx" ON "feed_types" USING btree ("farm_id","updated_at");--> statement-breakpoint
CREATE INDEX "health_events_farm_idx" ON "health_events" USING btree ("farm_id");--> statement-breakpoint
CREATE INDEX "health_events_cattle_idx" ON "health_events" USING btree ("farm_id","cattle_id");--> statement-breakpoint
CREATE INDEX "health_events_farm_date_idx" ON "health_events" USING btree ("farm_id","event_date");--> statement-breakpoint
CREATE INDEX "health_events_next_due_idx" ON "health_events" USING btree ("farm_id","next_due_date");--> statement-breakpoint
CREATE INDEX "health_events_farm_updated_idx" ON "health_events" USING btree ("farm_id","updated_at");