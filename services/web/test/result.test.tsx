/// <reference types="vite/client" />
import { describe, expect, it } from "vitest";
import type { EvaluateResponse } from "../src/evaluation/contract.ts";
import { isEvaluateResponse } from "../src/evaluation/contract.ts";
import { EvaluationResult } from "../src/views/evaluation.tsx";

const FIXTURES = import.meta.glob<EvaluateResponse>("../../../contracts/inference/fixtures/ok-*.json", { eager: true, import: "default" });
const OK_FIXTURES = Object.keys(FIXTURES).map((path) => /([^/]+)\.json$/.exec(path)?.[1] ?? path);
function fixture(name: string): EvaluateResponse {
  const entry = Object.entries(FIXTURES).find(([path]) => path.endsWith(`/${name}.json`));
  if (!entry) throw new Error(`missing fixture ${name}`);
  return structuredClone(entry[1]);
}

const REQUEST_ID = "0193f2c4-7b1e-7c3a-9d2e-5f1a2b3c4d99";
/** Hono JSX gives HtmlEscapedString (a String) or a Promise for async components; ours is sync. */
function render(response: EvaluateResponse): string {
  const element = <EvaluationResult response={response} requestId={REQUEST_ID} />;
  if (element instanceof Promise) throw new Error("EvaluationResult must render synchronously");
  return element.toString();
}
const count = (html: string, needle: string) => html.split(needle).length - 1;

describe("EvaluationResult on every ok-* fixture", () => {
  it("covers the five ok fixtures", () => {
    expect(OK_FIXTURES.sort()).toEqual(["ok-uncalibrated", "ok-whole-ai", "ok-whole-ambiguous", "ok-whole-human", "ok-windows-ai-ood"]);
  });

  it.each(OK_FIXTURES)("%s renders verdict, scale, five SHAP rows, disclaimer and collapsed details", (name) => {
    const response = fixture(name);
    const html = render(response);
    expect(html).toContain(`data-category="${response.document.category}"`);
    // The scale draws the thresholds of this response, not constants of the Worker.
    expect(html).toContain(`data-human-max="${String(response.model.thresholds.human_max)}"`);
    expect(html).toContain(`data-ai-min="${String(response.model.thresholds.ai_min)}"`);
    expect(html).toContain('role="img"');
    expect(html).toContain('<title id="scale-title">');
    expect(html).toContain('<desc id="scale-desc">');
    expect(count(html, "data-feature=")).toBeGreaterThanOrEqual(5);
    expect(count(html, '<li class="flex flex-col gap-1 border-b')).toBe(5);
    expect(html).toContain("data-disclaimer");
    expect(html).toMatch(/<details class="border-t[^"]*" data-tech-details/);
    expect(html).not.toMatch(/<details[^>]*\sopen/);
    expect(html).not.toMatch(/\b[01],00\b/);
    expect(html).toContain(REQUEST_ID);
  });

  it("writes 'wynik modelu' without the P(AI) unit for an uncalibrated model (U-19)", () => {
    const html = render(fixture("ok-uncalibrated"));
    expect(html).toContain("Wynik modelu");
    expect(html).not.toContain("P(AI)");
    expect(html).not.toContain("Prawdopodobieństwo stylu AI");
  });

  it("writes the probability with P(AI) for a calibrated model", () => {
    const html = render(fixture("ok-whole-ai"));
    expect(html).toContain("Prawdopodobieństwo stylu AI");
    expect(html).toContain("P(AI)");
  });

  it("shows the 'tekst nietypowy' flag with feature names only when the service sets it", () => {
    const flagged = render(fixture("ok-windows-ai-ood"));
    expect(flagged).toContain("data-flags");
    expect(flagged).toContain("Tekst nietypowy");
    expect(flagged).toContain("Średnia długość zdania</strong>");
    expect(flagged).toContain("co najmniej 3 cechy");

    for (const name of OK_FIXTURES.filter((n) => n !== "ok-windows-ai-ood")) {
      expect(render(fixture(name))).not.toContain("data-flags");
    }
  });

  it("omits the feature list when the flag has no features", () => {
    const response = fixture("ok-windows-ai-ood");
    response.document.ood_features = [];
    const html = render(response);
    expect(html).toContain("data-flags");
    expect(html).not.toContain("<ul");
  });

  it("explains windows mode in the technical details", () => {
    expect(render(fixture("ok-windows-ai-ood"))).toContain("średnimi fragmentów");
    expect(render(fixture("ok-whole-ai"))).not.toContain("średnimi fragmentów");
  });

  it("lists the model card only when the service sends metrics", () => {
    const withCard = render(fixture("ok-windows-ai-ood"));
    expect(withCard).toContain("Metryki na zbiorze testowym test-2026-11");
    expect(withCard).toContain("ROC AUC 0,874");

    const noSet = fixture("ok-windows-ai-ood");
    noSet.model.card = { roc_auc: 0.9 };
    expect(render(noSet)).toContain("Metryki na zbiorze testowym</dt>");

    const empty = fixture("ok-windows-ai-ood");
    empty.model.card = {};
    expect(render(empty)).not.toContain("Metryki na zbiorze");
  });

  it("marks a cold start in the processing time", () => {
    const response = fixture("ok-whole-ai");
    response.timing.cold_start = true;
    expect(render(response)).toContain("z uruchomieniem modelu");
  });

  it("anchors the value label inside the scale at both extremes and skips crowded tick labels", () => {
    const low = fixture("ok-whole-human");
    low.document.ai_probability = 0.001;
    expect(render(low)).toMatch(/class="scale__value"[^>]*text-anchor="start"/);
    expect(render(low)).toContain("&lt; 0,01");

    const high = fixture("ok-whole-ai");
    high.document.ai_probability = 0.999;
    high.model.thresholds.ai_min = 0.97;
    const html = render(high);
    expect(html).toMatch(/class="scale__value"[^>]*text-anchor="end"/);
    // ai_min 0,97 sits too close to 1 for two labels: one of them is dropped, the tick stays.
    expect(count(html, 'class="scale__tick"')).toBe(4);
    expect(count(html, 'class="scale__tick-label"')).toBe(3);
  });
});

// Guard for the CLAUDE.md rule "no thresholds or category logic in the frontend":
// the category is always the service's document.category.
const SOURCES = import.meta.glob<string>("../src/**/*.{ts,tsx}", { eager: true, query: "?raw", import: "default" });

describe("no category logic in the Worker", () => {
  it("reads all sources", () => {
    expect(Object.keys(SOURCES).length).toBeGreaterThan(20);
  });

  it.each(Object.keys(SOURCES))("%s never compares ai_probability", (path) => {
    const source = SOURCES[path] ?? "";
    expect(source).not.toMatch(/ai_probability\s*[<>]=?/);
    expect(source).not.toMatch(/[<>]=?\s*[\w.]*ai_probability/);
  });

  // contract.ts only declares the Category type (`type Category = "human_style" | ...`).
  it.each(Object.keys(SOURCES).filter((p) => !p.endsWith("/contract.ts")))("%s never assigns or chooses a category value", (path) => {
    const source = SOURCES[path] ?? "";
    // Assignment or ternary choice of a category literal; static tables keyed by category are fine.
    expect(source).not.toMatch(/(?<![=!<>])=\s*["'](?:human_style|ambiguous|ai_style)["']/);
    expect(source).not.toMatch(/\?\s*["'](?:human_style|ambiguous|ai_style)["']\s*:/);
  });
});

describe("CPU budget", () => {
  // workerd exposes a 1 ms wall clock, so batches are measured instead of single runs. The
  // fastest batch counts: other processes on the machine only ever add time, while a real
  // regression slows every batch down.
  it("validates and renders the largest fixture in ≤ 5 ms (fastest of 5 batches of 40)", () => {
    const largest = OK_FIXTURES.map(fixture).sort((a, b) => JSON.stringify(b).length - JSON.stringify(a).length)[0];
    if (!largest) throw new Error("no fixtures");
    const raw = JSON.stringify(largest);
    const once = () => {
      const parsed: unknown = JSON.parse(raw);
      if (!isEvaluateResponse(parsed)) throw new Error("fixture invalid");
      return render(parsed);
    };
    for (let i = 0; i < 20; i++) once();
    const batches = Array.from({ length: 5 }, () => {
      const start = performance.now();
      for (let i = 0; i < 40; i++) once();
      return (performance.now() - start) / 40;
    });
    const best = Math.min(...batches);
    console.log(JSON.stringify({ bench: "result-render", best_mean_ms: Math.round(best * 1000) / 1000 }));
    expect(best).toBeLessThanOrEqual(5);
  });
});
