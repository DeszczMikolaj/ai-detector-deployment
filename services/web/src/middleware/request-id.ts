import type { MiddlewareHandler } from "hono";
import { resolveRequestId } from "@tai-detektor/worker-shared/request-id";
import type { AppEnv } from "../env.ts";

/** Canonical client UUID or a fresh UUIDv7, echoed in X-Request-Id on every response. */
export const requestId: MiddlewareHandler<AppEnv> = async (c, next) => {
  const id = resolveRequestId(c.req.header("X-Request-Id"));
  c.set("requestId", id);
  await next();
  c.res.headers.set("X-Request-Id", id);
};
