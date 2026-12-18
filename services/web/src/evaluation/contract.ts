import { Validator } from "@cfworker/json-schema";
import problemSchema from "../../../../contracts/inference/problem.v1.schema.json";
import responseSchema from "../../../../contracts/inference/evaluate-response.v1.schema.json";

// Contracts C1/C2 are imported from contracts/: one source for producer and consumer
// tests, no copy in the Worker. Validation follows the open model (tolerant reader):
// unknown fields are allowed by the schemas and ignored here.

export type Category = "human_style" | "ambiguous" | "ai_style";
export type EvalMode = "whole" | "windows";

/** The part of an evaluate-response v1.x that the Worker reads (validated by the schema first). */
export interface EvaluateResponse {
  schema_version: string;
  request_id: string;
  model: {
    version: string;
    calibration: { calibrated: boolean; method: string };
    thresholds: { human_max: number; ai_min: number };
  };
  document: {
    mode: EvalMode;
    token_count: number;
    char_count: number;
    ai_probability: number;
    category: Category;
    out_of_distribution: boolean;
  };
  timing: { processing_ms: number; cold_start: boolean };
}

export type ProblemCode =
  | "INVALID_BODY"
  | "ORIGIN_NOT_ALLOWED"
  | "TEXT_TOO_LONG"
  | "TEXT_TOO_SHORT"
  | "TEXT_NOT_POLISH"
  | "INTERNAL";

export interface Problem {
  status: number;
  code: ProblemCode;
  request_id: string;
  token_count?: number;
  min_tokens?: number;
  char_count?: number;
  max_chars?: number;
  detected_language?: string;
}

// shortCircuit = true: stop at the first error; the Worker needs only valid / invalid.
const responseValidator = new Validator(responseSchema as object, "2020-12", true);
const problemValidator = new Validator(problemSchema as object, "2020-12", true);

/** The validator expects JSON values; undefined (unparseable body) is simply invalid. */
function isObject(value: unknown): value is object {
  return typeof value === "object" && value !== null;
}

export function isEvaluateResponse(value: unknown): value is EvaluateResponse {
  return isObject(value) && responseValidator.validate(value).valid;
}

export function isProblem(value: unknown): value is Problem {
  return isObject(value) && problemValidator.validate(value).valid;
}
