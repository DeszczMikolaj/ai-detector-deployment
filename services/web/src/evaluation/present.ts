import type { ContentfulStatusCode } from "hono/utils/http-status";
import type { ErrorMessage } from "../messages-pl.ts";
import { messages } from "../messages-pl.ts";
import type { EvaluationOutcome } from "./client.ts";

/** How the Worker answers one outcome (etap IV, tab. 11; decisions in the P11 plan). */
export interface Presentation {
  status: ContentfulStatusCode;
  /** Short machine label for the log. */
  outcome: string;
  /** Error to show; absent for a successful evaluation. */
  error?: ErrorMessage;
  retryAfterSeconds?: number;
  /** Errors the user cannot fix (configuration, contract, upstream bugs). */
  logLevel: "info" | "error";
}

/** API Gateway throttling has no Retry-After; tab. 11 asks the user to retry in 30 s. */
export const THROTTLED_RETRY_AFTER_SECONDS = 30;

export function present(outcome: EvaluationOutcome): Presentation {
  const e = messages.errors;
  switch (outcome.kind) {
    case "ok":
      return { status: 200, outcome: "ok", logLevel: "info" };
    case "text_too_long":
      // The Worker already rejects > 20 000 code points; this is the service's own count.
      return { status: 413, outcome: "text_too_long", error: e.textTooLong(outcome.charCount, outcome.maxChars), logLevel: "info" };
    case "text_too_short":
      return {
        status: 422,
        outcome: "text_too_short",
        error: e.textTooShort(outcome.tokenCount, outcome.minTokens),
        logLevel: "info",
      };
    case "text_not_polish":
      return { status: 422, outcome: "text_not_polish", error: e.notPolish, logLevel: "info" };
    case "throttled":
      return {
        status: 429,
        outcome: "throttled",
        error: e.throttled,
        retryAfterSeconds: THROTTLED_RETRY_AFTER_SECONDS,
        logLevel: "info",
      };
    case "upstream_error":
      return { status: 502, outcome: outcome.reason, error: e.badGateway, logLevel: "error" };
    case "unreachable":
      return { status: 503, outcome: "unreachable", error: e.unreachable, logLevel: "error" };
    case "timeout":
      return { status: 504, outcome: "timeout", error: e.timeout, logLevel: "info" };
  }
}
