/** Bindings declared in wrangler.jsonc plus Worker secrets (values never in the repo). */
export interface Bindings {
  ASSETS: Fetcher;
  CF_VERSION_METADATA: WorkerVersionMetadata;
  /** Workers VPC service: admin-api behind Cloudflare Tunnel (M06). */
  ADMIN_API: Fetcher;
  LOGIN_LIMITER: RateLimit;
  /** Link to the workflow that starts the admin EC2 instance. */
  START_URL: string;
  /** X-Gateway-Verify value that admin-api requires (M08). */
  GATEWAY_VERIFY_SECRET?: string;
  /** Cloudflare Access application audience tag (optional, with ACCESS_TEAM_DOMAIN). */
  ACCESS_AUD?: string;
  /** Cloudflare Access team domain, e.g. "team.cloudflareaccess.com" (optional). */
  ACCESS_TEAM_DOMAIN?: string;
}

export interface Variables {
  requestId: string;
  /** True when the response came from admin-api, whose own headers are authoritative. */
  proxied: boolean;
}

export interface AppEnv {
  Bindings: Bindings;
  Variables: Variables;
}
