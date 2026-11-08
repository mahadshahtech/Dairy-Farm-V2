CREATE TABLE "sync_change_log" (
	"seq" bigserial PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"entity_type" varchar(64) NOT NULL,
	"entity_id" uuid NOT NULL,
	"operation" varchar(16) NOT NULL,
	"version" bigint NOT NULL,
	"payload" jsonb,
	"changed_at" timestamp with time zone DEFAULT now() NOT NULL
);
--> statement-breakpoint
CREATE TABLE "sync_operation_receipts" (
	"farm_id" uuid NOT NULL,
	"operation_id" uuid NOT NULL,
	"entity_type" varchar(64) NOT NULL,
	"entity_id" uuid NOT NULL,
	"result" jsonb NOT NULL,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	CONSTRAINT "sync_operation_receipts_farm_id_operation_id_pk" PRIMARY KEY("farm_id","operation_id")
);
--> statement-breakpoint
CREATE TABLE "sync_probes" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"title" varchar(200) NOT NULL,
	"body" text DEFAULT '' NOT NULL,
	"version" bigint DEFAULT 1 NOT NULL,
	"created_by" uuid,
	"updated_by" uuid,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	"deleted_at" timestamp with time zone
);
--> statement-breakpoint
ALTER TABLE "sync_change_log" ADD CONSTRAINT "sync_change_log_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "sync_operation_receipts" ADD CONSTRAINT "sync_operation_receipts_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "sync_probes" ADD CONSTRAINT "sync_probes_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "sync_probes" ADD CONSTRAINT "sync_probes_created_by_users_id_fk" FOREIGN KEY ("created_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "sync_probes" ADD CONSTRAINT "sync_probes_updated_by_users_id_fk" FOREIGN KEY ("updated_by") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
CREATE INDEX "sync_change_log_farm_seq_idx" ON "sync_change_log" USING btree ("farm_id","seq");--> statement-breakpoint
CREATE INDEX "sync_operation_receipts_farm_idx" ON "sync_operation_receipts" USING btree ("farm_id");--> statement-breakpoint
CREATE INDEX "sync_probes_farm_idx" ON "sync_probes" USING btree ("farm_id");--> statement-breakpoint
CREATE INDEX "sync_probes_farm_updated_idx" ON "sync_probes" USING btree ("farm_id","updated_at");