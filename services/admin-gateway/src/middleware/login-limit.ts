import type { MiddlewareHandler } from "hono";
import { logEvent } from "@tai-detektor/worker-shared/log";
import { withinRateLimit } from "@tai-detektor/worker-shared/rate-limit";
import type { AppEnv } from "../env.ts";
import { messages } from "../messages-pl.ts";
import { renderGatewayPage } from "../views/render.tsx";

export const LOGIN_RETRY_AFTER_SECONDS = 60;

/**
 * 5 login attempts / 60 s / client IP (LOGIN_LIMITER, ADR-0027 pt 3b). admin-api adds
 * its own lockout per (login, IP) — U-07; this limit stops bursts before they reach EC2.
 */
export const loginRateLimit: MiddlewareHandler<AppEnv> = async (c, next) => {
  if (!(await withinRateLimit(c.env.LOGIN_LIMITER, c.req.raw.headers))) {
    logEvent("login_rate_limited", { request_id: c.get("requestId") });
    c.header("Retry-After", String(LOGIN_RETRY_AFTER_SECONDS));
    return renderGatewayPage(c, 429, messages.rateLimited);
  }
  await next();
};
