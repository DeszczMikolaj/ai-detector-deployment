import type { Bindings } from "./env.ts";

export interface EvaluationConfig {
  url: string;
  originVerifySecret: string;
}

/** Loopback hosts: only the local stand-in of /evaluate used by wrangler dev and Z04. */
const LOOPBACK = new Set(["localhost", "127.0.0.1", "[::1]"]);

/**
 * Plain HTTP is accepted only for a loopback host. A deployed Worker cannot reach
 * loopback, so this never weakens production, and the secret is never sent in clear
 * over a network.
 */
function allowedProtocol(url: URL): boolean {
  return url.protocol === "https:" || (url.protocol === "http:" && LOOPBACK.has(url.hostname));
}

/**
 * Returns the evaluation service settings, or null when a secret is missing or invalid.
 * Callers answer with a controlled 503 (with request_id) instead of failing at runtime;
 * /healthz never depends on it (etap IV, tab. 10).
 */
export function evaluationConfig(env: Bindings): EvaluationConfig | null {
  const url = env.EVALUATE_URL?.trim();
  const secret = env.ORIGIN_VERIFY_SECRET?.trim();
  if (!url || !secret || !URL.canParse(url)) return null;
  if (!allowedProtocol(new URL(url))) return null;
  return { url, originVerifySecret: secret };
}

/**
 * Demonstration mode of `npm run demo` (P14): the footer says that results are samples.
 * The flag alone is not enough: the service must also be the local stand-in on loopback,
 * which a deployed Worker can never reach, so real results are never labelled as samples.
 */
export function isDemoMode(env: Bindings): boolean {
  const url = env.EVALUATE_URL?.trim();
  return env.DEMO_MODE === "true" && url !== undefined && URL.canParse(url) && LOOPBACK.has(new URL(url).hostname);
}
