import type { MiddlewareHandler } from "hono";
import { logEvent } from "@tai-detektor/worker-shared/log";
import { withinRateLimit } from "@tai-detektor/worker-shared/rate-limit";
import type { AppEnv } from "../env.ts";
import { messages } from "../messages-pl.ts";
import { renderGatewayPage } from "../views/render.tsx";

export const LOGIN_RETRY_AFTER_SECONDS = 60;

/**
 * True for /login and for spellings of it that a server might one day treat as the same
 * address: other case, trailing or doubled slashes, path parameters (";a=1"), percent
 * encoding. Spring Security does not process them as a login today (M08), but the limit
 * must not depend on that. The path is only compared; admin-api gets it unchanged.
 */
export function isLoginPath(pathname: string): boolean {
  let path = pathname;
  try {
    path = decodeURIComponent(pathname);
  } catch {
    // Malformed encoding: compare the raw path.
  }
  const segments = path
    .split("/")
    .map((segment) => segment.replace(/;.*$/, "").trim().toLowerCase())
    .filter((segment) => segment !== "");
  return segments.length === 1 && segments[0] === "login";
}

/**
 * 5 login attempts / 60 s / client IP (LOGIN_LIMITER, ADR-0027 pt 3b). admin-api adds
 * its own lockout per (login, IP) — U-07; this limit stops bursts before they reach EC2.
 */
export const loginRateLimit: MiddlewareHandler<AppEnv> = async (c, next) => {
  if (!isLoginPath(new URL(c.req.url).pathname)) return next();
  if (!(await withinRateLimit(c.env.LOGIN_LIMITER, c.req.raw.headers))) {
    logEvent("login_rate_limited", { request_id: c.get("requestId") });
    c.header("Retry-After", String(LOGIN_RETRY_AFTER_SECONDS));
    return renderGatewayPage(c, 429, messages.rateLimited);
  }
  return next();
};
