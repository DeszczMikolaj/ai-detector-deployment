import type { MiddlewareHandler } from "hono";
import { acceptClientRequestId, uuidv7 } from "@tai-detektor/worker-shared/request-id";
import type { AppEnv } from "../env.ts";

/**
 * D2 (megaprompt §10, 14.12.2026): the Worker always uses its own UUIDv7. It is sent to
 * POST /evaluate (contract C1 requires UUIDv7) and returned in X-Request-Id. A valid
 * client UUID is kept only as `clientRequestId` for the access log.
 */
export const requestId: MiddlewareHandler<AppEnv> = async (c, next) => {
  const id = uuidv7();
  c.set("requestId", id);
  c.set("clientRequestId", acceptClientRequestId(c.req.header("X-Request-Id")));
  await next();
  c.res.headers.set("X-Request-Id", id);
};
