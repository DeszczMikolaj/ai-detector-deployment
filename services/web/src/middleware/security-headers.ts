import type { MiddlewareHandler } from "hono";
import { applySecurityHeaders, NO_STORE } from "@tai-detektor/worker-shared/security-policy";
import type { AppEnv } from "../env.ts";

/** Security headers and `Cache-Control: no-store` on every response the Worker renders. */
export const securityHeaders: MiddlewareHandler<AppEnv> = async (c, next) => {
  await next();
  applySecurityHeaders(c.res.headers, "overwrite");
  c.res.headers.set("Cache-Control", NO_STORE);
};
