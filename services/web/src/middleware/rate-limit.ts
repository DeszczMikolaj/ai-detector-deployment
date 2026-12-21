import type { MiddlewareHandler } from "hono";
import { logEvent } from "@tai-detektor/worker-shared/log";
import { withinRateLimit } from "@tai-detektor/worker-shared/rate-limit";
import type { AppEnv } from "../env.ts";
import { messages } from "../messages-pl.ts";
import { formText, isHtmx, respondEvaluationError } from "../views/respond.tsx";

export const RETRY_AFTER_SECONDS = 60;

/** 10 evaluations / 60 s / client IP via the EVAL_LIMITER binding (wrangler.jsonc). */
export const evaluationRateLimit: MiddlewareHandler<AppEnv> = async (c, next) => {
  if (!(await withinRateLimit(c.env.EVAL_LIMITER, c.req.raw.headers))) {
    logEvent("rate_limited", { request_id: c.get("requestId") });
    c.header("Retry-After", String(RETRY_AFTER_SECONDS));
    // Without JS the page is rebuilt, so the text is read back into the form (tab. 11).
    const text = isHtmx(c) ? "" : await formText(c);
    return respondEvaluationError(c, 429, messages.errors.rateLimited, text);
  }
  await next();
};
