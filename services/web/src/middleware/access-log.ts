import type { MiddlewareHandler } from "hono";
import { routePath } from "hono/route";
import { logRequest } from "@tai-detektor/worker-shared/access-log";
import type { AppEnv } from "../env.ts";

/** One JSON line per request with the matched route pattern, never the raw URL (ADR-0006). */
export const accessLog: MiddlewareHandler<AppEnv> = async (c, next) => {
  const started = Date.now();
  await next();
  logRequest({
    requestId: c.get("requestId"),
    clientRequestId: c.get("clientRequestId"),
    method: c.req.method,
    route: routePath(c, -1),
    status: c.res.status,
    durationMs: Date.now() - started,
  });
};
