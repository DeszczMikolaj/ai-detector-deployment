/** Bindings declared in wrangler.jsonc plus Worker secrets (values never in the repo). */
export interface Bindings {
  ASSETS: Fetcher;
  EVAL_LIMITER: RateLimit;
  /** X-Origin-Verify value expected by the evaluation service (contract C1). */
  ORIGIN_VERIFY_SECRET?: string;
  /** HTTPS URL of POST /evaluate behind API Gateway. */
  EVALUATE_URL?: string;
}

export interface Variables {
  requestId: string;
}

export interface AppEnv {
  Bindings: Bindings;
  Variables: Variables;
}
