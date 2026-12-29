/// <reference types="vite/client" />
import { env } from "cloudflare:workers";
import { describe, expect, it } from "vitest";
import wranglerConfig from "../wrangler.jsonc?raw";
import { createApp } from "../src/app.tsx";
import { isDemoMode } from "../src/config.ts";
import { messages } from "../src/messages-pl.ts";

const WORKFLOWS = import.meta.glob<string>("../../../.github/workflows/*.yml", { eager: true, query: "?raw", import: "default" });
const LOCAL = "http://127.0.0.1:8794/evaluate";
const page = async (path: string, bindings: Partial<Cloudflare.Env>) => (await createApp().request(path, {}, { ...env, ...bindings })).text();

describe("demonstration mode (npm run demo, P14)", () => {
  it("shows the footer on every page, also on 404, when the stand-in is local", async () => {
    for (const path of ["/", "/methodology", "/privacy", "/missing"]) {
      expect(await page(path, { DEMO_MODE: "true", EVALUATE_URL: LOCAL }), path).toContain(messages.site.demoFooter);
    }
  });

  it.each<[string, Partial<Cloudflare.Env>]>([
    ["no flag", { EVALUATE_URL: LOCAL }],
    ["a flag without a service", { DEMO_MODE: "true" }],
    ["a flag with a deployed service", { DEMO_MODE: "true", EVALUATE_URL: "https://example-api.invalid/evaluate" }],
    ["a flag other than true", { DEMO_MODE: "1", EVALUATE_URL: LOCAL }],
    ["an invalid URL", { DEMO_MODE: "true", EVALUATE_URL: "not a url" }],
  ])("is off with %s", async (_, bindings) => {
    expect(isDemoMode({ ...env, ...bindings })).toBe(false);
    expect(await page("/", bindings)).not.toContain("data-demo-mode");
  });

  it("is never configured for the deployed Worker", () => {
    expect(env.DEMO_MODE).toBeUndefined();
    expect(wranglerConfig).not.toContain("DEMO_MODE");
    expect(Object.keys(WORKFLOWS).some((p) => p.endsWith("/web.yml"))).toBe(true);
    for (const [path, source] of Object.entries(WORKFLOWS)) expect(source, path).not.toContain("DEMO_MODE");
  });
});
