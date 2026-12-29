/// <reference types="vite/client" />
import { env } from "cloudflare:workers";
import { afterEach, describe, expect, it, vi } from "vitest";
import { createApp } from "../src/app.tsx";

// CPU budget per page (docs/design/frontend/budzety.md): the whole Worker request, i.e.
// middleware, validation of the service answer and rendering, for every page. The workerd
// clock has a resolution of 1 ms, so batches are timed. The fastest one counts: other
// processes only ever add wall time, while a regression slows every batch down.
const BUDGET_MS = 5;
const BATCHES = 5;
const RUNS = 40;
const FIXTURES = import.meta.glob<string>("../../../contracts/inference/fixtures/*.json", { eager: true, query: "?raw", import: "default" });
const CONFIGURED = { EVALUATE_URL: "https://example-api.invalid/evaluate", ORIGIN_VERIFY_SECRET: "example-origin-verify-secret" };
const TEXT = "Zdanie testowe do pomiaru. ".repeat(290);

function fixture(name: string): string {
  const entry = Object.entries(FIXTURES).find(([path]) => path.endsWith(`/${name}.json`));
  if (!entry) throw new Error(`missing fixture ${name}`);
  return entry[1];
}

function appAnswering(name: string, status: number) {
  const type = status === 200 ? "application/json" : "application/problem+json";
  const fetcher = (() => Promise.resolve(new Response(fixture(name), { status, headers: { "Content-Type": type } }))) as typeof fetch;
  return createApp({ evaluate: { fetcher } });
}

const post: RequestInit = {
  method: "POST",
  body: new URLSearchParams({ text: TEXT }).toString(),
  headers: { "Content-Type": "application/x-www-form-urlencoded" },
};

afterEach(() => {
  vi.restoreAllMocks();
});

describe("CPU budget per page", () => {
  it.each<[string, ReturnType<typeof createApp>, string, RequestInit, number]>([
    ["GET /", createApp(), "/", {}, 200],
    ["GET /methodology", createApp(), "/methodology", {}, 200],
    ["GET /privacy", createApp(), "/privacy", {}, 200],
    ["404", createApp(), "/missing", {}, 404],
    ["POST /analyze, largest result, full page", appAnswering("ok-windows-ai-ood", 200), "/analyze", post, 200],
    ["POST /analyze, error 422, full page", appAnswering("problem-text-too-short", 422), "/analyze", post, 422],
  ])("%s stays within the budget", async (label, app, path, init, status) => {
    vi.spyOn(console, "log").mockImplementation(() => undefined);
    const bindings = { ...env, ...CONFIGURED, EVAL_LIMITER: { limit: () => Promise.resolve({ success: true }) } };
    const run = async () => {
      const response = await app.request(path, init, bindings);
      expect(response.status).toBe(status);
      return response.text();
    };
    for (let i = 0; i < 20; i += 1) await run();
    let html = "";
    let best = Infinity;
    for (let batch = 0; batch < BATCHES; batch += 1) {
      const started = performance.now();
      for (let i = 0; i < RUNS; i += 1) html = await run();
      best = Math.min(best, (performance.now() - started) / RUNS);
    }
    console.info(`render-budget | ${label} | ${best.toFixed(2)} ms | ${String(new TextEncoder().encode(html).length)} B`);
    expect(best).toBeLessThanOrEqual(BUDGET_MS);
  });
});
