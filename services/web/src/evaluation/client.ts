import type { EvaluationConfig } from "../config.ts";
import type { EvaluateResponse, Problem } from "./contract.ts";
import { isEvaluateResponse, isProblem } from "./contract.ts";

/** Time budget for POST /evaluate, cold start included (etap IV, UC-K1 step 4). */
export const EVALUATE_TIMEOUT_MS = 28_000;

export type UpstreamErrorReason =
  | "contract_violation"
  | "origin_not_allowed"
  | "invalid_body"
  | "internal"
  | "unexpected_status";

/** Everything POST /evaluate can end with, already classified (etap IV, tab. 11). */
export type EvaluationOutcome =
  | { kind: "ok"; response: EvaluateResponse }
  | { kind: "text_too_long"; charCount: number; maxChars: number }
  | { kind: "text_too_short"; tokenCount: number; minTokens: number }
  | { kind: "text_not_polish"; detectedLanguage: string }
  | { kind: "throttled"; upstreamStatus: 429 }
  | { kind: "upstream_error"; reason: UpstreamErrorReason; upstreamStatus: number }
  | { kind: "unreachable" }
  | { kind: "timeout" };

export interface EvaluateOptions {
  fetcher?: typeof fetch;
  timeoutMs?: number;
}

const PROBLEM_TYPE = "application/problem+json";

async function readJson(res: Response): Promise<unknown> {
  try {
    return await res.json();
  } catch {
    return undefined;
  }
}

function fromProblem(problem: Problem, upstreamStatus: number): EvaluationOutcome {
  switch (problem.code) {
    case "TEXT_TOO_LONG":
      return { kind: "text_too_long", charCount: problem.char_count ?? 0, maxChars: problem.max_chars ?? 20_000 };
    case "TEXT_TOO_SHORT":
      return { kind: "text_too_short", tokenCount: problem.token_count ?? 0, minTokens: problem.min_tokens ?? 300 };
    case "TEXT_NOT_POLISH":
      return { kind: "text_not_polish", detectedLanguage: problem.detected_language ?? "und" };
    case "ORIGIN_NOT_ALLOWED":
      return { kind: "upstream_error", reason: "origin_not_allowed", upstreamStatus };
    case "INVALID_BODY":
      return { kind: "upstream_error", reason: "invalid_body", upstreamStatus };
    case "INTERNAL":
      return { kind: "upstream_error", reason: "internal", upstreamStatus };
  }
}

/**
 * Calls POST /evaluate (contract C1) and classifies the answer. Never throws for
 * network or contract problems; the text travels only in the request body.
 */
export async function evaluate(
  config: EvaluationConfig,
  text: string,
  requestId: string,
  options: EvaluateOptions = {},
): Promise<EvaluationOutcome> {
  const fetcher = options.fetcher ?? fetch;
  let res: Response;
  try {
    res = await fetcher(config.url, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Accept: `application/json, ${PROBLEM_TYPE}`,
        "X-Request-Id": requestId,
        "X-Origin-Verify": config.originVerifySecret,
      },
      body: JSON.stringify({ text }),
      signal: AbortSignal.timeout(options.timeoutMs ?? EVALUATE_TIMEOUT_MS),
    });
  } catch (error) {
    return error instanceof DOMException && error.name === "TimeoutError" ? { kind: "timeout" } : { kind: "unreachable" };
  }

  if (res.status === 200) {
    const body = await readJson(res);
    return isEvaluateResponse(body)
      ? { kind: "ok", response: body }
      : { kind: "upstream_error", reason: "contract_violation", upstreamStatus: 200 };
  }

  if (res.headers.get("Content-Type")?.startsWith(PROBLEM_TYPE)) {
    const body = await readJson(res);
    return isProblem(body)
      ? fromProblem(body, res.status)
      : { kind: "upstream_error", reason: "contract_violation", upstreamStatus: res.status };
  }

  // API Gateway's own answers are not problem+json (contract C2): throttling and 5xx.
  await res.body?.cancel();
  if (res.status === 429) return { kind: "throttled", upstreamStatus: 429 };
  return { kind: "upstream_error", reason: "unexpected_status", upstreamStatus: res.status };
}
