import type { Bindings } from "./env.ts";

export interface EvaluationConfig {
  url: string;
  originVerifySecret: string;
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
  if (new URL(url).protocol !== "https:") return null;
  return { url, originVerifySecret: secret };
}
