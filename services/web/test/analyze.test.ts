/// <reference types="vite/client" />
import { env } from "cloudflare:workers";
import { afterEach, describe, expect, it, vi } from "vitest";
import { createApp } from "../src/app.tsx";
import type { EvaluateOptions } from "../src/evaluation/client.ts";

const FIXTURES = import.meta.glob<unknown>("../../../contracts/inference/fixtures/**/*.json", { eager: true, import: "default" });
function fixture(name: string): unknown {
  const entry = Object.entries(FIXTURES).find(([path]) => path.endsWith(`/${name}.json`));
  if (!entry) throw new Error(`missing fixture ${name}`);
  return entry[1];
}

const UUID_V7 = /^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const CLIENT_ID = "3b241101-e2bb-4255-8caf-4136c566a962";
const CONFIGURED = { EVALUATE_URL: "https://example-api.invalid/evaluate", ORIGIN_VERIFY_SECRET: "example-origin-verify-secret" };
const MARKER = "ZNACZNIK-WN10-TEKST-KLIENTA";
const TEXT = `Pierwszy akapit tekstu. ${MARKER} Drugie zdanie, z przecinkiem.`;

let ipCounter = 0;
const freshIp = () => `203.0.113.${String(++ipCounter)}`;

interface Sent {
  url: string;
  headers: Headers;
  body: unknown;
}

function upstream(respond: (init: RequestInit) => Response | Promise<Response>): { options: EvaluateOptions; sent: Sent[] } {
  const sent: Sent[] = [];
  const fetcher = (async (input: RequestInfo | URL, init: RequestInit = {}) => {
    const url = input instanceof Request ? input.url : input.toString();
    sent.push({ url, headers: new Headers(init.headers), body: JSON.parse(init.body as string) as unknown });
    return respond(init);
  }) as typeof fetch;
  return { options: { fetcher }, sent };
}

const json = (body: unknown, status = 200, type = "application/json") =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": type } });
const problem = (name: string) => {
  const body = fixture(name) as { status: number };
  return json(body, body.status, "application/problem+json");
};

function analyze(
  options: EvaluateOptions,
  text: string = TEXT,
  { htmx = false, headers = {} }: { htmx?: boolean; headers?: Record<string, string> } = {},
) {
  return createApp({ evaluate: options }).request(
    "/analyze",
    {
      method: "POST",
      body: new URLSearchParams({ text }).toString(),
      headers: {
        "Content-Type": "application/x-www-form-urlencoded",
        "CF-Connecting-IP": freshIp(),
        ...(htmx ? { "HX-Request": "true" } : {}),
        ...headers,
      },
    },
    { ...env, ...CONFIGURED },
  );
}

function captureLogs() {
  const out: string[] = [];
  const push = (line: unknown) => out.push(String(line));
  vi.spyOn(console, "log").mockImplementation(push);
  vi.spyOn(console, "error").mockImplementation(push);
  return { raw: () => out.join("\n"), lines: () => out.map((l) => JSON.parse(l) as Record<string, unknown>) };
}

const escapeHtml = (s: string) => s.replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll(">", "&gt;").replaceAll('"', "&quot;");

afterEach(() => {
  vi.restoreAllMocks();
});

describe("POST /analyze: successful evaluation (contract C1 fixtures)", () => {
  it.each([
    ["ok-whole-human", "Styl typowy dla tekstów pisanych przez ludzi"],
    ["ok-whole-ambiguous", "Styl niejednoznaczny"],
    ["ok-whole-ai", "Styl typowy dla tekstów generowanych przez AI"],
    ["ok-windows-ai-ood", "oceniony we fragmentach"],
    ["ok-uncalibrated", "Wynik oceny"],
  ])("%s renders the result fragment for htmx", async (name, expected) => {
    captureLogs();
    const up = upstream(() => json(fixture(name)));
    const res = await analyze(up.options, TEXT, { htmx: true });
    expect(res.status).toBe(200);
    const html = await res.text();
    expect(html).not.toContain("<html");
    expect(html).toContain(expected);
    expect(html).toContain("nie dowód autorstwa");
    expect(html).toContain(res.headers.get("X-Request-Id") ?? "missing");
    expect(res.headers.get("Vary")).toBe("HX-Request");
    expect(res.headers.get("Cache-Control")).toBe("no-store");
  });

  it("returns the full page with the text kept in the form without JavaScript", async () => {
    captureLogs();
    const up = upstream(() => json(fixture("ok-whole-ai")));
    const text = "\nZaczyna się od nowej linii & ma <znaki> \"specjalne\".";
    const res = await analyze(up.options, text);
    const html = await res.text();
    expect(res.status).toBe(200);
    expect(html).toContain("<!DOCTYPE html>");
    // One extra leading newline: browsers drop it, so the text keeps its own first newline.
    expect(html).toContain(`>\n${escapeHtml(text)}</textarea>`);
    expect(html).toContain('id="result"');
    expect(html).toContain("Styl typowy dla tekstów generowanych przez AI");
  });

  it("D2: sends its own UUIDv7, returns it and logs the client id separately", async () => {
    const logs = captureLogs();
    const up = upstream(() => json(fixture("ok-whole-human")));
    const res = await analyze(up.options, TEXT, { headers: { "X-Request-Id": CLIENT_ID.toUpperCase() } });
    const ownId = res.headers.get("X-Request-Id");
    expect(ownId).toMatch(UUID_V7);
    expect(ownId).not.toBe(CLIENT_ID);
    const call = up.sent[0];
    expect(call?.headers.get("X-Request-Id")).toBe(ownId);
    expect(call?.headers.get("X-Origin-Verify")).toBe(CONFIGURED.ORIGIN_VERIFY_SECRET);
    expect(call?.headers.get("Content-Type")).toBe("application/json");
    expect(call?.url).toBe(CONFIGURED.EVALUATE_URL);
    expect(call?.body).toEqual({ text: TEXT });
    const evaluation = logs.lines().find((l) => l.event === "evaluation");
    expect(evaluation).toMatchObject({ request_id: ownId, client_request_id: CLIENT_ID, outcome: "ok", status: 200 });
    expect(logs.lines()).toContainEqual(expect.objectContaining({ event: "request", request_id: ownId, client_request_id: CLIENT_ID }));
  });

  it("logs a request_id mismatch and still shows the result", async () => {
    const logs = captureLogs();
    const res = await analyze(upstream(() => json(fixture("ok-whole-human"))).options);
    expect(res.status).toBe(200);
    expect(logs.lines()).toContainEqual(
      expect.objectContaining({ event: "request_id_mismatch", upstream_request_id: "0193f2c4-7b1e-7c3a-9d2e-5f1a2b3c4d01" }),
    );
  });

  it("does not log a mismatch when the service echoes the id", async () => {
    const logs = captureLogs();
    const up = upstream((init) => {
      const id = new Headers(init.headers).get("X-Request-Id");
      return json({ ...(fixture("ok-whole-human") as object), request_id: id });
    });
    await analyze(up.options);
    expect(logs.lines().some((l) => l.event === "request_id_mismatch")).toBe(false);
  });
});

describe("POST /analyze: errors of the evaluation service (contract C2, tab. 11)", () => {
  it.each([
    ["problem-text-too-long", 413, "Tekst jest za długi", "info"],
    ["problem-text-too-short", 422, "Tekst ma 291 tokenów", "info"],
    ["problem-text-not-polish", 422, "Tekst nie jest po polsku", "info"],
    ["problem-origin-not-allowed", 502, "Nie udało się ocenić tekstu", "error"],
    ["problem-invalid-body", 502, "Nie udało się ocenić tekstu", "error"],
    ["problem-internal", 502, "Nie udało się ocenić tekstu", "error"],
  ])("%s -> %i", async (name, status, message, level) => {
    const logs = captureLogs();
    const res = await analyze(upstream(() => problem(name)).options);
    expect(res.status).toBe(status);
    const html = await res.text();
    expect(html).toContain(message);
    expect(html).toContain(`${escapeHtml(TEXT)}</textarea>`);
    expect(logs.lines()).toContainEqual(expect.objectContaining({ event: "evaluation", level, status }));
  });

  it.each([
    "invalid-major-version",
    "invalid-missing-document",
    "invalid-probability-out-of-range",
    "invalid-three-top-features",
    "invalid-unknown-category",
  ])("rejects a 200 body that breaks the contract (%s) with 502", async (name) => {
    const logs = captureLogs();
    const res = await analyze(upstream(() => json(fixture(name))).options, TEXT, { htmx: true });
    expect(res.status).toBe(502);
    expect(logs.lines()).toContainEqual(expect.objectContaining({ outcome: "contract_violation", upstream_status: 200 }));
  });

  it("rejects a problem+json body that breaks contract C2 with 502", async () => {
    captureLogs();
    const body = fixture("invalid-problem-short-without-count");
    const res = await analyze(upstream(() => json(body, 422, "application/problem+json")).options);
    expect(res.status).toBe(502);
  });

  it("rejects a 200 answer that is not JSON with 502", async () => {
    captureLogs();
    const res = await analyze(upstream(() => new Response("<html>gateway</html>", { status: 200 })).options);
    expect(res.status).toBe(502);
  });

  it("maps API Gateway throttling (no problem+json) to 429 with Retry-After: 30", async () => {
    captureLogs();
    const res = await analyze(upstream(() => new Response('{"message":"Too Many Requests"}', { status: 429 })).options, TEXT, { htmx: true });
    expect(res.status).toBe(429);
    expect(res.headers.get("Retry-After")).toBe("30");
    expect(await res.text()).toContain("Usługa oceny jest obciążona");
  });

  it.each([500, 502, 503, 504])("maps a plain %i from the gateway to 502", async (status) => {
    captureLogs();
    const res = await analyze(upstream(() => new Response("error", { status })).options);
    expect(res.status).toBe(502);
  });

  it("answers 503 when the service cannot be reached", async () => {
    const logs = captureLogs();
    const res = await analyze(upstream(() => Promise.reject(new TypeError("Network connection lost"))).options);
    expect(res.status).toBe(503);
    expect(await res.text()).toContain("Usługa oceny jest chwilowo niedostępna");
    expect(logs.lines()).toContainEqual(expect.objectContaining({ outcome: "unreachable", level: "error" }));
  });

  it("answers 504 when the service does not answer in time", async () => {
    captureLogs();
    const hanging = upstream(
      (init) =>
        new Promise<Response>((_, reject) => {
          init.signal?.addEventListener("abort", () => {
            reject(init.signal?.reason as Error);
          });
        }),
    );
    const res = await analyze({ ...hanging.options, timeoutMs: 20 });
    expect(res.status).toBe(504);
    const page = await res.text();
    expect(page).toContain("Model się uruchamia");
    // UC-K4 without JavaScript: the retry button outside the form submits the same form,
    // which still holds the text.
    expect(page).toContain('<form class="panel flex flex-col gap-4" id="evaluate-form"');
    expect(page).toContain('type="submit" form="evaluate-form" data-retry=""');
    expect(page).toContain(escapeHtml(TEXT));
  });
});

describe("POST /analyze: local checks (no service call)", () => {
  it("answers 422 for an empty text", async () => {
    captureLogs();
    const up = upstream(() => json(fixture("ok-whole-ai")));
    const res = await analyze(up.options, "   \n ");
    expect(res.status).toBe(422);
    expect(await res.text()).toContain("Brak tekstu do oceny");
    expect(up.sent).toHaveLength(0);
  });

  it("counts code points: 20 000 with 4-byte characters pass, 20 001 is rejected with 413", async () => {
    captureLogs();
    const up = upstream(() => json(fixture("ok-whole-ai")));
    const atLimit = "😀".repeat(100) + "a".repeat(19_900);
    expect((await analyze(up.options, atLimit, { htmx: true })).status).toBe(200);
    const over = await analyze(up.options, `${atLimit}b`, { htmx: true });
    expect(over.status).toBe(413);
    expect(await over.text()).toContain("Tekst ma 20001 znaków, a limit to 20000");
    expect(up.sent).toHaveLength(1);
  });

  it("answers 503 when the service is not configured, keeping the text", async () => {
    captureLogs();
    const res = await createApp().request(
      "/analyze",
      { method: "POST", body: `text=${encodeURIComponent(TEXT)}`, headers: { "Content-Type": "application/x-www-form-urlencoded" } },
      env,
    );
    expect(res.status).toBe(503);
    expect(await res.text()).toContain(`${escapeHtml(TEXT)}</textarea>`);
  });

  it("keeps the text on the rate-limit page without JavaScript and sends a fragment to htmx", async () => {
    captureLogs();
    const up = upstream(() => json(fixture("ok-whole-ai")));
    const ip = freshIp();
    const app = createApp({ evaluate: up.options });
    const post = (htmx: boolean) =>
      app.request(
        "/analyze",
        {
          method: "POST",
          body: `text=${encodeURIComponent(TEXT)}`,
          headers: { "Content-Type": "application/x-www-form-urlencoded", "CF-Connecting-IP": ip, ...(htmx ? { "HX-Request": "true" } : {}) },
        },
        { ...env, ...CONFIGURED },
      );
    for (let i = 0; i < 10; i++) await post(true);
    const page = await post(false);
    expect(page.status).toBe(429);
    expect(await page.text()).toContain(`${escapeHtml(TEXT)}</textarea>`);
    const fragment = await post(true);
    expect(fragment.status).toBe(429);
    expect(await fragment.text()).not.toContain("<html");
  });
});

describe("WN-10: the client text never leaves the request", () => {
  it("does not appear in logs or response headers on any path", async () => {
    const logs = captureLogs();
    const responders: (() => Response | Promise<Response>)[] = [
      () => json(fixture("ok-whole-ai")),
      () => problem("problem-text-too-short"),
      () => problem("problem-internal"),
      () => new Response("x", { status: 429 }),
      () => Promise.reject(new TypeError("down")),
    ];
    for (const respond of responders) {
      const res = await analyze(upstream(respond).options);
      for (const [, value] of res.headers) expect(value).not.toContain(MARKER);
    }
    expect(logs.raw()).not.toContain(MARKER);
    expect(logs.raw()).not.toContain(CONFIGURED.ORIGIN_VERIFY_SECRET);
  });
});
