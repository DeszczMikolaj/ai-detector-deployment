/// <reference types="vite/client" />
import { describe, expect, it } from "vitest";
import type { EvaluateResponse } from "../src/evaluation/contract.ts";
import {
  countOf,
  directionOf,
  formatDecimal,
  formatProbability,
  formatSigned,
  formatBare,
  formatValue,
  levelIndex,
  presentOod,
  presentScore,
  presentShap,
  strengthOf,
} from "../src/evaluation/presenter.ts";

const FIXTURES = import.meta.glob<EvaluateResponse>("../../../contracts/inference/fixtures/ok-*.json", { eager: true, import: "default" });
function fixture(name: string): EvaluateResponse {
  const entry = Object.entries(FIXTURES).find(([path]) => path.endsWith(`/${name}.json`));
  if (!entry) throw new Error(`missing fixture ${name}`);
  return structuredClone(entry[1]);
}

const NBSP = " ";

describe("number formats", () => {
  it("uses the decimal comma, NBSP grouping and a typographic minus", () => {
    expect(formatDecimal(0.841, 2)).toBe("0,84");
    expect(formatDecimal(20000, 0)).toBe(`20${NBSP}000`);
    expect(formatDecimal(-1.05, 2)).toBe("−1,05");
    expect(formatSigned(0.28)).toBe("+0,28");
    expect(formatSigned(-0.38)).toBe("−0,38");
  });

  it.each([
    [0, `<${NBSP}0,01`],
    [0.004, `<${NBSP}0,01`],
    [0.005, "0,01"],
    [0.5, "0,50"],
    [0.8413, "0,84"],
    [0.994, "0,99"],
    [0.996, `>${NBSP}0,99`],
    [1, `>${NBSP}0,99`],
  ])("probability %s → %s, never 0,00 or 1,00", (p, text) => {
    expect(formatProbability(p)).toBe(text);
  });

  it.each([
    [1, "1 token"],
    [3, "3 tokeny"],
    [12, "12 tokenów"],
    [22, "22 tokeny"],
    [1243, "1243 tokeny"],
    [1245, "1245 tokenów"],
    [113, "113 tokenów"],
  ])("agrees the noun with %s", (n, text) => {
    expect(countOf(n, "token").replace(NBSP, " ")).toBe(text);
  });

  it("formats feature values by kind", () => {
    expect(formatValue(0.31, { kind: "percent", digits: 1 })).toBe(`31,0${NBSP}%`);
    expect(formatValue(21.43, { kind: "chars", digits: 0 })).toBe(`21${NBSP}znaków`);
    expect(formatValue(2.4, { kind: "chars", digits: 0 })).toBe(`2${NBSP}znaki`);
    expect(formatValue(1, { kind: "chars", digits: 0 })).toBe(`1${NBSP}znak`);
    expect(formatValue(5.27, { kind: "chars", digits: 1 })).toBe(`5,3${NBSP}znaku`);
    expect(formatValue(412.6, { kind: "integer" })).toBe("413");
    expect(formatValue(0.0031, { kind: "number", digits: 3 })).toBe("0,003");
    expect(formatBare(0.3104, { kind: "percent", digits: 1 })).toBe("31,0");
    expect(formatBare(7.9, { kind: "chars", digits: 0 })).toBe("8");
    expect(formatBare(5.27, { kind: "chars", digits: 1 })).toBe("5,3");
    expect(formatBare(412.6, { kind: "integer" })).toBe("413");
  });
});

describe("explanation bands (Confluence FE-08)", () => {
  it.each([
    [0, 0],
    [5, 0],
    [6, 1],
    [25, 1],
    [26, 2],
    [74, 2],
    [75, 3],
    [94, 3],
    [95, 4],
    [100, 4],
  ])("percentile %s → level %s", (p, level) => {
    expect(levelIndex(p)).toBe(level);
  });

  it.each([
    [0.75, "strong"],
    [-0.9, "strong"],
    [0.749, "moderate"],
    [0.25, "moderate"],
    [-0.249, "weak"],
    [0, "weak"],
  ])("|SHAP| %s → %s", (shap, strength) => {
    expect(strengthOf(shap)).toBe(strength);
  });

  it("reads the direction from the sign", () => {
    expect(directionOf(0.1)).toBe("ai");
    expect(directionOf(-0.1)).toBe("human");
    expect(directionOf(0)).toBe("none");
  });
});

describe("presentShap", () => {
  it("builds FE-08 sentences in the order sent by the service", () => {
    const rows = presentShap(fixture("ok-windows-ai-ood"));
    expect(rows.map((r) => r.name)).toEqual(["MSE_Entropy_Variance", "Avg_Sent_Len", "RQA_Determinism", "Var_Sent_Len", "Noun_Ratio"]);
    expect(rows[0]).toMatchObject({
      phrase: "Bardzo niska zmienność lokalnej entropii słownictwa",
      direction: "ai",
      directionText: "przemawia za AI",
      strengthText: "silnie",
      percentileText: "0. percentyl tekstów treningowych",
      share: 1,
    });
    expect(rows[3]).toMatchObject({ phrase: "Typowa zmienność długości zdań", direction: "human", strengthText: "umiarkowanie" });
    expect(rows[4]).toMatchObject({ phrase: "Wysoki udział rzeczowników", valueText: `31,0${NBSP}%`, strengthText: "słabo" });
  });

  it("does not re-sort: a producer breaking I7 stays visible", () => {
    const response = fixture("ok-windows-ai-ood");
    response.explanation.top_features.reverse();
    expect(presentShap(response)[0]?.name).toBe("Noun_Ratio");
  });

  it("uses own level words for the Zipf slope", () => {
    const response = fixture("ok-whole-ai");
    response.explanation.top_features[0] = { name: "Zipf_Slope", value: -1.21, shap: 0.4, percentile: 3 };
    expect(presentShap(response)[0]?.phrase).toBe("Bardzo strome nachylenie krzywej Zipfa");
  });

  it("falls back to the raw name for unknown features and schema versions", () => {
    const response = fixture("ok-whole-ai");
    response.explanation.top_features[0] = { name: "constructor", value: 1.5, shap: 0.4, percentile: 80 };
    expect(presentShap(response)[0]).toMatchObject({ phrase: "Cecha constructor: poziom wysoki", valueText: "1,50", description: undefined });

    response.model.feature_schema_version = "3";
    expect(presentShap(response)[1]?.phrase).toMatch(/^Cecha [A-Za-z_]+: poziom /);
  });

  it("handles five zero contributions without dividing by zero", () => {
    const response = fixture("ok-whole-ai");
    for (const f of response.explanation.top_features) f.shap = 0;
    expect(presentShap(response).every((r) => r.share === 0 && r.direction === "none")).toBe(true);
  });
});

describe("presentOod", () => {
  it("names the features and their side of the training range", () => {
    const response = fixture("ok-windows-ai-ood");
    const sentenceLength = response.document.ood_features.find((f) => f.name === "Avg_Sent_Len");
    if (!sentenceLength) throw new Error("fixture without Avg_Sent_Len");
    // Own numbers in characters, so the test does not depend on the fixture's illustrative values.
    Object.assign(sentenceLength, { value: 134.67, p1: 49.6, p99: 129.4 });
    const rows = presentOod(response);
    expect(rows).toHaveLength(3);
    expect(rows[0]).toMatchObject({ label: "Zmienność lokalnej entropii słownictwa", sideText: "poniżej typowego zakresu" });
    expect(rows[1]).toMatchObject({ label: "Średnia długość zdania", sideText: "powyżej typowego zakresu" });
    expect(rows[1]?.rangeText).toBe(`50–129${NBSP}znaków`);
    expect(rows[0]?.rangeText).toBe("0,005–0,041");
  });

  it("keeps unknown names and in-range values readable", () => {
    const response = fixture("ok-windows-ai-ood");
    response.document.ood_features = [{ name: "Future_Feature", value: 1, p1: 0, p99: 2 }];
    expect(presentOod(response)[0]).toMatchObject({ label: "Future_Feature", sideText: "w typowym zakresie" });
  });
});

describe("presentScore (U-19)", () => {
  it("calls a calibrated score a probability with the P(AI) unit", () => {
    expect(presentScore(fixture("ok-whole-ai"))).toMatchObject({ label: "Prawdopodobieństwo stylu AI", unit: "P(AI)", note: undefined });
  });

  it("calls an uncalibrated score a model score, without a unit", () => {
    const score = presentScore(fixture("ok-uncalibrated"));
    expect(score.label).toBe("Wynik modelu");
    expect(score.unit).toBeUndefined();
    expect(score.note).toMatch(/nie jest prawdopodobieństwem/);
  });
});
