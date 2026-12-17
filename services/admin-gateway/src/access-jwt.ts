import type { JWTVerifyGetKey } from "jose";
import { createRemoteJWKSet, errors, jwtVerify } from "jose";
import type { AccessConfig } from "./config.ts";

export const ACCESS_JWT_HEADER = "Cf-Access-Jwt-Assertion";

export type AccessCheck = { ok: true } | { ok: false; reason: "missing_token" | "invalid_token" | "expired_token" };

// One key set per certs URL for the isolate's lifetime: jose caches the fetched keys
// and refetches on an unknown key id (key rotation) with its own cooldown.
const keySets = new Map<string, JWTVerifyGetKey>();

export function remoteKeySet(certsUrl: string): JWTVerifyGetKey {
  let keys = keySets.get(certsUrl);
  if (keys === undefined) {
    keys = createRemoteJWKSet(new URL(certsUrl));
    keySets.set(certsUrl, keys);
  }
  return keys;
}

/**
 * Verifies the Cloudflare Access JWT: signature (RS256 keys of the team), issuer,
 * audience and expiry. Only the error class is reported; token contents are never logged.
 */
export async function verifyAccessJwt(
  token: string | undefined,
  config: AccessConfig,
  keys: JWTVerifyGetKey = remoteKeySet(config.certsUrl),
): Promise<AccessCheck> {
  if (!token) return { ok: false, reason: "missing_token" };
  try {
    await jwtVerify(token, keys, { issuer: config.issuer, audience: config.audience, algorithms: ["RS256"] });
    return { ok: true };
  } catch (error) {
    return { ok: false, reason: error instanceof errors.JWTExpired ? "expired_token" : "invalid_token" };
  }
}
