import * as jose from "jose";
import type { AppEnv } from "../config/env.js";

export const JWT_ISSUER = "dairyfarm-api";
export const JWT_AUDIENCE_ANDROID = "dairyfarm-android";
export const JWT_AUDIENCE_WEB = "dairyfarm-web";
export const JWT_TOKEN_USE_ACCESS = "access";

export type JwtAudience =
  | typeof JWT_AUDIENCE_ANDROID
  | typeof JWT_AUDIENCE_WEB;

export type AccessTokenClaims = {
  sub: string;
  farmId: string;
  membershipId: string;
  role: "OWNER" | "MANAGER" | "EMPLOYEE";
  /** Token audience used when signing (android | web). */
  aud: JwtAudience;
};

export type SignAccessTokenOptions = {
  audience?: JwtAudience;
};

export async function signAccessToken(
  env: AppEnv,
  claims: Omit<AccessTokenClaims, "aud">,
  options: SignAccessTokenOptions = {},
): Promise<string> {
  const audience = options.audience ?? JWT_AUDIENCE_ANDROID;
  const secret = new TextEncoder().encode(env.JWT_ACCESS_SECRET);
  return new jose.SignJWT({
    farmId: claims.farmId,
    membershipId: claims.membershipId,
    role: claims.role,
    tokenUse: JWT_TOKEN_USE_ACCESS,
  })
    .setProtectedHeader({ alg: "HS256", typ: "JWT" })
    .setSubject(claims.sub)
    .setIssuedAt()
    .setExpirationTime(`${env.ACCESS_TOKEN_TTL_SECONDS}s`)
    .setIssuer(JWT_ISSUER)
    .setAudience(audience)
    .sign(secret);
}

export type VerifyAccessTokenOptions = {
  /** If set, only these audiences are accepted. Default: android + web. */
  allowedAudiences?: readonly JwtAudience[];
};

export async function verifyAccessToken(
  env: AppEnv,
  token: string,
  options: VerifyAccessTokenOptions = {},
): Promise<AccessTokenClaims> {
  const secret = new TextEncoder().encode(env.JWT_ACCESS_SECRET);
  const allowed =
    options.allowedAudiences ??
    ([JWT_AUDIENCE_ANDROID, JWT_AUDIENCE_WEB] as const);

  const { payload } = await jose.jwtVerify(token, secret, {
    issuer: JWT_ISSUER,
    audience: [...allowed],
  });

  const sub = payload.sub;
  const farmId = payload.farmId;
  const membershipId = payload.membershipId;
  const role = payload.role;
  const tokenUse = payload.tokenUse;
  const audRaw = payload.aud;

  // Legacy Android tokens (pre-13B) may omit tokenUse — accept those only for android aud.
  if (tokenUse !== undefined && tokenUse !== JWT_TOKEN_USE_ACCESS) {
    throw new Error("Invalid access token type");
  }

  const aud = Array.isArray(audRaw) ? audRaw[0] : audRaw;
  if (aud !== JWT_AUDIENCE_ANDROID && aud !== JWT_AUDIENCE_WEB) {
    throw new Error("Invalid access token audience");
  }
  if (!allowed.includes(aud)) {
    throw new Error("Access token audience not allowed");
  }

  if (
    typeof sub !== "string" ||
    typeof farmId !== "string" ||
    typeof membershipId !== "string" ||
    (role !== "OWNER" && role !== "MANAGER" && role !== "EMPLOYEE")
  ) {
    throw new Error("Invalid access token claims");
  }

  return { sub, farmId, membershipId, role, aud };
}
