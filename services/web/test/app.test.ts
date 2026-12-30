import { env, exports } from "cloudflare:workers";
import { afterEach, describe, expect, it, vi } from "vitest";
import { findCspViolations } from "../../../packages/design-system/scripts/lib/csp.mjs";
import { createApp } from "../src/app.tsx";
import { assets } from "../src/generated/asset-manifest.ts";
import { MAX_BODY_BYTES } from "../src/middleware/body-limit.ts";
import { SECURITY_HEADERS } from "@tai-detektor/worker-shared/security-policy";

const UUID_V7 = /^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;

let ipCounter = 0;
/** Each test gets its own limiter bucket. */
const freshIp = () => `198.51.100.${String(++ipCounter)}`;

function request(path: string, init: RequestInit = {}, bindings: Partial<Cloudflare.Env> = {}) {
  return createApp().request(path, init, { ...env, ...bindings });
}

function analyze(body: string, headers: Record<string, string> = {}, bindings: Partial<Cloudflare.Env> = {}) {
  return request(
    "/analyze",
    {
      method: "POST",
      body,
      headers: { "Content-Type": "application/x-www-form-urlencoded", "CF-Connecting-IP": freshIp(), ...headers },
    },
    bindings,
  );
}

function expectHardened(res: Response) {
  for (const [name, value] of Object.entries(SECURITY_HEADERS)) {
    expect(res.headers.get(name), name).toBe(value);
  }
  expect(res.headers.get("Cache-Control")).toBe("no-store");
  expect(res.headers.get("Set-Cookie")).toBeNull();
  expect(res.headers.get("X-Request-Id")).toMatch(/^[0-9a-f-]{36}$/);
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe("pages", () => {
  it.each([
    ["/", "Ocena stylu tekstu", "home"],
    ["/methodology", "Jak działa ocena", "methodology"],
    ["/privacy", "Prywatność", "privacy"],
  ])("GET %s renders a hardened page", async (path, heading) => {
    const res = await request(path);
    expect(res.status).toBe(200);
    expect(res.headers.get("Content-Type")).toMatch(/^text\/html/);
    expectHardened(res);
    expect(res.headers.get("X-Request-Id")).toMatch(UUID_V7);

    const html = await res.text();
    expect(html.startsWith("<!DOCTYPE html>")).toBe(true);
    expect(html).toContain('<html lang="pl">');
    expect(html).toContain(`<link rel="stylesheet" href="${assets["web.css"]}"/>`);
    expect(html).toMatch(new RegExp(`<h1[^>]*>${heading}</h1>`));
    expect(html.match(/<h1\b/g)).toHaveLength(1);
    expect(html).toContain('href="#main"');
    expect(html).toContain(`href="${path}" aria-current="page"`);
    expect(findCspViolations(html)).toEqual([]);
  });

  it("loads htmx and progressive.js only on the evaluation page, with a CSP-safe htmx config", async () => {
    const home = await (await request("/")).text();
    expect(home).toContain(`<script src="${assets["htmx.js"]}" defer=""></script>`);
    expect(home).toContain(`<script src="${assets["progressive.js"]}" defer=""></script>`);
    const config = /<meta name="htmx-config" content="([^"]+)"/.exec(home)?.[1]?.replaceAll("&quot;", '"');
    expect(JSON.parse(config ?? "{}")).toMatchObject({
      includeIndicatorStyles: false,
      allowEval: false,
      allowScriptTags: false,
      historyCacheSize: 0,
      selfRequestsOnly: true,
    });
    expect(home).not.toContain("hx-push-url");
    // display utilities on the indicator itself would override .htmx-indicator { display: none }.
    expect(home).toMatch(/<div class="htmx-indicator" id="evaluate-indicator">/);
    // Waiting state for screen readers: a live region outside the hidden indicator, and
    // the texts progressive.js writes into it come from the catalogue.
    expect(home).toContain('<p class="sr-only" id="evaluate-status" role="status" aria-live="polite" data-evaluate-status=""></p>');
    expect(home).toContain('data-msg-pending="Trwa ocena tekstu."');
    expect(home).toContain('data-msg-cold-start="Model się uruchamia. Pierwsza ocena po przerwie może potrwać do 30 sekund."');
    expect(home.indexOf('id="evaluate-status"')).toBeGreaterThan(home.indexOf("</div></div>", home.indexOf('id="evaluate-indicator"')));
    expect(home).toContain('hx-post="/analyze"');
    expect(home).toContain('data-min-tokens="270"');
    expect(home).toContain('data-max-chars="20000"');
    const privacy = await (await request("/privacy")).text();
    expect(privacy).not.toContain("<script");
  });

  it("uses only relative URLs, so a host change needs no code change", async () => {
    for (const path of ["/", "/methodology", "/privacy", "/missing"]) {
      const html = await (await request(path)).text();
      expect(html, path).not.toMatch(/(?:href|src|action)="(?:https?:)?\/\//);
    }
  });

  it("labels the text field and links its hint", async () => {
    const html = await (await request("/")).text();
    expect(html).toContain('<label class="field__label" for="text">');
    expect(html).toContain('aria-describedby="text-hint text-estimate"');
    expect(html).toContain('id="text-estimate" aria-live="polite"');
    expect(html).toContain('action="/analyze"');
  });
});

describe("GET /healthz", () => {
  it("answers without the evaluation service", async () => {
    const res = await request("/healthz");
    expect(res.status).toBe(200);
    expect(await res.json()).toEqual({ status: "ok" });
    expectHardened(res);
  });

  it("returns the deployed commit in X-App-Version and omits the header without a tag", async () => {
    const version = (tag: string) => ({ CF_VERSION_METADATA: { id: "test", tag, timestamp: "2026-12-29T00:00:00Z" } });
    expect((await request("/healthz", {}, version("0123456789ab"))).headers.get("X-App-Version")).toBe("0123456789ab");
    expect((await request("/healthz", {}, version(""))).headers.has("X-App-Version")).toBe(false);
  });
});

describe("errors", () => {
  it("renders 404 with the request id", async () => {
    const res = await request("/missing");
    expect(res.status).toBe(404);
    expectHardened(res);
    const html = await res.text();
    expect(html).toContain("Nie ma takiej strony");
    expect(html).toContain(res.headers.get("X-Request-Id"));
  });

  it("logs unmatched paths without the path itself", async () => {
    const log = vi.spyOn(console, "log").mockImplementation(() => undefined);
    await request("/missing-secret-path");
    const line = String(log.mock.calls.at(-1)?.[0]);
    expect(line).toContain('"route":"unmatched"');
    expect(line).not.toContain("secret");
  });

  it("renders 500 and logs only the error name", async () => {
    const error = vi.spyOn(console, "error").mockImplementation(() => undefined);
    vi.spyOn(console, "log").mockImplementation(() => undefined);
    const app = createApp();
    app.get("/boom", () => {
      throw new TypeError("client text could be here");
    });
    const res = await app.request("/boom", {}, env);
    expect(res.status).toBe(500);
    expectHardened(res);
    const logged = error.mock.calls.map((c) => String(c[0])).join("\n");
    expect(logged).toContain('"error":"TypeError"');
    expect(logged).not.toContain("client text");
  });
});

describe("X-Request-Id (D2)", () => {
  it("always returns its own UUIDv7, also when the client sent a valid id", async () => {
    const res = await request("/healthz", { headers: { "X-Request-Id": "3B241101-E2BB-4255-8CAF-4136C566A962" } });
    expect(res.headers.get("X-Request-Id")).toMatch(UUID_V7);
  });

  it("logs a valid client id as client_request_id and ignores an invalid one", async () => {
    const log = vi.spyOn(console, "log").mockImplementation(() => undefined);
    await request("/healthz", { headers: { "X-Request-Id": "3B241101-E2BB-4255-8CAF-4136C566A962" } });
    await request("/healthz", { headers: { "X-Request-Id": "abc; drop table" } });
    const lines = log.mock.calls.map((c) => JSON.parse(String(c[0])) as Record<string, unknown>);
    expect(lines[0]).toMatchObject({ event: "request", client_request_id: "3b241101-e2bb-4255-8caf-4136c566a962" });
    expect(lines[1]).not.toHaveProperty("client_request_id");
    expect(JSON.stringify(lines)).not.toContain("drop table");
  });
});

describe("POST /analyze", () => {
  it("answers 503 with the request id when secrets are missing", async () => {
    const res = await analyze("text=Ala+ma+kota");
    expect(res.status).toBe(503);
    expectHardened(res);
    const html = await res.text();
    expect(html).toContain("Ocena jest chwilowo niedostępna");
    expect(html).toContain(res.headers.get("X-Request-Id"));
  });

  it("rejects bodies over the byte cap with 413 before parsing", async () => {
    const res = await analyze("text=".padEnd(MAX_BODY_BYTES + 1, "a"));
    expect(res.status).toBe(413);
    expectHardened(res);
    expect(await res.text()).toContain("Tekst jest za długi");
  });

  it("parses a body exactly at the byte cap, then applies the 20 000 code-point limit", async () => {
    const res = await analyze("text=".padEnd(MAX_BODY_BYTES, "a"));
    expect(res.status).toBe(413);
    expect(await res.text()).toContain("a limit to 20000");
  });

  it("allows 10 evaluations per minute per IP, then answers 429", async () => {
    const ip = freshIp();
    for (let i = 0; i < 10; i++) {
      expect((await analyze("text=a", { "CF-Connecting-IP": ip })).status).toBe(503);
    }
    const limited = await analyze("text=a", { "CF-Connecting-IP": ip });
    expect(limited.status).toBe(429);
    expect(limited.headers.get("Retry-After")).toBe("60");
    expectHardened(limited);
    expect((await analyze("text=a")).status).toBe(503);
  });

  it("never logs client text, the URL or the query string", async () => {
    const log = vi.spyOn(console, "log").mockImplementation(() => undefined);
    const error = vi.spyOn(console, "error").mockImplementation(() => undefined);
    await request("/analyze?q=TAJNE-ZAPYTANIE", {
      method: "POST",
      body: "text=TAJNY-TEKST-KLIENTA",
      headers: { "Content-Type": "application/x-www-form-urlencoded", "CF-Connecting-IP": freshIp() },
    });
    const lines = [...log.mock.calls, ...error.mock.calls].map((c) => String(c[0]));
    expect(lines.length).toBeGreaterThan(0);
    for (const line of lines) {
      expect(line).not.toMatch(/TAJN|198\.51\.100|\?q=/);
      expect(() => JSON.parse(line) as unknown).not.toThrow();
    }
    expect(lines.some((l) => l.includes('"route":"/analyze"') && l.includes('"status":503'))).toBe(true);
    expect(lines.some((l) => l.includes('"event":"evaluation"') && l.includes('"outcome":"not_configured"'))).toBe(true);
  });
});

describe("static assets (Workers Static Assets)", () => {
  it.each(["htmx.js", "progressive.js"] as const)("serves %s hashed and immutable", async (name) => {
    const res = await env.ASSETS.fetch(`https://web.example${assets[name]}`);
    expect(res.status).toBe(200);
    expect(res.headers.get("Cache-Control")).toBe("public, max-age=31536000, immutable");
    expect(res.headers.get("Content-Type")).toMatch(/javascript/);
  });

  it("serves the hashed CSS with security headers and a one-year immutable cache", async () => {
    // The ASSETS binding goes through the same asset router as production, _headers included.
    const res = await env.ASSETS.fetch(`https://example.com${assets["web.css"]}`);
    expect(res.status).toBe(200);
    expect(res.headers.get("Content-Type")).toMatch(/^text\/css/);
    expect(res.headers.get("Cache-Control")).toBe("public, max-age=31536000, immutable");
    expect(res.headers.get("Content-Security-Policy")).toBe(SECURITY_HEADERS["Content-Security-Policy"]);
    expect(res.headers.get("X-Content-Type-Options")).toBe("nosniff");
    await res.body?.cancel();
  });

  // S13: the page and its files may come from two versions right after a deployment.
  it.each(Object.entries(assets))("redirects an unknown hash of %s to the current file without caching", async (name, current) => {
    const log = vi.spyOn(console, "log").mockImplementation(() => undefined);
    const stale = current.replace(/\.[0-9a-f]{10}\./, ".0000000000.");
    const res = await exports.default.fetch(`https://example.com${stale}`, { redirect: "manual" });
    expect(res.status).toBe(302);
    expect(res.headers.get("Location")).toBe(current);
    expect(res.headers.get("Cache-Control")).toBe("no-store");
    const events = log.mock.calls.map(([line]) => JSON.parse(String(line)) as Record<string, unknown>);
    expect(events).toContainEqual(expect.objectContaining({ event: "asset_skew", asset: name }));
  });

  it.each([
    "/assets/unknown.0000000000.css",
    "/assets/web.css",
    "/assets/web.0000000000.css.map",
    "/assets/web.000000000.css",
    "/assets/fonts/web.0000000000.css",
    "/assets/constructor.0000000000.js",
  ])("does not redirect %s", async (path) => {
    const res = await exports.default.fetch(`https://example.com${path}`, { redirect: "manual" });
    expect(res.status).toBe(404);
    expect(res.headers.get("Cache-Control")).toBe("no-store");
    await res.body?.cancel();
  });

  it("never redirects a file of the current version to itself", async () => {
    const res = await request(assets["web.css"]);
    expect(res.status).toBe(404);
  });

  it("leaves unknown paths to the Worker, which answers its own 404", async () => {
    const res = await exports.default.fetch("https://example.com/assets/missing.css");
    expect(res.status).toBe(404);
    expect(res.headers.get("Cache-Control")).toBe("no-store");
    await res.body?.cancel();
  });
});
