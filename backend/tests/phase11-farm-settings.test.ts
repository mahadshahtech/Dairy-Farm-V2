import { afterAll, beforeAll, describe, expect, it } from "vitest";
import type { AppContext } from "../src/app.js";
import { createTestApp, uniqueSuffix } from "./helpers.js";

type Session = {
  accessToken: string;
  farm: { id: string; name: string };
  membership: { id: string; role: string };
};

async function registerOwner(ctx: AppContext, label: string): Promise<Session> {
  const suffix = uniqueSuffix();
  const response = await ctx.app.inject({
    method: "POST",
    url: "/v1/auth/register-farm",
    payload: {
      farmName: `${label} ${suffix}`,
      ownerFullName: `${label} Owner`,
      email: `${label}_${suffix}@example.com`,
      password: "SecurePass1",
    },
  });
  expect(response.statusCode).toBe(201);
  return response.json() as Session;
}

describe("Phase 11 farm settings", () => {
  let ctx: AppContext;

  beforeAll(async () => {
    ctx = await createTestApp();
    await ctx.app.ready();
  });

  afterAll(async () => {
    await ctx.app.close();
    await ctx.client.end({ timeout: 5 });
  });

  it("allows Owner to update farm profile and rejects employees", async () => {
    const owner = await registerOwner(ctx, "p11_farm");

    const patch = await ctx.app.inject({
      method: "PATCH",
      url: "/v1/farm",
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: {
        name: "Green Meadow Dairy",
        timezone: "Asia/Karachi",
        currencyCode: "PKR",
        contactPhone: "03001234567",
        contactEmail: "farm@example.com",
      },
    });
    expect(patch.statusCode).toBe(200);
    expect(patch.json().farm.name).toBe("Green Meadow Dairy");
    expect(patch.json().farm.contactPhone).toBe("03001234567");

    const invite = await ctx.app.inject({
      method: "POST",
      url: "/v1/team/invitations",
      headers: { authorization: `Bearer ${owner.accessToken}` },
      payload: { email: `emp_${uniqueSuffix()}@example.com`, role: "EMPLOYEE" },
    });
    const accept = await ctx.app.inject({
      method: "POST",
      url: "/v1/invitations/accept",
      payload: {
        token: invite.json().invitationToken,
        fullName: "Emp",
        password: "SecurePass1",
      },
    });
    const empToken = accept.json().session.accessToken as string;

    const denied = await ctx.app.inject({
      method: "PATCH",
      url: "/v1/farm",
      headers: { authorization: `Bearer ${empToken}` },
      payload: { name: "Hacked Farm" },
    });
    expect(denied.statusCode).toBe(403);

    const view = await ctx.app.inject({
      method: "GET",
      url: "/v1/farm",
      headers: { authorization: `Bearer ${empToken}` },
    });
    expect(view.statusCode).toBe(200);
    expect(view.json().name).toBe("Green Meadow Dairy");
  });
});
