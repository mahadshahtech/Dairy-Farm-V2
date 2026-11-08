import { and, desc, eq, isNull, ne, or, sql } from "drizzle-orm";
import type { AppEnv } from "../config/env.js";
import type { Database } from "../db/client.js";
import {
  farmInvitations,
  farmMemberships,
  farms,
  refreshTokens,
  users,
  type MembershipPermissions,
} from "../db/schema/index.js";
import {
  defaultEmployeePermissions,
  defaultManagerPermissions,
} from "../db/schema/memberships.js";
import { generateOpaqueToken, hashOpaqueToken } from "../lib/crypto-tokens.js";
import { badRequest, conflict, forbidden, notFound } from "../lib/http-error.js";
import {
  assertPasswordStrength,
  hashPassword,
} from "../lib/password.js";
import {
  normalizeEmail,
  normalizePhone,
} from "../lib/phone.js";
import { AuditService } from "./audit-service.js";
import {
  createEmailProvider,
  type EmailProvider,
} from "./email-service.js";
import { requireActiveMembership } from "./membership-guard.js";
import {
  assertCanAdministerTarget,
  assertCanManageTeam,
} from "./permissions.js";

const INVITE_TTL_MS = 7 * 24 * 60 * 60 * 1000;

function permissionsForRole(
  role: "MANAGER" | "EMPLOYEE",
  override?: Partial<MembershipPermissions>,
): MembershipPermissions {
  const base =
    role === "MANAGER"
      ? defaultManagerPermissions()
      : defaultEmployeePermissions();
  return { ...base, ...override, ...(role === "EMPLOYEE"
    ? { teamManage: false, settingsFarm: false }
    : {}) };
}

function clampPermissionsForActor(
  actorRole: "OWNER" | "MANAGER" | "EMPLOYEE",
  role: "MANAGER" | "EMPLOYEE",
  permissions: MembershipPermissions,
): MembershipPermissions {
  const next = { ...permissions };
  if (actorRole !== "OWNER") {
    next.teamManage = false;
    next.settingsFarm = false;
    if (role === "MANAGER") {
      throw forbidden("Managers cannot invite or promote managers");
    }
  }
  if (role === "EMPLOYEE") {
    next.teamManage = false;
    next.settingsFarm = false;
  }
  return next;
}

export class TeamService {
  private readonly audit: AuditService;
  private readonly email: EmailProvider;

  constructor(
    private readonly db: Database,
    private readonly env: AppEnv,
    emailProvider?: EmailProvider,
  ) {
    this.audit = new AuditService(db);
    this.email = emailProvider ?? createEmailProvider(env);
  }

  async listMembers(params: {
    userId: string;
    farmId: string;
    membershipId: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanManageTeam(membership);

    const rows = await this.db
      .select({
        membership: farmMemberships,
        user: users,
      })
      .from(farmMemberships)
      .innerJoin(users, eq(users.id, farmMemberships.userId))
      .where(eq(farmMemberships.farmId, membership.farmId))
      .orderBy(desc(farmMemberships.createdAt));

    return {
      members: rows.map((r) => this.serializeMember(r.membership, r.user)),
    };
  }

  async getMember(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    targetMembershipId: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanManageTeam(membership);

    const [row] = await this.db
      .select({ membership: farmMemberships, user: users })
      .from(farmMemberships)
      .innerJoin(users, eq(users.id, farmMemberships.userId))
      .where(
        and(
          eq(farmMemberships.id, params.targetMembershipId),
          eq(farmMemberships.farmId, membership.farmId),
        ),
      )
      .limit(1);
    if (!row) throw notFound("Member not found");
    assertCanAdministerTarget(membership, row.membership.role);
    return { member: this.serializeMember(row.membership, row.user) };
  }

  async invite(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    email?: string;
    phone?: string;
    role: "MANAGER" | "EMPLOYEE";
    permissions?: Partial<MembershipPermissions>;
    requestId?: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanAdministerTarget(membership, params.role);

    const email = params.email ? normalizeEmail(params.email) : null;
    const phone = params.phone ? normalizePhone(params.phone) : null;
    if (!email && !phone) {
      throw badRequest("Provide email or phone for the invitation");
    }

    const permissions = clampPermissionsForActor(
      membership.role,
      params.role,
      permissionsForRole(params.role, params.permissions),
    );

    // Expire stale pending invites for same contact
    await this.expireStale(membership.farmId);

    if (email) {
      const [dup] = await this.db
        .select()
        .from(farmInvitations)
        .where(
          and(
            eq(farmInvitations.farmId, membership.farmId),
            eq(farmInvitations.email, email),
            eq(farmInvitations.status, "PENDING"),
          ),
        )
        .limit(1);
      if (dup) throw conflict("A pending invitation already exists for this email");
    }
    if (phone) {
      const [dup] = await this.db
        .select()
        .from(farmInvitations)
        .where(
          and(
            eq(farmInvitations.farmId, membership.farmId),
            eq(farmInvitations.phone, phone),
            eq(farmInvitations.status, "PENDING"),
          ),
        )
        .limit(1);
      if (dup) throw conflict("A pending invitation already exists for this phone");
    }

    // Block invite if already an active member
    const existingUser = await this.findUserByContact(email, phone);
    if (existingUser) {
      const [existingMem] = await this.db
        .select()
        .from(farmMemberships)
        .where(
          and(
            eq(farmMemberships.farmId, membership.farmId),
            eq(farmMemberships.userId, existingUser.id),
          ),
        )
        .limit(1);
      if (existingMem && existingMem.status === "ACTIVE") {
        throw conflict("User is already an active member of this farm");
      }
    }

    const rawToken = generateOpaqueToken(32);
    const id = crypto.randomUUID();
    const expiresAt = new Date(Date.now() + INVITE_TTL_MS);
    await this.db.insert(farmInvitations).values({
      id,
      farmId: membership.farmId,
      invitedByUserId: membership.userId,
      invitedByMembershipId: membership.id,
      email,
      phone,
      role: params.role,
      permissions,
      tokenHash: hashOpaqueToken(rawToken),
      status: "PENDING",
      expiresAt,
    });

    await this.audit.append({
      farmId: membership.farmId,
      actorUserId: membership.userId,
      actorMembershipId: membership.id,
      action: "invitation.created",
      entityType: "farm_invitation",
      entityId: id,
      after: { email, phone, role: params.role, expiresAt: expiresAt.toISOString() },
      requestId: params.requestId,
    });

    const [farm] = await this.db
      .select({ name: farms.name })
      .from(farms)
      .where(eq(farms.id, membership.farmId))
      .limit(1);

    const webLink = `https://app.dairyfarm.local/invite/accept?token=${rawToken}`;
    const appLink = `dairyfarm://invite/accept?token=${rawToken}`;
    let delivery: { channel: string; note: string } = {
      channel: "none",
      note: "No production email/SMS provider is configured. Share the invitation link out-of-band.",
    };
    if (email) {
      const sent = await this.email.send({
        to: email,
        purpose: "farm_invitation",
        subject: `Invitation to join ${farm?.name ?? "a dairy farm"}`,
        text: [
          `You have been invited to join ${farm?.name ?? "a dairy farm"} as ${params.role}.`,
          "",
          `Invitation token: ${rawToken}`,
          `App link: ${appLink}`,
          `Web link: ${webLink}`,
          "",
          `Expires: ${expiresAt.toISOString()}`,
        ].join("\n"),
      });
      delivery = { channel: sent.channel, note: sent.note };
    }

    // Only when explicitly enabled — never infer from NODE_ENV (remote demo runs as development).
    const expose = this.env.DEV_EXPOSE_RESET_TOKEN === true;

    return {
      invitation: {
        id,
        email,
        phone,
        role: params.role,
        status: "PENDING",
        expiresAt: expiresAt.toISOString(),
        farmName: farm?.name ?? null,
      },
      delivery,
      ...(expose
        ? {
            invitationToken: rawToken,
            invitationLink: appLink,
            invitationWebLink: webLink,
          }
        : {}),
    };
  }

  async listInvitations(params: {
    userId: string;
    farmId: string;
    membershipId: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanManageTeam(membership);
    await this.expireStale(membership.farmId);

    const rows = await this.db
      .select()
      .from(farmInvitations)
      .where(eq(farmInvitations.farmId, membership.farmId))
      .orderBy(desc(farmInvitations.createdAt))
      .limit(100);

    return {
      invitations: rows.map((r) => ({
        id: r.id,
        email: r.email,
        phone: r.phone,
        role: r.role,
        status: r.status,
        expiresAt: r.expiresAt.toISOString(),
        createdAt: r.createdAt.toISOString(),
        acceptedAt: r.acceptedAt?.toISOString() ?? null,
      })),
    };
  }

  async cancelInvitation(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    invitationId: string;
    requestId?: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanManageTeam(membership);
    const [inv] = await this.db
      .select()
      .from(farmInvitations)
      .where(
        and(
          eq(farmInvitations.id, params.invitationId),
          eq(farmInvitations.farmId, membership.farmId),
        ),
      )
      .limit(1);
    if (!inv) throw notFound("Invitation not found");
    if (inv.status !== "PENDING") {
      throw badRequest("Only pending invitations can be cancelled");
    }
    assertCanAdministerTarget(membership, inv.role);

    await this.db
      .update(farmInvitations)
      .set({
        status: "CANCELLED",
        cancelledAt: new Date(),
        updatedAt: new Date(),
      })
      .where(eq(farmInvitations.id, inv.id));

    await this.audit.append({
      farmId: membership.farmId,
      actorUserId: membership.userId,
      actorMembershipId: membership.id,
      action: "invitation.cancelled",
      entityType: "farm_invitation",
      entityId: inv.id,
      requestId: params.requestId,
    });

    return { ok: true };
  }

  async resendInvitation(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    invitationId: string;
    requestId?: string;
  }) {
    const membership = await requireActiveMembership(this.db, params);
    assertCanManageTeam(membership);
    const [inv] = await this.db
      .select()
      .from(farmInvitations)
      .where(
        and(
          eq(farmInvitations.id, params.invitationId),
          eq(farmInvitations.farmId, membership.farmId),
        ),
      )
      .limit(1);
    if (!inv) throw notFound("Invitation not found");
    if (inv.status !== "PENDING" && inv.status !== "EXPIRED") {
      throw badRequest("Invitation cannot be resent");
    }
    assertCanAdministerTarget(membership, inv.role);

    const rawToken = generateOpaqueToken(32);
    const expiresAt = new Date(Date.now() + INVITE_TTL_MS);
    await this.db
      .update(farmInvitations)
      .set({
        tokenHash: hashOpaqueToken(rawToken),
        status: "PENDING",
        expiresAt,
        cancelledAt: null,
        updatedAt: new Date(),
      })
      .where(eq(farmInvitations.id, inv.id));

    await this.audit.append({
      farmId: membership.farmId,
      actorUserId: membership.userId,
      actorMembershipId: membership.id,
      action: "invitation.resent",
      entityType: "farm_invitation",
      entityId: inv.id,
      requestId: params.requestId,
    });

    const appLink = `dairyfarm://invite/accept?token=${rawToken}`;
    let delivery: { channel: string; note: string } = {
      channel: "none",
      note: "No production email/SMS provider is configured.",
    };
    if (inv.email) {
      const sent = await this.email.send({
        to: inv.email,
        purpose: "farm_invitation",
        subject: "DairyFarm invitation (resent)",
        text: [
          "Your farm invitation was resent.",
          "",
          `Invitation token: ${rawToken}`,
          `App link: ${appLink}`,
          `Expires: ${expiresAt.toISOString()}`,
        ].join("\n"),
      });
      delivery = { channel: sent.channel, note: sent.note };
    }

    const expose = this.env.DEV_EXPOSE_RESET_TOKEN === true;

    return {
      invitation: {
        id: inv.id,
        status: "PENDING",
        expiresAt: expiresAt.toISOString(),
      },
      delivery,
      ...(expose
        ? {
            invitationToken: rawToken,
            invitationLink: appLink,
          }
        : {}),
    };
  }

  /**
   * Accept invitation — creates membership only after success.
   * Supports existing users (must match email/phone) and new account registration.
   */
  async acceptInvitation(params: {
    token: string;
    fullName?: string;
    password?: string;
    userId?: string;
    requestId?: string;
  }) {
    const tokenHash = hashOpaqueToken(params.token);
    const [inv] = await this.db
      .select()
      .from(farmInvitations)
      .where(eq(farmInvitations.tokenHash, tokenHash))
      .limit(1);
    if (!inv) throw notFound("Invitation not found");
    if (inv.status === "ACCEPTED") {
      throw conflict("Invitation already accepted");
    }
    if (inv.status === "CANCELLED" || inv.status === "REVOKED") {
      throw badRequest("Invitation is no longer valid");
    }
    if (inv.expiresAt.getTime() < Date.now() || inv.status === "EXPIRED") {
      await this.db
        .update(farmInvitations)
        .set({ status: "EXPIRED", updatedAt: new Date() })
        .where(eq(farmInvitations.id, inv.id));
      throw badRequest("Invitation has expired", "invitation_expired");
    }

    const result = await this.db.transaction(async (tx) => {
      let userId = params.userId ?? null;
      if (userId) {
        const [u] = await tx
          .select()
          .from(users)
          .where(and(eq(users.id, userId), isNull(users.deletedAt)))
          .limit(1);
        if (!u) throw unauthorizedAccept();
        const contactOk =
          (inv.email && u.email === inv.email) ||
          (inv.phone && u.phone === inv.phone);
        if (!contactOk) {
          throw forbidden("Signed-in user does not match invitation contact");
        }
      } else {
        const existing = await this.findUserByContact(inv.email, inv.phone);
        if (existing) {
          throw badRequest(
            "An account already exists for this contact — sign in and accept while authenticated",
            "account_exists",
          );
        }
        if (!params.fullName || !params.password) {
          throw badRequest("fullName and password are required for new accounts");
        }
        const strength = assertPasswordStrength(params.password);
        if (strength) throw badRequest(strength, "weak_password");
        userId = crypto.randomUUID();
        await tx.insert(users).values({
          id: userId,
          fullName: params.fullName.trim(),
          email: inv.email,
          phone: inv.phone,
          passwordHash: await hashPassword(params.password),
          status: "ACTIVE",
        });
      }

      const [existingMem] = await tx
        .select()
        .from(farmMemberships)
        .where(
          and(
            eq(farmMemberships.farmId, inv.farmId),
            eq(farmMemberships.userId, userId!),
          ),
        )
        .limit(1);

      let membershipId: string;
      if (existingMem) {
        if (existingMem.status === "ACTIVE") {
          throw conflict("Already an active member");
        }
        membershipId = existingMem.id;
        await tx
          .update(farmMemberships)
          .set({
            status: "ACTIVE",
            role: inv.role,
            permissions: inv.permissions,
            disabledAt: null,
            updatedAt: new Date(),
          })
          .where(eq(farmMemberships.id, existingMem.id));
      } else {
        membershipId = crypto.randomUUID();
        await tx.insert(farmMemberships).values({
          id: membershipId,
          farmId: inv.farmId,
          userId: userId!,
          role: inv.role,
          status: "ACTIVE",
          permissions: inv.permissions,
        });
      }

      await tx
        .update(farmInvitations)
        .set({
          status: "ACCEPTED",
          acceptedAt: new Date(),
          acceptedByUserId: userId!,
          acceptedMembershipId: membershipId,
          updatedAt: new Date(),
        })
        .where(eq(farmInvitations.id, inv.id));

      return {
        farmId: inv.farmId,
        membershipId,
        userId: userId!,
        role: inv.role,
      };
    });

    await this.audit.append({
      farmId: result.farmId,
      actorUserId: result.userId,
      actorMembershipId: result.membershipId,
      action: "invitation.accepted",
      entityType: "farm_invitation",
      entityId: inv.id,
      after: { membershipId: result.membershipId, role: result.role },
      requestId: params.requestId,
    });

    return result;
  }

  async updateRole(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    targetMembershipId: string;
    role: "MANAGER" | "EMPLOYEE";
    requestId?: string;
  }) {
    const actor = await requireActiveMembership(this.db, params);
    const target = await this.loadTarget(actor.farmId, params.targetMembershipId);
    assertCanAdministerTarget(actor, target.role);
    assertCanAdministerTarget(actor, params.role);
    if (target.role === "OWNER") {
      throw forbidden("Cannot change Owner role via this endpoint");
    }
    if (target.id === actor.id) {
      throw badRequest("Cannot change your own role");
    }

    const permissions = clampPermissionsForActor(
      actor.role,
      params.role,
      permissionsForRole(params.role, target.permissions),
    );

    await this.db
      .update(farmMemberships)
      .set({
        role: params.role,
        permissions,
        updatedAt: new Date(),
      })
      .where(eq(farmMemberships.id, target.id));

    await this.audit.append({
      farmId: actor.farmId,
      actorUserId: actor.userId,
      actorMembershipId: actor.id,
      action: "membership.role_changed",
      entityType: "farm_membership",
      entityId: target.id,
      before: { role: target.role },
      after: { role: params.role },
      requestId: params.requestId,
    });

    return { ok: true };
  }

  async updatePermissions(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    targetMembershipId: string;
    permissions: MembershipPermissions;
    requestId?: string;
  }) {
    const actor = await requireActiveMembership(this.db, params);
    const target = await this.loadTarget(actor.farmId, params.targetMembershipId);
    assertCanAdministerTarget(actor, target.role);
    if (target.role === "OWNER") {
      throw forbidden("Owner permissions are implicit and cannot be edited");
    }
    if (target.id === actor.id) {
      throw badRequest("Cannot edit your own permissions");
    }

    const role = target.role === "MANAGER" ? "MANAGER" : "EMPLOYEE";
    const permissions = clampPermissionsForActor(
      actor.role,
      role,
      params.permissions,
    );

    await this.db
      .update(farmMemberships)
      .set({ permissions, updatedAt: new Date() })
      .where(eq(farmMemberships.id, target.id));

    // Revoke refresh tokens so next refresh picks up new permissions immediately
    await this.revokeMembershipSessions(target.userId, target.id);

    await this.audit.append({
      farmId: actor.farmId,
      actorUserId: actor.userId,
      actorMembershipId: actor.id,
      action: "membership.permissions_changed",
      entityType: "farm_membership",
      entityId: target.id,
      before: { permissions: target.permissions },
      after: { permissions },
      requestId: params.requestId,
    });

    return { ok: true, permissions };
  }

  async setStatus(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    targetMembershipId: string;
    status: "ACTIVE" | "DISABLED";
    requestId?: string;
  }) {
    const actor = await requireActiveMembership(this.db, params);
    const target = await this.loadTarget(actor.farmId, params.targetMembershipId);
    assertCanAdministerTarget(actor, target.role);
    if (target.id === actor.id) {
      throw badRequest("Cannot suspend your own membership");
    }
    if (target.role === "OWNER" && params.status === "DISABLED") {
      await this.assertNotLastOwner(actor.farmId, target.id);
    }

    await this.db
      .update(farmMemberships)
      .set({
        status: params.status,
        disabledAt: params.status === "DISABLED" ? new Date() : null,
        updatedAt: new Date(),
      })
      .where(eq(farmMemberships.id, target.id));

    if (params.status === "DISABLED") {
      await this.revokeMembershipSessions(target.userId, target.id);
    }

    await this.audit.append({
      farmId: actor.farmId,
      actorUserId: actor.userId,
      actorMembershipId: actor.id,
      action:
        params.status === "DISABLED"
          ? "membership.suspended"
          : "membership.reactivated",
      entityType: "farm_membership",
      entityId: target.id,
      before: { status: target.status },
      after: { status: params.status },
      requestId: params.requestId,
    });

    return { ok: true };
  }

  async removeMember(params: {
    userId: string;
    farmId: string;
    membershipId: string;
    targetMembershipId: string;
    requestId?: string;
  }) {
    const actor = await requireActiveMembership(this.db, params);
    const target = await this.loadTarget(actor.farmId, params.targetMembershipId);
    assertCanAdministerTarget(actor, target.role);
    if (target.id === actor.id) {
      throw badRequest("Cannot remove your own membership");
    }
    if (target.role === "OWNER") {
      await this.assertNotLastOwner(actor.farmId, target.id);
    }

    await this.db
      .update(farmMemberships)
      .set({
        status: "DISABLED",
        disabledAt: new Date(),
        updatedAt: new Date(),
      })
      .where(eq(farmMemberships.id, target.id));

    await this.revokeMembershipSessions(target.userId, target.id);

    await this.audit.append({
      farmId: actor.farmId,
      actorUserId: actor.userId,
      actorMembershipId: actor.id,
      action: "membership.removed",
      entityType: "farm_membership",
      entityId: target.id,
      before: { role: target.role, status: target.status },
      after: { status: "DISABLED" },
      requestId: params.requestId,
    });

    return { ok: true };
  }

  async permissionTemplates() {
    return {
      EMPLOYEE: defaultEmployeePermissions(),
      MANAGER: defaultManagerPermissions(),
      note: "Defaults are conservative. Owner always has full access via server bypass.",
    };
  }

  private serializeMember(
    m: typeof farmMemberships.$inferSelect,
    u: typeof users.$inferSelect,
  ) {
    return {
      membershipId: m.id,
      userId: u.id,
      fullName: u.fullName,
      email: u.email,
      phone: u.phone,
      role: m.role,
      status: m.status,
      permissions: m.permissions,
      createdAt: m.createdAt.toISOString(),
      updatedAt: m.updatedAt.toISOString(),
      disabledAt: m.disabledAt?.toISOString() ?? null,
    };
  }

  private async loadTarget(farmId: string, membershipId: string) {
    const [row] = await this.db
      .select()
      .from(farmMemberships)
      .where(
        and(
          eq(farmMemberships.id, membershipId),
          eq(farmMemberships.farmId, farmId),
        ),
      )
      .limit(1);
    if (!row) throw notFound("Member not found");
    return row;
  }

  private async assertNotLastOwner(farmId: string, excludeId: string) {
    const [row] = await this.db
      .select({ n: sql<number>`count(*)::int` })
      .from(farmMemberships)
      .where(
        and(
          eq(farmMemberships.farmId, farmId),
          eq(farmMemberships.role, "OWNER"),
          eq(farmMemberships.status, "ACTIVE"),
          ne(farmMemberships.id, excludeId),
        ),
      );
    if ((row?.n ?? 0) < 1) {
      throw badRequest(
        "Cannot remove or suspend the farm's last active Owner",
        "last_owner",
      );
    }
  }

  private async revokeMembershipSessions(userId: string, membershipId: string) {
    await this.db
      .update(refreshTokens)
      .set({ revokedAt: new Date() })
      .where(
        and(
          eq(refreshTokens.userId, userId),
          eq(refreshTokens.membershipId, membershipId),
          isNull(refreshTokens.revokedAt),
        ),
      );
  }

  private async expireStale(farmId: string) {
    await this.db
      .update(farmInvitations)
      .set({ status: "EXPIRED", updatedAt: new Date() })
      .where(
        and(
          eq(farmInvitations.farmId, farmId),
          eq(farmInvitations.status, "PENDING"),
          sql`${farmInvitations.expiresAt} < now()`,
        ),
      );
  }

  private async findUserByContact(
    email: string | null,
    phone: string | null,
  ) {
    if (!email && !phone) return null;
    const conditions = [];
    if (email) conditions.push(eq(users.email, email));
    if (phone) conditions.push(eq(users.phone, phone));
    const [u] = await this.db
      .select()
      .from(users)
      .where(and(isNull(users.deletedAt), or(...conditions)))
      .limit(1);
    return u ?? null;
  }

}

function unauthorizedAccept(): never {
  throw forbidden("Authentication required to accept this invitation");
}
