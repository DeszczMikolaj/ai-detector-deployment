import type { MiddlewareHandler } from "hono";
import { routePath } from "hono/route";
import { logRequest } from "@tai-detektor/worker-shared/access-log";
import { resolveRequestId } from "@tai-detektor/worker-shared/request-id";
import { applySecurityHeaders, NO_STORE } from "@tai-detektor/worker-shared/security-policy";
import type { AppEnv } from "../env.ts";

/**
 * Request id, security headers and the access log in one wrapper, outermost so it also
 * covers errors. Pages the gateway renders get the full policy and no-store; responses
 * from admin-api keep Spring Security's headers and only get the ones it did not send.
 */
export const observability: MiddlewareHandler<AppEnv> = async (c, next) => {
  const started = Date.now();
  const id = resolveRequestId(c.req.header("X-Request-Id"));
  c.set("requestId", id);
  c.set("proxied", false);
  await next();

  const headers = c.res.headers;
  if (c.get("proxied")) {
    applySecurityHeaders(headers, "fill-missing");
    if (!headers.has("Cache-Control")) headers.set("Cache-Control", NO_STORE);
  } else {
    applySecurityHeaders(headers, "overwrite");
    headers.set("Cache-Control", NO_STORE);
  }
  headers.set("X-Request-Id", id);

  // Pattern of the handler that answered. Every path admin-api serves matches the
  // catch-all, logged as "proxy" - never the URL, which may carry search terms.
  const route = routePath(c);
  logRequest({
    requestId: id,
    method: c.req.method,
    route: route === "*" || route === "/*" ? "proxy" : route,
    status: c.res.status,
    durationMs: Date.now() - started,
  });
};
