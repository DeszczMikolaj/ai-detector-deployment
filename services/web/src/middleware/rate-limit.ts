import type { MiddlewareHandler } from "hono";
import type { AppEnv } from "../env.ts";
import { logEvent } from "../log.ts";
import { messages } from "../messages-pl.ts";
import { renderError } from "../views/render.tsx";

export const RETRY_AFTER_SECONDS = 60;

/**
 * 10 evaluations / 60 s / client IP via the EVAL_LIMITER binding (wrangler.jsonc).
 * The IP is used only as the limiter key and is never logged.
 */
export const evaluationRateLimit: MiddlewareHandler<AppEnv> = async (c, next) => {
  const key = c.req.header("CF-Connecting-IP") ?? "unknown";
  const { success } = await c.env.EVAL_LIMITER.limit({ key });
  if (!success) {
    logEvent("rate_limited", { request_id: c.get("requestId") });
    c.header("Retry-After", String(RETRY_AFTER_SECONDS));
    return renderError(c, 429, messages.errors.rateLimited);
  }
  await next();
};
