// Smoke tests of the deployed client panel (Z02). They never send anything but synthetic
// text and make at most one evaluation, and only with E2E_REMOTE_EVAL=1.
import { readFileSync } from "node:fs";
import type { APIResponse, Page, Response } from "@playwright/test";
import { expect, test as base } from "@playwright/test";
import { SECURITY_HEADERS } from "../../../packages/worker-shared/src/security-policy.ts";

const REMOTE_EVAL = process.env.E2E_REMOTE_EVAL === "1";
const UUID_V7 = /^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const SMOKE_TEXT = readFileSync(new URL("../../../contracts/inference/smoke-text.txt", import.meta.url), "utf8");

/** Fails a test in which the browser reports a CSP violation. */
const test = base.extend<{ cspViolations: string[] }>({
  cspViolations: [
    async ({ page }, use) => {
      const violations: string[] = [];
      page.on("console", (message) => {
        if (/Content Security Policy|Refused to (apply|execute|load|connect)/i.test(message.text())) violations.push(message.text());
      });
      await use(violations);
      expect(violations, "CSP violations reported by the browser").toEqual([]);
    },
    { auto: true },
  ],
});

function expectHardened(response: APIResponse | Response): void {
  const headers = response.headers();
  for (const [name, value] of Object.entries(SECURITY_HEADERS)) expect(headers[name.toLowerCase()], name).toBe(value);
  expect(headers["cache-control"]).toBe("no-store");
  expect(headers["set-cookie"]).toBeUndefined();
  expect(headers["x-request-id"]).toMatch(UUID_V7);
}

async function submit(page: Page, text: string): Promise<Response> {
  await page.goto("/");
  await page.getByLabel("Tekst do oceny").fill(text);
  const [response] = await Promise.all([
    page.waitForResponse((r) => r.url().endsWith("/analyze"), { timeout: 40_000 }),
    page.getByRole("button", { name: "Oceń styl tekstu" }).click(),
  ]);
  return response;
}

test("GET /healthz answers ok", async ({ request }) => {
  const response = await request.get("/healthz");
  expect(response.status()).toBe(200);
  expect(await response.json()).toEqual({ status: "ok" });
  expectHardened(response);
});

for (const [path, heading] of [
  ["/", "Ocena stylu tekstu"],
  ["/methodology", "Jak działa ocena"],
  ["/privacy", "Prywatność"],
] as const) {
  test(`GET ${path} is complete, hardened and not in demonstration mode`, async ({ page }) => {
    const response = await page.goto(path);
    if (!response) throw new Error("no response");
    expect(response.status()).toBe(200);
    expectHardened(response);
    await expect(page.getByRole("heading", { level: 1 })).toHaveText(heading);
    await expect(page.locator("[data-demo-mode]")).toHaveCount(0);
  });
}

test("the stylesheet and every font in it are served with a hash and immutable caching", async ({ page, request }) => {
  await page.goto("/");
  const href = (await page.locator('link[rel="stylesheet"]').getAttribute("href")) ?? "";
  expect(href).toMatch(/^\/assets\/web\.[0-9a-f]{10}\.css$/);
  const response = await request.get(href);
  expect(response.status()).toBe(200);
  expect(response.headers()["cache-control"]).toBe("public, max-age=31536000, immutable");
  const fonts = [...(await response.text()).matchAll(/url\(["']?\.\/(fonts\/[^)"']+)["']?\)/g)].map((m) => `/assets/${m[1] ?? ""}`);
  expect(fonts.length).toBeGreaterThan(0);
  for (const font of fonts) expect((await request.get(font)).status(), font).toBe(200);
});

test("an unknown address gives the 404 page with a request id", async ({ page }) => {
  const response = await page.goto("/no-such-page");
  if (!response) throw new Error("no response");
  expect(response.status()).toBe(404);
  expectHardened(response);
  await expect(page.getByText("Identyfikator zgłoszenia")).toBeVisible();
});

test("an empty text is rejected by the Worker itself (422)", async ({ request }) => {
  const response = await request.post("/analyze", { form: { text: " " }, headers: { "HX-Request": "true" } });
  expect(response.status()).toBe(422);
  expectHardened(response);
});

test("without the Worker secrets an evaluation is a controlled 503", async ({ page }) => {
  test.skip(REMOTE_EVAL, "E2E_REMOTE_EVAL=1: the service is configured");
  const response = await submit(page, SMOKE_TEXT);
  expect(response.status(), "200 here means the secrets are set: run with E2E_REMOTE_EVAL=1 (runbook z02-integracja.md)").toBe(503);
  expectHardened(response);
  await expect(page.locator('[data-error-status="503"]')).toContainText("Identyfikator zgłoszenia");
});

test("evaluates a marked synthetic text with the real service (Z02)", async ({ page }, testInfo) => {
  test.skip(!REMOTE_EVAL, "set E2E_REMOTE_EVAL=1 after M07 and the Worker secrets");
  const marker = `ZNACZNIK-WN10-${crypto.randomUUID()}`;
  let response = await submit(page, `${SMOKE_TEXT}\n\n${marker}`);
  // A cold start may pass the 28 s limit once; the panel tells the user to retry as well.
  if (response.status() === 504) response = await submit(page, `${SMOKE_TEXT}\n\n${marker}`);
  expect(response.status()).toBe(200);
  expectHardened(response);

  const result = page.locator("#result");
  await expect(result.locator("[data-category]")).toBeVisible();
  await expect(result.locator("[data-shap-list] > li")).toHaveCount(5);
  await expect(result.locator("[data-disclaimer]")).toBeVisible();
  expect(page.url()).not.toContain(marker);

  // What the WN-10 search in the logs needs. Both values are synthetic.
  const requestId = response.headers()["x-request-id"] ?? "";
  testInfo.annotations.push({ type: "wn10-marker", description: marker }, { type: "request-id", description: requestId });
  console.log(`WN-10: marker=${marker} request_id=${requestId}`);
});
