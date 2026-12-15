import type { MiddlewareHandler } from "hono";
import type { AppEnv } from "../env.ts";
import { SECURITY_HEADERS } from "../security-policy.ts";

/** Security headers and `Cache-Control: no-store` on every response the Worker renders. */
export const securityHeaders: MiddlewareHandler<AppEnv> = async (c, next) => {
  await next();
  for (const [name, value] of Object.entries(SECURITY_HEADERS)) {
    c.res.headers.set(name, value);
  }
  // Pages may carry client text (P11) and results: never stored by browsers or proxies.
  c.res.headers.set("Cache-Control", "no-store");
};
