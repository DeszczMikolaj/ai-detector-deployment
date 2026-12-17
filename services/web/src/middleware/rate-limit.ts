import type { MiddlewareHandler } from "hono";
import { logEvent } from "@tai-detektor/worker-shared/log";
import { withinRateLimit } from "@tai-detektor/worker-shared/rate-limit";
import type { AppEnv } from "../env.ts";
import { messages } from "../messages-pl.ts";
import { renderError } from "../views/render.tsx";

export const RETRY_AFTER_SECONDS = 60;

/** 10 evaluations / 60 s / client IP via the EVAL_LIMITER binding (wrangler.jsonc). */
export const evaluationRateLimit: MiddlewareHandler<AppEnv> = async (c, next) => {
  if (!(await withinRateLimit(c.env.EVAL_LIMITER, c.req.raw.headers))) {
    logEvent("rate_limited", { request_id: c.get("requestId") });
    c.header("Retry-After", String(RETRY_AFTER_SECONDS));
    return renderError(c, 429, messages.errors.rateLimited);
  }
  await next();
};
