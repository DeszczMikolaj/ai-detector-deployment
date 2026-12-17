/** The part of the Workers Rate Limiting binding that the panels use. */
export interface RateLimiter {
  limit(options: { key: string }): Promise<{ success: boolean }>;
}

/** Shared bucket for requests without CF-Connecting-IP (never the case on Cloudflare). */
export const UNKNOWN_CLIENT = "unknown";

/**
 * True when the client IP is still within its limit. The IP is used only as the
 * limiter key and is never logged (ADR-0006).
 */
export async function withinRateLimit(limiter: RateLimiter, headers: Headers): Promise<boolean> {
  const key = headers.get("CF-Connecting-IP") ?? UNKNOWN_CLIENT;
  const { success } = await limiter.limit({ key });
  return success;
}
