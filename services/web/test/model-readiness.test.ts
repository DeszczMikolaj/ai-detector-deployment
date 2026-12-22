/// <reference types="vite/client" />
// Readiness for model v1.1 and later (B5, sprint 2): everything that changes with a new
// model comes from the response of the evaluation service, so a new artefact needs no
// change in the Worker. Each case goes through the whole Worker: contract validation
// (evaluate-response.v1) and rendering.
import { env } from "cloudflare:workers";
import { afterEach, describe, expect, it, vi } from "vitest";
import { createApp } from "../src/app.tsx";

type Json = Record<string, unknown>;
const FIXTURES = import.meta.glob<Json>("../../../contracts/inference/fixtures/ok-*.json", { eager: true, import: "default" });
const CONFIGURED = { EVALUATE_URL: "https://example-api.invalid/evaluate", ORIGIN_VERIFY_SECRET: "example-origin-verify-secret" };

interface Response11 {
  model: { feature_schema_version: string; calibration: { calibrated: boolean; method: string }; thresholds: { human_max: number; ai_min: number }; ood_min_features: number };
  document: { category: string; ai_probability: number; out_of_distribution: boolean; ood_features: { name: string; value: number; p1: number; p99: number }[] };
  explanation: { top_features: { name: string; value: number; shap: number; percentile: number }[] };
}

function fixture(name: string): Response11 {
  const entry = Object.entries(FIXTURES).find(([path]) => path.endsWith(`/${name}.json`));
  if (!entry) throw new Error(`missing fixture ${name}`);
  return structuredClone(entry[1]) as unknown as Response11;
}

let ip = 0;
async function evaluate(body: Response11): Promise<{ status: number; html: string }> {
  vi.spyOn(console, "log").mockImplementation(() => undefined);
  vi.spyOn(console, "error").mockImplementation(() => undefined);
  const fetcher = (() => Promise.resolve(new Response(JSON.stringify(body), { headers: { "Content-Type": "application/json" } }))) as typeof fetch;
  const res = await createApp({ evaluate: { fetcher } }).request(
    "/analyze",
    {
      method: "POST",
      body: new URLSearchParams({ text: "Tekst do oceny. ".repeat(100) }).toString(),
      headers: { "Content-Type": "application/x-www-form-urlencoded", "HX-Request": "true", "CF-Connecting-IP": `192.0.2.${String(++ip)}` },
    },
    { ...env, ...CONFIGURED },
  );
  return { status: res.status, html: await res.text() };
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe("calibration comes from the response", () => {
  it("an artefact without calibration shows 'wynik modelu' without P(AI)", async () => {
    const body = fixture("ok-whole-ai");
    body.model.calibration = { calibrated: false, method: "none" };
    const { status, html } = await evaluate(body);
    expect(status).toBe(200);
    expect(html).toContain("Wynik modelu");
    expect(html).not.toContain("P(AI)");
    expect(html).not.toContain("Prawdopodobieństwo stylu AI");
  });

  it("the same artefact with Platt calibration shows the probability", async () => {
    const body = fixture("ok-uncalibrated");
    body.model.calibration = { calibrated: true, method: "platt" };
    const { status, html } = await evaluate(body);
    expect(status).toBe(200);
    expect(html).toContain("Prawdopodobieństwo stylu AI");
    expect(html).toContain("P(AI)");
  });
});

describe("thresholds and the OOD rule come from the response", () => {
  it("draws the scale from new thresholds and keeps the category the service chose", async () => {
    const body = fixture("ok-whole-ambiguous");
    // 0.5602 would be ai_style under these thresholds; the Worker must not recompute it.
    body.model.thresholds = { ...body.model.thresholds, human_max: 0.2, ai_min: 0.55 };
    const { status, html } = await evaluate(body);
    expect(status).toBe(200);
    expect(html).toContain('data-human-max="0.2"');
    expect(html).toContain('data-ai-min="0.55"');
    expect(html).toContain('data-category="ambiguous"');
    expect(html).toContain("styl ludzki do 0,20, styl AI od 0,55");
  });

  it("quotes the OOD minimum of the response", async () => {
    const body = fixture("ok-windows-ai-ood");
    body.model.ood_min_features = 2;
    const { status, html } = await evaluate(body);
    expect(status).toBe(200);
    expect(html).toContain("co najmniej 2\u00a0cechy");
    expect(html).not.toContain("co najmniej 3\u00a0cechy");
  });
});

describe("feature schema v3 with features the dictionary does not know", () => {
  it("renders readable fallback labels instead of failing", async () => {
    const body = fixture("ok-windows-ai-ood");
    body.model.feature_schema_version = "3";
    body.explanation.top_features[0] = { ...body.explanation.top_features[0], name: "Syntax_Depth_Var", value: 4.2, percentile: 97 } as Response11["explanation"]["top_features"][number];
    body.document.ood_features[0] = { name: "Clause_Ratio", value: 0.9, p1: 0.1, p99: 0.6 };
    const { status, html } = await evaluate(body);
    expect(status).toBe(200);
    expect(html).toContain('data-feature="Syntax_Depth_Var"');
    expect(html).toContain("Cecha Syntax_Depth_Var: poziom bardzo wysoki");
    expect(html).toContain("Clause_Ratio");
    expect(html).not.toMatch(/undefined|NaN|\[object Object\]/);
  });

  it("does not reuse v2 labels for a schema it does not know", async () => {
    // A name kept in v3 may change its meaning; the label says so instead of guessing.
    const body = fixture("ok-whole-ai");
    body.model.feature_schema_version = "3";
    const { status, html } = await evaluate(body);
    expect(status).toBe(200);
    expect(html).toContain(`Cecha ${body.explanation.top_features[0]?.name ?? ""}: poziom`);
  });
});
