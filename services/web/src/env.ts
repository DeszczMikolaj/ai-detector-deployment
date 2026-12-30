/** Bindings declared in wrangler.jsonc plus Worker secrets (values never in the repo). */
export interface Bindings {
  ASSETS: Fetcher;
  CF_VERSION_METADATA: WorkerVersionMetadata;
  EVAL_LIMITER: RateLimit;
  /** X-Origin-Verify value expected by the evaluation service (contract C1). */
  ORIGIN_VERIFY_SECRET?: string;
  /** HTTPS URL of POST /evaluate behind API Gateway. */
  EVALUATE_URL?: string;
}

export interface Variables {
  /** Own UUIDv7 (D2): sent to /evaluate and returned in X-Request-Id. */
  requestId: string;
  /** Canonical UUID from the client, or null; access log only. */
  clientRequestId: string | null;
}

export interface AppEnv {
  Bindings: Bindings;
  Variables: Variables;
}
