import type { MiddlewareHandler } from "hono";
import { bodyLimit } from "hono/body-limit";
import type { AppEnv } from "../env.ts";
import { messages } from "../messages-pl.ts";
import { renderError } from "../views/render.tsx";

/**
 * Byte cap checked before the body is parsed. 20 000 code points (contract C1) in
 * application/x-www-form-urlencoded take up to 12 bytes each (a 4-byte UTF-8 character
 * becomes 4 percent-escapes), so 256 KiB covers any valid text with headroom. The exact
 * code-point limit is checked by the evaluation handler (P11).
 */
export const MAX_BODY_BYTES = 256 * 1024;

export const evaluationBodyLimit: MiddlewareHandler<AppEnv> = (c, next) =>
  bodyLimit({
    maxSize: MAX_BODY_BYTES,
    // Closure over the typed context keeps renderError's AppEnv typing without a cast.
    onError: () => renderError(c, 413, messages.errors.tooLarge),
  })(c, next);
