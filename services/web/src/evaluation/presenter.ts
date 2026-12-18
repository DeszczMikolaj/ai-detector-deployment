import { FEATURE_SCHEMA_VERSION, featureDictionaryV2 } from "../lib/feature-dictionary.v2.ts";
import type { FeatureEntry, Gender, ValueFormat } from "../lib/feature-dictionary.v2.ts";
import { messages } from "../messages-pl.ts";
import type { EvaluateResponse, OodFeature, TopFeature } from "./contract.ts";

// Pure presentation of an evaluate-response: number formats, wording and the explanation
// sentences of Confluence FE-08. Nothing here decides the category: it always comes from
// document.category, and the thresholds are only drawn on the scale, never compared with
// the score. The percentile and |SHAP| bands below describe the explanation, not the verdict.

const NBSP = " ";
const MINUS = "−";
const r = messages.result;

// Number#toLocaleString builds a new Intl.NumberFormat on every call (~0.13 ms in workerd);
// a result has dozens of numbers, so one formatter per digit count keeps the render within
// the CPU budget of the free Workers plan.
const formatters = new Map<number, Intl.NumberFormat>();
function formatter(digits: number): Intl.NumberFormat {
  let found = formatters.get(digits);
  if (!found) {
    found = new Intl.NumberFormat("pl-PL", { minimumFractionDigits: digits, maximumFractionDigits: digits });
    formatters.set(digits, found);
  }
  return found;
}

/** pl-PL decimal comma, NBSP grouping from 10 000, typographic minus. */
export function formatDecimal(value: number, digits: number): string {
  const text = formatter(digits).format(value);
  return text.startsWith("-") ? `${MINUS}${text.slice(1)}` : text;
}

/** Contribution with an explicit sign: "+0,28", "−0,38". */
export function formatSigned(value: number, digits = 2): string {
  const text = formatDecimal(value, digits);
  return text.startsWith(MINUS) ? text : `+${text}`;
}

/**
 * Score or probability with two decimals; extremes as "< 0,01" and "> 0,99", never
 * "0,00" or "1,00" (system-projektowy.md, „Pisanie interfejsu”).
 */
export function formatProbability(p: number): string {
  const rounded = Math.round(p * 100) / 100;
  if (rounded <= 0) return `<${NBSP}0,01`;
  if (rounded >= 1) return `>${NBSP}0,99`;
  return formatDecimal(rounded, 2);
}

/** Index into a [1, 2-4, other] noun triple for a non-negative integer. */
function pluralIndex(n: number): 0 | 1 | 2 {
  if (n === 1) return 0;
  const tens = n % 100;
  const units = n % 10;
  return units >= 2 && units <= 4 && (tens < 12 || tens > 14) ? 1 : 2;
}

/** "1 token", "3 tokeny", "1243 tokenów" with the number formatted pl-PL. */
export function countOf(n: number, noun: keyof typeof r.nouns): string {
  return `${formatDecimal(n, 0)}${NBSP}${r.nouns[noun][pluralIndex(n)]}`;
}

export function formatValue(value: number, format: ValueFormat): string {
  switch (format.kind) {
    case "integer":
      return formatDecimal(Math.round(value), 0);
    case "percent":
      return `${formatDecimal(value * 100, format.digits)}${NBSP}%`;
    case "number":
      return formatDecimal(value, format.digits);
    case "chars": {
      // Fractions take the genitive singular ("5,3 znaku"); integers agree with the numeral.
      if (format.digits > 0) return `${formatDecimal(value, format.digits)}${NBSP}${r.charFraction}`;
      const whole = Math.round(value);
      return `${formatDecimal(whole, 0)}${NBSP}${r.nouns.char[pluralIndex(Math.abs(whole))]}`;
    }
  }
}

/** The number of formatValue without its unit, for the lower end of a range ("8–21 znaków"). */
export function formatBare(value: number, format: ValueFormat): string {
  switch (format.kind) {
    case "integer":
      return formatDecimal(Math.round(value), 0);
    case "percent":
      return formatDecimal(value * 100, format.digits);
    case "number":
    case "chars":
      return formatDecimal(format.digits > 0 ? value : Math.round(value), format.digits);
  }
}

/** FE-08: percentile ≤ 5, ≤ 25, < 75, < 95, ≥ 95 → five level words. */
export function levelIndex(percentile: number): 0 | 1 | 2 | 3 | 4 {
  if (percentile <= 5) return 0;
  if (percentile <= 25) return 1;
  if (percentile < 75) return 2;
  if (percentile < 95) return 3;
  return 4;
}

export type Strength = keyof typeof r.shap.strength;
export type Direction = keyof typeof r.shap.direction;

/** FE-08: |SHAP| in log-odds ≥ 0.75 strong, ≥ 0.25 moderate, otherwise weak. */
export function strengthOf(shap: number): Strength {
  const magnitude = Math.abs(shap);
  if (magnitude >= 0.75) return "strong";
  if (magnitude >= 0.25) return "moderate";
  return "weak";
}

/** Positive SHAP pushes towards AI (contract C1, Explanation.top_features[].shap). */
export function directionOf(shap: number): Direction {
  if (shap > 0) return "ai";
  if (shap < 0) return "human";
  return "none";
}

/** The dictionary for a feature schema version; undefined for versions the Worker does not know. */
export function dictionaryFor(featureSchemaVersion: string): Readonly<Record<string, FeatureEntry>> | undefined {
  return featureSchemaVersion === FEATURE_SCHEMA_VERSION ? featureDictionaryV2 : undefined;
}

function lookup(dictionary: Readonly<Record<string, FeatureEntry>> | undefined, name: string): FeatureEntry | undefined {
  // Object.hasOwn: names such as "constructor" match the contract pattern too.
  return dictionary && Object.hasOwn(dictionary, name) ? dictionary[name] : undefined;
}

function levelWord(entry: FeatureEntry | undefined, percentile: number, fallbackGender: Gender = "m"): string {
  const index = levelIndex(percentile);
  return entry?.levels?.[index] ?? r.shap.levels[entry?.gender ?? fallbackGender][index];
}

const capitalize = (text: string) => text.charAt(0).toLocaleUpperCase("pl-PL") + text.slice(1);

/** Fallback format for a feature missing from the dictionary (tolerant reader). */
const UNKNOWN_FORMAT: ValueFormat = { kind: "number", digits: 2 };

export interface ShapRow {
  name: string;
  /** "Niska zmienność długości zdań" (FE-08: "{Poziom} {etykieta}"). */
  phrase: string;
  direction: Direction;
  directionText: string;
  strengthText: string;
  valueText: string;
  percentileText: string;
  description: string | undefined;
  /** |shap| relative to the largest |shap| of the five, 0-1, for the bar width. */
  share: number;
}

export function presentShap(response: EvaluateResponse): ShapRow[] {
  const dictionary = dictionaryFor(response.model.feature_schema_version);
  const features: TopFeature[] = response.explanation.top_features;
  const largest = Math.max(...features.map((f) => Math.abs(f.shap)));
  // Order as sent: the contract guarantees |shap| descending (I7); re-sorting would hide a producer bug.
  return features.map((feature) => {
    const entry = lookup(dictionary, feature.name);
    const direction = directionOf(feature.shap);
    const level = levelWord(entry, feature.percentile);
    return {
      name: feature.name,
      phrase: entry ? capitalize(`${level} ${entry.label}`) : r.shap.unknownFeature(feature.name, level),
      direction,
      directionText: r.shap.direction[direction],
      strengthText: r.shap.strength[strengthOf(feature.shap)],
      valueText: formatValue(feature.value, entry?.format ?? UNKNOWN_FORMAT),
      percentileText: r.shap.percentile(feature.percentile),
      description: entry?.description,
      share: largest > 0 ? Math.abs(feature.shap) / largest : 0,
    };
  });
}

export interface OodRow {
  name: string;
  label: string;
  valueText: string;
  rangeText: string;
  sideText: string;
}

export function presentOod(response: EvaluateResponse): OodRow[] {
  const dictionary = dictionaryFor(response.model.feature_schema_version);
  return response.document.ood_features.map((feature: OodFeature) => {
    const entry = lookup(dictionary, feature.name);
    const format = entry?.format ?? UNKNOWN_FORMAT;
    let sideText: string = r.flags.inside;
    if (feature.value > feature.p99) sideText = r.flags.above;
    else if (feature.value < feature.p1) sideText = r.flags.below;
    return {
      name: feature.name,
      label: entry ? capitalize(entry.label) : feature.name,
      valueText: formatValue(feature.value, format),
      rangeText: `${formatBare(feature.p1, format)}–${formatValue(feature.p99, format)}`,
      sideText,
    };
  });
}

export interface ScoreView {
  label: string;
  value: string;
  /** "P(AI)" for calibrated models only. */
  unit: string | undefined;
  note: string | undefined;
}

/** U-19: "wynik modelu" instead of "prawdopodobieństwo" when calibrated = false. */
export function presentScore(response: EvaluateResponse): ScoreView {
  const value = formatProbability(response.document.ai_probability);
  return response.model.calibration.calibrated
    ? { label: r.score.calibratedLabel, value, unit: r.score.calibratedUnit, note: undefined }
    : { label: r.score.uncalibratedLabel, value, unit: undefined, note: r.score.uncalibratedNote };
}
