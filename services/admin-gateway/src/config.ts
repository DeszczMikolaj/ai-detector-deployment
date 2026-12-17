import type { Bindings } from "./env.ts";

export interface AccessConfig {
  issuer: string;
  audience: string;
  certsUrl: string;
}

export type GatewayConfig =
  | { ok: true; verifySecret: string; access: AccessConfig | null }
  | { ok: false; reason: "missing_gateway_secret" | "partial_access_config" | "invalid_access_team_domain" };

const TEAM_DOMAIN = /^[a-z0-9-]+\.cloudflareaccess\.com$/;

function present(value: string | undefined): string | null {
  const trimmed = value?.trim();
  return trimmed ? trimmed : null;
}

/**
 * Reads the secrets once per request. Fails closed: without the gateway secret, or with
 * only half of the Access settings, nothing is proxied (the reason is logged, never a value).
 */
export function gatewayConfig(env: Bindings): GatewayConfig {
  const verifySecret = present(env.GATEWAY_VERIFY_SECRET);
  if (verifySecret === null) return { ok: false, reason: "missing_gateway_secret" };

  const audience = present(env.ACCESS_AUD);
  const teamDomain = present(env.ACCESS_TEAM_DOMAIN)?.toLowerCase() ?? null;
  if (audience === null && teamDomain === null) return { ok: true, verifySecret, access: null };
  if (audience === null || teamDomain === null) return { ok: false, reason: "partial_access_config" };
  if (!TEAM_DOMAIN.test(teamDomain)) return { ok: false, reason: "invalid_access_team_domain" };

  const issuer = `https://${teamDomain}`;
  return { ok: true, verifySecret, access: { issuer, audience, certsUrl: `${issuer}/cdn-cgi/access/certs` } };
}
