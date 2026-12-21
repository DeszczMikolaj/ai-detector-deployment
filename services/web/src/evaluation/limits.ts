/**
 * Input limits of the client panel. MAX_TEXT_CHARS is contract C1 (maxLength, code
 * points). The token values only drive the browser pre-check of etap IV (UC-K1 2a):
 * the exact count and the 300-token rule belong to the evaluation service (422).
 */
export const MAX_TEXT_CHARS = 20_000;
/** Browser estimate below this keeps the button disabled (300 minus a 10 % margin). */
export const MIN_ESTIMATED_TOKENS = 270;
/** Service minimum quoted to the user ("ile tokenów brakuje do 300", tab. 11). */
export const TARGET_TOKENS = 300;

/** One implementation for the Worker and the browser pre-check. */
export { codePoints as codePointLength } from "../client/estimate.ts";
