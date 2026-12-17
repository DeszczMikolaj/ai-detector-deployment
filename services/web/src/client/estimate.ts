// Pure logic of the browser pre-check (etap IV, UC-K1 step 2). No DOM, no constants:
// limits come from data-* attributes rendered by the Worker. Tested in workerd; the DOM
// wiring in progressive.ts is covered by the end-to-end tests (Z04).

/**
 * Approximates spaCy's tokenizer: numbers with decimal separators ("3,14"), words
 * (inner hyphens and apostrophes kept, as in "biało-czerwony") and every punctuation
 * mark as a separate token.
 * Whitespace is not a token, matching document.token_count of contract C1.
 */
const TOKEN = /\p{N}+(?:[.,]\p{N}+)+|[\p{L}\p{N}]+(?:[-'’][\p{L}\p{N}]+)*|[^\s\p{L}\p{N}]/gu;

export function estimateTokens(text: string): number {
  return text.match(TOKEN)?.length ?? 0;
}

/** Length in Unicode code points, as len() in Python (AGENTS.md rule 6). */
export function codePoints(text: string): number {
  // Code points are the contract unit (Python len), not graphemes: spreading is intended.
  // eslint-disable-next-line @typescript-eslint/no-misused-spread
  return [...text].length;
}

export interface Limits {
  minTokens: number;
  targetTokens: number;
  maxChars: number;
}

export type Readiness =
  | { state: "empty" }
  | { state: "short"; tokens: number; missing: number }
  | { state: "long"; chars: number; over: number }
  | { state: "ready"; tokens: number };

export function readiness(text: string, limits: Limits): Readiness {
  const chars = codePoints(text);
  if (chars > limits.maxChars) return { state: "long", chars, over: chars - limits.maxChars };
  if (text.trim() === "") return { state: "empty" };
  const tokens = estimateTokens(text);
  if (tokens < limits.minTokens) return { state: "short", tokens, missing: Math.max(limits.targetTokens - tokens, 1) };
  return { state: "ready", tokens };
}

/** Fills "{name}" placeholders of a catalogue template. Unknown names stay visible. */
export function fill(template: string, values: Readonly<Record<string, number>>): string {
  return template.replace(/\{(\w+)\}/g, (match, name: string) => {
    const value = values[name];
    return value === undefined ? match : value.toLocaleString("pl-PL");
  });
}

/** Status line for the form; the button is enabled only when `ready` is true. */
export function describe(
  r: Readiness,
  limits: Limits,
  templates: { empty: string; short: string; long: string; ready: string },
): { ready: boolean; message: string } {
  switch (r.state) {
    case "empty":
      return { ready: false, message: templates.empty };
    case "short":
      return { ready: false, message: fill(templates.short, { tokens: r.tokens, missing: r.missing, target: limits.targetTokens }) };
    case "long":
      return { ready: false, message: fill(templates.long, { chars: r.chars, over: r.over, max: limits.maxChars }) };
    case "ready":
      return { ready: true, message: fill(templates.ready, { tokens: r.tokens }) };
  }
}
