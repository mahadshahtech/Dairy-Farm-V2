CREATE TYPE "public"."invitation_status" AS ENUM('PENDING', 'ACCEPTED', 'EXPIRED', 'CANCELLED', 'REVOKED');--> statement-breakpoint
CREATE TABLE "farm_invitations" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"invited_by_user_id" uuid NOT NULL,
	"invited_by_membership_id" uuid NOT NULL,
	"email" varchar(320),
	"phone" varchar(32),
	"role" "farm_role" NOT NULL,
	"permissions" jsonb NOT NULL,
	"token_hash" varchar(64) NOT NULL,
	"status" "invitation_status" DEFAULT 'PENDING' NOT NULL,
	"expires_at" timestamp with time zone NOT NULL,
	"accepted_at" timestamp with time zone,
	"accepted_by_user_id" uuid,
	"accepted_membership_id" uuid,
	"cancelled_at" timestamp with time zone,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL
);
--> statement-breakpoint
CREATE TABLE "farm_audit_events" (
	"id" uuid PRIMARY KEY NOT NULL,
	"farm_id" uuid NOT NULL,
	"actor_user_id" uuid,
	"actor_membership_id" uuid,
	"action" varchar(80) NOT NULL,
	"entity_type" varchar(64) NOT NULL,
	"entity_id" uuid,
	"before" jsonb,
	"after" jsonb,
	"operation_id" uuid,
	"request_id" text,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL
);
--> statement-breakpoint
ALTER TABLE "farm_invitations" ADD CONSTRAINT "farm_invitations_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_invitations" ADD CONSTRAINT "farm_invitations_invited_by_user_id_users_id_fk" FOREIGN KEY ("invited_by_user_id") REFERENCES "public"."users"("id") ON DELETE restrict ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_invitations" ADD CONSTRAINT "farm_invitations_invited_by_membership_id_farm_memberships_id_fk" FOREIGN KEY ("invited_by_membership_id") REFERENCES "public"."farm_memberships"("id") ON DELETE restrict ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_invitations" ADD CONSTRAINT "farm_invitations_accepted_by_user_id_users_id_fk" FOREIGN KEY ("accepted_by_user_id") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_invitations" ADD CONSTRAINT "farm_invitations_accepted_membership_id_farm_memberships_id_fk" FOREIGN KEY ("accepted_membership_id") REFERENCES "public"."farm_memberships"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_audit_events" ADD CONSTRAINT "farm_audit_events_farm_id_farms_id_fk" FOREIGN KEY ("farm_id") REFERENCES "public"."farms"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farm_audit_events" ADD CONSTRAINT "farm_audit_events_actor_user_id_users_id_fk" FOREIGN KEY ("actor_user_id") REFERENCES "public"."users"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
CREATE INDEX "farm_invitations_farm_idx" ON "farm_invitations" USING btree ("farm_id");--> statement-breakpoint
CREATE INDEX "farm_invitations_token_idx" ON "farm_invitations" USING btree ("token_hash");--> statement-breakpoint
CREATE INDEX "farm_invitations_farm_status_idx" ON "farm_invitations" USING btree ("farm_id","status");--> statement-breakpoint
CREATE UNIQUE INDEX "farm_invitations_pending_email_uidx" ON "farm_invitations" ("farm_id","email") WHERE "status" = 'PENDING' AND "email" IS NOT NULL;--> statement-breakpoint
CREATE UNIQUE INDEX "farm_invitations_pending_phone_uidx" ON "farm_invitations" ("farm_id","phone") WHERE "status" = 'PENDING' AND "phone" IS NOT NULL;--> statement-breakpoint
CREATE INDEX "farm_audit_events_farm_idx" ON "farm_audit_events" USING btree ("farm_id");--> statement-breakpoint
CREATE INDEX "farm_audit_events_farm_created_idx" ON "farm_audit_events" USING btree ("farm_id","created_at");--> statement-breakpoint
CREATE INDEX "farm_audit_events_entity_idx" ON "farm_audit_events" USING btree ("farm_id","entity_type","entity_id");
