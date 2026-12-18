import type { MiddlewareHandler } from "hono";
import { bodyLimit } from "hono/body-limit";
import type { AppEnv } from "../env.ts";
import { messages } from "../messages-pl.ts";
import { respondEvaluationError } from "../views/respond.tsx";

/**
 * Byte cap checked before the body is parsed. 20 000 code points (contract C1) in
 * application/x-www-form-urlencoded take up to 12 bytes each (a 4-byte UTF-8 character
 * becomes 4 percent-escapes), so 256 KiB covers any valid text with headroom. The exact
 * code-point limit is checked by the /analyze handler.
 */
export const MAX_BODY_BYTES = 256 * 1024;

export const evaluationBodyLimit: MiddlewareHandler<AppEnv> = (c, next) =>
  bodyLimit({
    maxSize: MAX_BODY_BYTES,
    // The body is not read, so it cannot be echoed back into the form.
    onError: () => respondEvaluationError(c, 413, messages.errors.tooLarge, ""),
  })(c, next);
