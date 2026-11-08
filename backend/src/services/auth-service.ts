import { and, asc, eq, gt, isNull, or } from "drizzle-orm";
import type { AppEnv } from "../config/env.js";
import type { Database } from "../db/client.js";
import {
  farmMemberships,
  farms,
  passwordResetTokens,
  refreshTokens,
  users,
  type MembershipPermissions,
} from "../db/schema/index.js";
import { generateOpaqueToken, hashOpaqueToken } from "../lib/crypto-tokens.js";
import { badRequest, conflict, forbidden, unauthorized } from "../lib/http-error.js";
import {
  JWT_AUDIENCE_ANDROID,
  signAccessToken,
  type JwtAudience,
} from "../lib/jwt.js";
import {
  assertPasswordStrength,
  hashPassword,
  verifyPassword,
} from "../lib/password.js";
import {
  normalizeEmail,
  normalizePhone,
  parseLoginIdentifier,
} from "../lib/phone.js";
import {
  createEmailProvider,
  type EmailProvider,
} from "./email-service.js";

export type AuthSession = {
  accessToken: string;
  refreshToken: string;
  expiresIn: number;
  tokenType: "Bearer";
  user: {
    id: string;
    fullName: string;
    email: string | null;
    phone: string | null;
  };
  farm: {
    id: string;
    name: string;
    currencyCode: string;
    volumeUnit: string;
    defaultMilkRate: string | null;
    herdSizeEstimate: number | null;
    address: string | null;
    farmType: string | null;
  };
  membership: {
    id: string;
    role: "OWNER" | "MANAGER" | "EMPLOYEE";
    permissions: MembershipPermissions;
  };
};

const ownerPermissions = (): MembershipPermissions => ({
  customersView: true,
  customersEdit: true,
  milkSalesView: true,
  milkSalesEdit: true,
  expensesView: true,
  expensesEdit: true,
  expenseCategoriesEdit: true,
  cattleView: true,
  cattleEdit: true,
  productionEdit: true,
  healthEdit: true,
  breedingEdit: true,
  feedEdit: true,
  financeView: true,
  reportsExport: true,
  paymentsEdit: true,
  settingsFarm: true,
  teamManage: true,
  inventoryView: true,
  inventoryEdit: true,
  inventoryAdjust: true,
});

export type RegisterFarmInput = {
  farmName: string;
  address?: string;
  farmType?: string;
  herdSizeEstimate?: number;
  currencyCode?: string;
  volumeUnit?: string;
  defaultMilkRate?: string;
  ownerFullName: string;
  email?: string;
  phone?: string;
  password: string;
  userAgent?: string;
  audience?: JwtAudience;
};

export class AuthService {
  private readonly email: EmailProvider;

  constructor(
    private readonly db: Database,
    private readonly env: AppEnv,
    emailProvider?: EmailProvider,
  ) {
    this.email = emailProvider ?? createEmailProvider(env);
  }

  async registerFarm(input: RegisterFarmInput): Promise<AuthSession> {
    const passwordError = assertPasswordStrength(input.password);
    if (passwordError) throw badRequest(passwordError, "weak_password");

    const email = input.email ? normalizeEmail(input.email) : null;
    const phone = input.phone ? normalizePhone(input.phone) : null;
    if (!email && !phone) {
      throw badRequest("Email or phone is required");
    }
    if (input.email && !email) throw badRequest("Invalid email address");
    if (input.phone && !phone) throw badRequest("Invalid phone number");

    const farmName = input.farmName.trim();
    if (farmName.length < 2) throw badRequest("Farm name is required");

    const ownerFullName = input.ownerFullName.trim();
    if (ownerFullName.length < 2) throw badRequest("Owner name is required");

    const passwordHash = await hashPassword(input.password);

    try {
      const result = await this.db.transaction(async (tx) => {
        const [user] = await tx
          .insert(users)
          .values({
            fullName: ownerFullName,
            email,
            phone,
            passwordHash,
            status: "ACTIVE",
          })
          .returning();

        const [farm] = await tx
          .insert(farms)
          .values({
            name: farmName,
            address: input.address?.trim() || null,
            farmType: input.farmType?.trim() || null,
            herdSizeEstimate: input.herdSizeEstimate ?? null,
            currencyCode: (input.currencyCode ?? "PKR").toUpperCase(),
            volumeUnit: input.volumeUnit ?? "L",
            defaultMilkRate: input.defaultMilkRate ?? null,
          })
          .returning();

        const [membership] = await tx
          .insert(farmMemberships)
          .values({
            farmId: farm.id,
            userId: user.id,
            role: "OWNER",
            status: "ACTIVE",
            permissions: ownerPermissions(),
          })
          .returning();

        return { user, farm, membership };
      });

      return this.issueSession({
        userId: result.user.id,
        fullName: result.user.fullName,
        email: result.user.email,
        phone: result.user.phone,
        farm: result.farm,
        membership: result.membership,
        userAgent: input.userAgent,
        audience: input.audience,
      });
    } catch (error) {
      if (isUniqueViolation(error)) {
        throw conflict("An account with this email or phone already exists");
      }
      throw error;
    }
  }

  async login(params: {
    identifier: string;
    password: string;
    userAgent?: string;
    /** Optional explicit membership; must belong to the user and be ACTIVE. */
    membershipId?: string;
    audience?: JwtAudience;
  }): Promise<AuthSession> {
    const parsed = parseLoginIdentifier(params.identifier);
    if (!parsed) {
      throw unauthorized("Invalid email or phone");
    }

    const conditions = [];
    if (parsed.email) conditions.push(eq(users.email, parsed.email));
    if (parsed.phone) conditions.push(eq(users.phone, parsed.phone));

    const [user] = await this.db
      .select()
      .from(users)
      .where(and(or(...conditions), isNull(users.deletedAt)))
      .limit(1);

    if (!user || !user.passwordHash || user.status !== "ACTIVE") {
      throw unauthorized("Invalid email/phone or password");
    }

    const ok = await verifyPassword(user.passwordHash, params.password);
    if (!ok) {
      throw unauthorized("Invalid email/phone or password");
    }

    const membershipFilter = params.membershipId
      ? and(
          eq(farmMemberships.userId, user.id),
          eq(farmMemberships.id, params.membershipId),
          eq(farmMemberships.status, "ACTIVE"),
          isNull(farms.deletedAt),
        )
      : and(
          eq(farmMemberships.userId, user.id),
          eq(farmMemberships.status, "ACTIVE"),
          isNull(farms.deletedAt),
        );

    const [row] = await this.db
      .select({
        membership: farmMemberships,
        farm: farms,
      })
      .from(farmMemberships)
      .innerJoin(farms, eq(farms.id, farmMemberships.farmId))
      .where(membershipFilter)
      .orderBy(asc(farmMemberships.createdAt))
      .limit(1);

    if (!row) {
      throw forbidden(
        params.membershipId
          ? "Requested farm membership is not active for this account"
          : "No active farm membership for this account",
      );
    }

    return this.issueSession({
      userId: user.id,
      fullName: user.fullName,
      email: user.email,
      phone: user.phone,
      farm: row.farm,
      membership: row.membership,
      userAgent: params.userAgent,
      audience: params.audience,
    });
  }

  async refresh(params: {
    refreshToken: string;
    userAgent?: string;
    audience?: JwtAudience;
  }): Promise<AuthSession> {
    const tokenHash = hashOpaqueToken(params.refreshToken);
    const [existing] = await this.db
      .select()
      .from(refreshTokens)
      .where(eq(refreshTokens.tokenHash, tokenHash))
      .limit(1);

    if (!existing) {
      throw unauthorized("Invalid refresh token");
    }

    if (existing.revokedAt) {
      // Reuse detection — revoke entire family
      await this.db
        .update(refreshTokens)
        .set({ revokedAt: new Date() })
        .where(
          and(
            eq(refreshTokens.familyId, existing.familyId),
            isNull(refreshTokens.revokedAt),
          ),
        );
      throw unauthorized("Refresh token reuse detected; session revoked");
    }

    if (existing.expiresAt.getTime() <= Date.now()) {
      throw unauthorized("Refresh token expired");
    }

    const [user] = await this.db
      .select()
      .from(users)
      .where(and(eq(users.id, existing.userId), isNull(users.deletedAt)))
      .limit(1);

    if (!user || user.status !== "ACTIVE") {
      throw unauthorized("Account is not active");
    }

    const [row] = await this.db
      .select({
        membership: farmMemberships,
        farm: farms,
      })
      .from(farmMemberships)
      .innerJoin(farms, eq(farms.id, farmMemberships.farmId))
      .where(
        and(
          eq(farmMemberships.id, existing.membershipId),
          eq(farmMemberships.status, "ACTIVE"),
          isNull(farms.deletedAt),
        ),
      )
      .limit(1);

    if (!row) {
      throw unauthorized("Membership is no longer active");
    }

    const newRaw = generateOpaqueToken();
    const newHash = hashOpaqueToken(newRaw);
    const familyId = existing.familyId;
    const expiresAt = new Date(
      Date.now() + this.env.REFRESH_TOKEN_TTL_SECONDS * 1000,
    );

    const [created] = await this.db.transaction(async (tx) => {
      const [inserted] = await tx
        .insert(refreshTokens)
        .values({
          userId: user.id,
          farmId: row.farm.id,
          membershipId: row.membership.id,
          familyId,
          tokenHash: newHash,
          expiresAt,
          userAgent: params.userAgent ?? null,
        })
        .returning();

      await tx
        .update(refreshTokens)
        .set({
          revokedAt: new Date(),
          replacedByTokenId: inserted.id,
        })
        .where(eq(refreshTokens.id, existing.id));

      return [inserted];
    });

    void created;

    const accessToken = await signAccessToken(
      this.env,
      {
        sub: user.id,
        farmId: row.farm.id,
        membershipId: row.membership.id,
        role: row.membership.role,
      },
      { audience: params.audience ?? JWT_AUDIENCE_ANDROID },
    );

    return {
      accessToken,
      refreshToken: newRaw,
      expiresIn: this.env.ACCESS_TOKEN_TTL_SECONDS,
      tokenType: "Bearer",
      user: {
        id: user.id,
        fullName: user.fullName,
        email: user.email,
        phone: user.phone,
      },
      farm: serializeFarm(row.farm),
      membership: {
        id: row.membership.id,
        role: row.membership.role,
        permissions: row.membership.permissions,
      },
    };
  }

  async logout(refreshToken: string): Promise<void> {
    const tokenHash = hashOpaqueToken(refreshToken);
    await this.db
      .update(refreshTokens)
      .set({ revokedAt: new Date() })
      .where(
        and(eq(refreshTokens.tokenHash, tokenHash), isNull(refreshTokens.revokedAt)),
      );
  }

  async logoutAll(userId: string): Promise<void> {
    await this.db
      .update(refreshTokens)
      .set({ revokedAt: new Date() })
      .where(
        and(eq(refreshTokens.userId, userId), isNull(refreshTokens.revokedAt)),
      );
  }

  async changePassword(params: {
    userId: string;
    currentPassword: string;
    newPassword: string;
  }): Promise<void> {
    const passwordError = assertPasswordStrength(params.newPassword);
    if (passwordError) throw badRequest(passwordError, "weak_password");

    const [user] = await this.db
      .select()
      .from(users)
      .where(eq(users.id, params.userId))
      .limit(1);

    if (!user?.passwordHash) throw unauthorized();
    const ok = await verifyPassword(user.passwordHash, params.currentPassword);
    if (!ok) throw unauthorized("Current password is incorrect");

    const passwordHash = await hashPassword(params.newPassword);
    await this.db
      .update(users)
      .set({ passwordHash, updatedAt: new Date() })
      .where(eq(users.id, user.id));

    await this.logoutAll(user.id);
  }

  async requestPasswordReset(identifier: string): Promise<{
    message: string;
    /** Dev/test only — never present when DEV_EXPOSE_RESET_TOKEN is false */
    devResetToken?: string;
  }> {
    const parsed = parseLoginIdentifier(identifier);
    // Always return generic message to avoid account enumeration
    const generic = {
      message:
        "If an account exists for that identifier, a reset token has been issued.",
    };

    if (!parsed) return generic;

    const conditions = [];
    if (parsed.email) conditions.push(eq(users.email, parsed.email));
    if (parsed.phone) conditions.push(eq(users.phone, parsed.phone));

    const [user] = await this.db
      .select()
      .from(users)
      .where(and(or(...conditions), isNull(users.deletedAt)))
      .limit(1);

    if (!user || user.status !== "ACTIVE") return generic;

    const raw = generateOpaqueToken();
    const tokenHash = hashOpaqueToken(raw);
    const expiresAt = new Date(
      Date.now() + this.env.PASSWORD_RESET_TTL_SECONDS * 1000,
    );

    await this.db.insert(passwordResetTokens).values({
      userId: user.id,
      tokenHash,
      expiresAt,
    });

    if (user.email) {
      await this.email.send({
        to: user.email,
        purpose: "password_reset",
        subject: "DairyFarm password reset",
        text: [
          "A password reset was requested for your DairyFarm account.",
          "",
          `Reset token: ${raw}`,
          "",
          "This token expires soon and can be used once.",
          "If you did not request this, ignore this message.",
        ].join("\n"),
      });
    }

    // Only when explicitly enabled — never infer from NODE_ENV (remote demo runs as development).
    // Tokens must never appear in public API responses otherwise.
    if (this.env.DEV_EXPOSE_RESET_TOKEN) {
      return { ...generic, devResetToken: raw };
    }

    return generic;
  }

  async resetPassword(params: {
    token: string;
    newPassword: string;
  }): Promise<void> {
    const passwordError = assertPasswordStrength(params.newPassword);
    if (passwordError) throw badRequest(passwordError, "weak_password");

    const tokenHash = hashOpaqueToken(params.token);
    const [row] = await this.db
      .select()
      .from(passwordResetTokens)
      .where(
        and(
          eq(passwordResetTokens.tokenHash, tokenHash),
          isNull(passwordResetTokens.usedAt),
          gt(passwordResetTokens.expiresAt, new Date()),
        ),
      )
      .limit(1);

    if (!row) {
      throw badRequest("Invalid or expired reset token", "invalid_reset_token");
    }

    const passwordHash = await hashPassword(params.newPassword);

    await this.db.transaction(async (tx) => {
      await tx
        .update(users)
        .set({ passwordHash, updatedAt: new Date() })
        .where(eq(users.id, row.userId));

      await tx
        .update(passwordResetTokens)
        .set({ usedAt: new Date() })
        .where(eq(passwordResetTokens.id, row.id));

      await tx
        .update(refreshTokens)
        .set({ revokedAt: new Date() })
        .where(
          and(
            eq(refreshTokens.userId, row.userId),
            isNull(refreshTokens.revokedAt),
          ),
        );
    });
  }

  /** Issue tokens for an existing ACTIVE membership (e.g. after invitation accept / farm switch). */
  async issueSessionForMembership(params: {
    userId: string;
    membershipId: string;
    userAgent?: string;
    audience?: JwtAudience;
  }): Promise<AuthSession> {
    const [row] = await this.db
      .select({
        user: users,
        membership: farmMemberships,
        farm: farms,
      })
      .from(farmMemberships)
      .innerJoin(users, eq(users.id, farmMemberships.userId))
      .innerJoin(farms, eq(farms.id, farmMemberships.farmId))
      .where(
        and(
          eq(farmMemberships.id, params.membershipId),
          eq(farmMemberships.userId, params.userId),
          eq(farmMemberships.status, "ACTIVE"),
          isNull(users.deletedAt),
          isNull(farms.deletedAt),
        ),
      )
      .limit(1);
    if (!row) throw unauthorized();
    return this.issueSession({
      userId: row.user.id,
      fullName: row.user.fullName,
      email: row.user.email,
      phone: row.user.phone,
      farm: row.farm,
      membership: row.membership,
      userAgent: params.userAgent,
      audience: params.audience,
    });
  }

  /** List ACTIVE farm memberships for the authenticated user (never trust client farm IDs). */
  async listMemberships(userId: string) {
    const rows = await this.db
      .select({
        membership: farmMemberships,
        farm: farms,
      })
      .from(farmMemberships)
      .innerJoin(farms, eq(farms.id, farmMemberships.farmId))
      .where(
        and(
          eq(farmMemberships.userId, userId),
          eq(farmMemberships.status, "ACTIVE"),
          isNull(farms.deletedAt),
        ),
      )
      .orderBy(asc(farmMemberships.createdAt));

    return {
      memberships: rows.map((row) => ({
        id: row.membership.id,
        role: row.membership.role,
        permissions: row.membership.permissions,
        farm: serializeFarm(row.farm),
      })),
    };
  }

  async getMe(userId: string, membershipId: string) {
    const [row] = await this.db
      .select({
        user: users,
        membership: farmMemberships,
        farm: farms,
      })
      .from(farmMemberships)
      .innerJoin(users, eq(users.id, farmMemberships.userId))
      .innerJoin(farms, eq(farms.id, farmMemberships.farmId))
      .where(
        and(
          eq(farmMemberships.id, membershipId),
          eq(farmMemberships.userId, userId),
          eq(farmMemberships.status, "ACTIVE"),
          isNull(users.deletedAt),
          isNull(farms.deletedAt),
        ),
      )
      .limit(1);

    if (!row) throw unauthorized();

    return {
      user: {
        id: row.user.id,
        fullName: row.user.fullName,
        email: row.user.email,
        phone: row.user.phone,
      },
      farm: serializeFarm(row.farm),
      membership: {
        id: row.membership.id,
        role: row.membership.role,
        permissions: row.membership.permissions,
      },
    };
  }

  private async issueSession(params: {
    userId: string;
    fullName: string;
    email: string | null;
    phone: string | null;
    farm: typeof farms.$inferSelect;
    membership: typeof farmMemberships.$inferSelect;
    userAgent?: string;
    audience?: JwtAudience;
  }): Promise<AuthSession> {
    const refreshRaw = generateOpaqueToken();
    const tokenHash = hashOpaqueToken(refreshRaw);
    const familyId = crypto.randomUUID();
    const expiresAt = new Date(
      Date.now() + this.env.REFRESH_TOKEN_TTL_SECONDS * 1000,
    );

    await this.db.insert(refreshTokens).values({
      userId: params.userId,
      farmId: params.farm.id,
      membershipId: params.membership.id,
      familyId,
      tokenHash,
      expiresAt,
      userAgent: params.userAgent ?? null,
    });

    const accessToken = await signAccessToken(
      this.env,
      {
        sub: params.userId,
        farmId: params.farm.id,
        membershipId: params.membership.id,
        role: params.membership.role,
      },
      { audience: params.audience ?? JWT_AUDIENCE_ANDROID },
    );

    return {
      accessToken,
      refreshToken: refreshRaw,
      expiresIn: this.env.ACCESS_TOKEN_TTL_SECONDS,
      tokenType: "Bearer",
      user: {
        id: params.userId,
        fullName: params.fullName,
        email: params.email,
        phone: params.phone,
      },
      farm: serializeFarm(params.farm),
      membership: {
        id: params.membership.id,
        role: params.membership.role,
        permissions: params.membership.permissions,
      },
    };
  }
}

function serializeFarm(farm: typeof farms.$inferSelect) {
  return {
    id: farm.id,
    name: farm.name,
    currencyCode: farm.currencyCode,
    volumeUnit: farm.volumeUnit,
    defaultMilkRate: farm.defaultMilkRate,
    herdSizeEstimate: farm.herdSizeEstimate,
    address: farm.address,
    farmType: farm.farmType,
  };
}

function isUniqueViolation(error: unknown): boolean {
  let current: unknown = error;
  for (let i = 0; i < 5 && current; i += 1) {
    if (
      typeof current === "object" &&
      current !== null &&
      "code" in current &&
      (current as { code?: string }).code === "23505"
    ) {
      return true;
    }
    if (
      typeof current === "object" &&
      current !== null &&
      "cause" in current
    ) {
      current = (current as { cause?: unknown }).cause;
      continue;
    }
    const message =
      current instanceof Error ? current.message : String(current ?? "");
    if (message.includes("duplicate key") || message.includes("23505")) {
      return true;
    }
    break;
  }
  return false;
}
