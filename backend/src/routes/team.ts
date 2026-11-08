import type { FastifyInstance } from "fastify";
import { z } from "zod";
import type { AppEnv } from "../config/env.js";
import type { Database } from "../db/client.js";
import { AuditService } from "../services/audit-service.js";
import { TeamService } from "../services/team-service.js";

const permissionsSchema = z.object({
  customersView: z.boolean(),
  customersEdit: z.boolean(),
  milkSalesView: z.boolean(),
  milkSalesEdit: z.boolean(),
  expensesView: z.boolean(),
  expensesEdit: z.boolean(),
  expenseCategoriesEdit: z.boolean(),
  cattleView: z.boolean(),
  cattleEdit: z.boolean(),
  productionEdit: z.boolean(),
  healthEdit: z.boolean(),
  breedingEdit: z.boolean(),
  feedEdit: z.boolean(),
  financeView: z.boolean(),
  reportsExport: z.boolean(),
  paymentsEdit: z.boolean(),
  settingsFarm: z.boolean(),
  teamManage: z.boolean(),
  inventoryView: z.boolean(),
  inventoryEdit: z.boolean(),
  inventoryAdjust: z.boolean(),
});

export async function registerTeamRoutes(
  app: FastifyInstance,
  db: Database,
  env: AppEnv,
) {
  const team = new TeamService(db, env);
  const audit = new AuditService(db);

  app.get(
    "/v1/team/members",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const result = await team.listMembers({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/team/members/:membershipId",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z
        .object({ membershipId: z.string().uuid() })
        .parse(request.params);
      const result = await team.getMember({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        targetMembershipId: params.membershipId,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/team/invitations",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const result = await team.listInvitations({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
      });
      return reply.send(result);
    },
  );

  app.post(
    "/v1/team/invitations",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const body = z
        .object({
          email: z.string().email().optional(),
          phone: z.string().min(5).max(32).optional(),
          role: z.enum(["MANAGER", "EMPLOYEE"]),
          permissions: permissionsSchema.partial().optional(),
        })
        .parse(request.body);
      const result = await team.invite({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        email: body.email,
        phone: body.phone,
        role: body.role,
        permissions: body.permissions,
        requestId: request.id,
      });
      return reply.status(201).send(result);
    },
  );

  app.post(
    "/v1/team/invitations/:invitationId/cancel",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z
        .object({ invitationId: z.string().uuid() })
        .parse(request.params);
      const result = await team.cancelInvitation({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        invitationId: params.invitationId,
        requestId: request.id,
      });
      return reply.send(result);
    },
  );

  app.post(
    "/v1/team/invitations/:invitationId/resend",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z
        .object({ invitationId: z.string().uuid() })
        .parse(request.params);
      const result = await team.resendInvitation({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        invitationId: params.invitationId,
        requestId: request.id,
      });
      return reply.send(result);
    },
  );

  /** Public (or authenticated) accept — no farm JWT required for new users. */
  app.post("/v1/invitations/accept", async (request, reply) => {
    const body = z
      .object({
        token: z.string().min(20),
        fullName: z.string().min(2).max(200).optional(),
        password: z.string().min(8).max(128).optional(),
      })
      .parse(request.body);

    let userId: string | undefined;
    const header = request.headers.authorization;
    if (header?.startsWith("Bearer ")) {
      try {
        await app.authenticate(request, reply);
        userId = request.authUser.userId;
      } catch {
        userId = undefined;
      }
    }

    const accepted = await team.acceptInvitation({
      token: body.token,
      fullName: body.fullName,
      password: body.password,
      userId,
      requestId: request.id,
    });

    const session = await app.authService.issueSessionForMembership({
      userId: accepted.userId,
      membershipId: accepted.membershipId,
      userAgent: request.headers["user-agent"],
    });
    return reply.send({ accepted, session });
  });

  app.patch(
    "/v1/team/members/:membershipId/role",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z
        .object({ membershipId: z.string().uuid() })
        .parse(request.params);
      const body = z
        .object({ role: z.enum(["MANAGER", "EMPLOYEE"]) })
        .parse(request.body);
      const result = await team.updateRole({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        targetMembershipId: params.membershipId,
        role: body.role,
        requestId: request.id,
      });
      return reply.send(result);
    },
  );

  app.patch(
    "/v1/team/members/:membershipId/permissions",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z
        .object({ membershipId: z.string().uuid() })
        .parse(request.params);
      const body = z
        .object({ permissions: permissionsSchema })
        .parse(request.body);
      const result = await team.updatePermissions({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        targetMembershipId: params.membershipId,
        permissions: body.permissions,
        requestId: request.id,
      });
      return reply.send(result);
    },
  );

  app.patch(
    "/v1/team/members/:membershipId/status",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z
        .object({ membershipId: z.string().uuid() })
        .parse(request.params);
      const body = z
        .object({ status: z.enum(["ACTIVE", "DISABLED"]) })
        .parse(request.body);
      const result = await team.setStatus({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        targetMembershipId: params.membershipId,
        status: body.status,
        requestId: request.id,
      });
      return reply.send(result);
    },
  );

  app.delete(
    "/v1/team/members/:membershipId",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const params = z
        .object({ membershipId: z.string().uuid() })
        .parse(request.params);
      const result = await team.removeMember({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        targetMembershipId: params.membershipId,
        requestId: request.id,
      });
      return reply.send(result);
    },
  );

  app.get(
    "/v1/team/permission-templates",
    { preHandler: [app.authenticate] },
    async (_request, reply) => {
      return reply.send(await team.permissionTemplates());
    },
  );

  app.get(
    "/v1/team/audit",
    { preHandler: [app.authenticate] },
    async (request, reply) => {
      const query = z
        .object({
          fromDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          toDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
          limit: z.coerce.number().int().min(1).max(200).optional(),
        })
        .parse(request.query);
      const result = await audit.list({
        userId: request.authUser.userId,
        farmId: request.authUser.farmId,
        membershipId: request.authUser.membershipId,
        fromDate: query.fromDate,
        toDate: query.toDate,
        limit: query.limit,
      });
      return reply.send(result);
    },
  );
}
