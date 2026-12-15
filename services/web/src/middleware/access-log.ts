import type { MiddlewareHandler } from "hono";
import { routePath } from "hono/route";
import type { AppEnv } from "../env.ts";
import { logEvent } from "../log.ts";

/**
 * One JSON line per request. Logs the matched route pattern (e.g. "/analyze"), never
 * the raw URL: a query string could carry client text (ADR-0006).
 */
export const accessLog: MiddlewareHandler<AppEnv> = async (c, next) => {
  const started = Date.now();
  await next();
  const route = routePath(c, -1);
  const status = c.res.status;
  logEvent("request", {
    level: status >= 500 ? "error" : "info",
    request_id: c.get("requestId"),
    method: c.req.method,
    // Only the global middleware matched: no route exists for this path.
    route: route === "*" || route === "/*" ? "unmatched" : route,
    status,
    duration_ms: Date.now() - started,
  });
};
