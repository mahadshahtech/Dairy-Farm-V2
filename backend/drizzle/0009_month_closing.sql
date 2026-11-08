CREATE TYPE "public"."financial_period_status" AS ENUM('OPEN', 'CLOSED');--> statement-breakpoint
CREATE TYPE "public"."month_closure_mode" AS ENUM('MANUAL', 'AUTOMATIC');--> statement-breakpoint
CREATE TYPE "public"."period_event_action" AS ENUM('CLOSE', 'REOPEN', 'AUTO_CLOSE_SKIPPED');--> statement-breakpoint
CREATE TABLE "farm_financial_periods" (
	"farm_id" uuid NOT NULL,
	"year_month" varchar(7) NOT NULL,
	"status" "financial_period_status" DEFAULT 'OPEN' NOT NULL,
	"current_snapshot_version" integer DEFAULT 0 NOT NULL,
	"closed_at" timestamp with time zone,
	"closed_by_user_id" uuid,
	"closed_by_membership_id" uuid,
	"last_reopened_at" timestamp with time zone,
	"last_reopened_by_user_id" uuid,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	CONSTRAINT "farm_financial_periods_pk" PRIMARY KEY("farm_id","year_month")
);
--> statement-breakpoint
CREATE TABLE "farm_month_snapshots" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"year_month" varchar(7) NOT NULL,
	"snapshot_version" integer NOT NULL,
	"closure_mode" "month_closure_mode" DEFAULT 'MANUAL' NOT NULL,
	"closed_at" timestamp with time zone NOT NULL,
	"closed_by_user_id" uuid NOT NULL,
	"closed_by_membership_id" uuid NOT NULL,
	"timezone" varchar(64) NOT NULL,
	"period_from" date NOT NULL,
	"period_to" date NOT NULL,
	"billed_revenue" numeric(14, 2) NOT NULL,
	"payments_collected" numeric(14, 2) NOT NULL,
	"operating_expenses" numeric(14, 2) NOT NULL,
	"operating_profit" numeric(14, 2) NOT NULL,
	"litres_sold" numeric(14, 3) NOT NULL,
	"litres_produced" numeric(14, 3) NOT NULL,
	"cost_per_litre_sold" numeric(14, 2),
	"cost_per_litre_produced" numeric(14, 2),
	"outstanding_receivables" numeric(14, 2) NOT NULL,
	"assumptions" jsonb NOT NULL,
	"record_counts" jsonb NOT NULL,
	"reconciliation" jsonb,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	CONSTRAINT "farm_month_snapshots_farm_ym_ver_uidx" UNIQUE("farm_id","year_month","snapshot_version")
);
--> statement-breakpoint
CREATE TABLE "farm_period_events" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"year_month" varchar(7) NOT NULL,
	"action" "period_event_action" NOT NULL,
	"actor_user_id" uuid,
	"actor_membership_id" uuid,
	"reason" text,
	"snapshot_version" integer,
	"override_acks" boolean DEFAULT false NOT NULL,
	"metadata" jsonb,
	"request_id" text,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL
);
--> statement-breakpoint
CREATE TABLE "farm_device_heartbeats" (
	"farm_id" uuid NOT NULL,
	"device_id" varchar(64) NOT NULL,
	"membership_id" uuid,
	"user_id" uuid,
	"label" varchar(120),
	"last_seen_at" timestamp with time zone NOT NULL,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	CONSTRAINT "farm_device_heartbeats_pk" PRIMARY KEY("farm_id","device_id")
);
--> statement-breakpoint
CREATE TABLE "farm_device_sync_acks" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"device_id" varchar(64) NOT NULL,
	"year_month" varchar(7) NOT NULL,
	"membership_id" uuid,
	"user_id" uuid,
	"pending_ops_count" integer DEFAULT 0 NOT NULL,
	"unresolved_conflicts" integer DEFAULT 0 NOT NULL,
	"acknowledged_at" timestamp with time zone NOT NULL,
	"label" varchar(120),
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	CONSTRAINT "farm_device_sync_acks_farm_dev_ym_uidx" UNIQUE("farm_id","device_id","year_month")
);
--> statement-breakpoint
CREATE TABLE "farm_month_close_settings" (
	"farm_id" uuid PRIMARY KEY NOT NULL,
	"auto_close_enabled" boolean DEFAULT false NOT NULL,
	"grace_days" integer DEFAULT 3 NOT NULL,
	"require_device_acks" boolean DEFAULT true NOT NULL,
	"device_staleness_hours" integer DEFAULT 336 NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_by_user_id" uuid
);
--> statement-breakpoint
ALTER TABLE "farm_financial_periods" ADD CONSTRAINT "farm_financial_periods_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_financial_periods" ADD CONSTRAINT "farm_financial_periods_closed_by_user_id_users_id_fk" FOREIGN KEY ("closed_by_user_id") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_financial_periods" ADD CONSTRAINT "farm_financial_periods_closed_by_membership_id_farm_memberships_id_fk" FOREIGN KEY ("closed_by_membership_id") REFERENCES "public"."farm_memberships"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_financial_periods" ADD CONSTRAINT "farm_financial_periods_last_reopened_by_user_id_users_id_fk" FOREIGN KEY ("last_reopened_by_user_id") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_month_snapshots" ADD CONSTRAINT "farm_month_snapshots_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_month_snapshots" ADD CONSTRAINT "farm_month_snapshots_closed_by_user_id_users_id_fk" FOREIGN KEY ("closed_by_user_id") REFERENCES "public"."users"("id") ON DELETE restrict ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_month_snapshots" ADD CONSTRAINT "farm_month_snapshots_closed_by_membership_id_farm_memberships_id_fk" FOREIGN KEY ("closed_by_membership_id") REFERENCES "public"."farm_memberships"("id") ON DELETE restrict ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_period_events" ADD CONSTRAINT "farm_period_events_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_period_events" ADD CONSTRAINT "farm_period_events_actor_user_id_users_id_fk" FOREIGN KEY ("actor_user_id") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_period_events" ADD CONSTRAINT "farm_period_events_actor_membership_id_farm_memberships_id_fk" FOREIGN KEY ("actor_membership_id") REFERENCES "public"."farm_memberships"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_device_heartbeats" ADD CONSTRAINT "farm_device_heartbeats_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_device_heartbeats" ADD CONSTRAINT "farm_device_heartbeats_membership_id_farm_memberships_id_fk" FOREIGN KEY ("membership_id") REFERENCES "public"."farm_memberships"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_device_heartbeats" ADD CONSTRAINT "farm_device_heartbeats_user_id_users_id_fk" FOREIGN KEY ("user_id") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_device_sync_acks" ADD CONSTRAINT "farm_device_sync_acks_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_device_sync_acks" ADD CONSTRAINT "farm_device_sync_acks_membership_id_farm_memberships_id_fk" FOREIGN KEY ("membership_id") REFERENCES "public"."farm_memberships"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_device_sync_acks" ADD CONSTRAINT "farm_device_sync_acks_user_id_users_id_fk" FOREIGN KEY ("user_id") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_month_close_settings" ADD CONSTRAINT "farm_month_close_settings_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_month_close_settings" ADD CONSTRAINT "farm_month_close_settings_updated_by_user_id_users_id_fk" FOREIGN KEY ("updated_by_user_id") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
CREATE INDEX "farm_month_snapshots_farm_ym_idx" ON "farm_month_snapshots" USING btree ("farm_id","year_month");--> statement-breakpoint
CREATE INDEX "farm_period_events_farm_ym_idx" ON "farm_period_events" USING btree ("farm_id","year_month","created_at");--> statement-breakpoint
CREATE INDEX "farm_device_sync_acks_farm_ym_idx" ON "farm_device_sync_acks" USING btree ("farm_id","year_month");
