// Privacy of the client text (WN-10, megaprompt §2.4): after an evaluation the text is not
// in the URL, cookies, localStorage, sessionStorage, Cache Storage or the Worker logs, and
// every HTML answer is no-store.
import { readFileSync } from "node:fs";
import type { Page } from "@playwright/test";
import { expect, sampleText, test } from "./fixtures.ts";
import { WORKER_LOG } from "./settings.ts";

/** Unique per run, so an old log line can never satisfy the test. */
const marker = () => `ZNACZNIK-WN10-${crypto.randomUUID()}`;

async function expectNoClientState(page: Page, secret: string): Promise<void> {
  expect(page.url()).not.toContain(secret);
  expect(await page.context().cookies()).toEqual([]);
  const state = await page.evaluate(async () => ({
    local: localStorage.length,
    session: Object.fromEntries(Object.entries(sessionStorage)),
    caches: "caches" in window ? (await caches.keys()).length : 0,
  }));
  // htmx keeps only the current path for its history support (historyCacheSize: 0).
  expect(state).toEqual({ local: 0, session: { "htmx-current-path-for-history": "/" }, caches: 0 });
  expect(JSON.stringify(state)).not.toContain(secret);
}

/** The Worker writes logs asynchronously; wait until the request shows up, then search. */
async function workerLogAfter(requestId: string): Promise<string> {
  let log = "";
  await expect
    .poll(
      () => {
        log = readFileSync(WORKER_LOG, "utf8");
        return log.includes(requestId);
      },
      { timeout: 10_000, message: `request ${requestId} in ${WORKER_LOG}` },
    )
    .toBe(true);
  return log;
}

test("WN-10 with JavaScript: the marker is nowhere but in the form", async ({ page }) => {
  const secret = marker();
  const urls: string[] = [];
  const htmlCacheHeaders: (string | undefined)[] = [];
  page.on("request", (r) => urls.push(r.url()));
  page.on("response", (r) => {
    if ((r.headers()["content-type"] ?? "").startsWith("text/html")) htmlCacheHeaders.push(r.headers()["cache-control"]);
  });

  await page.goto("/");
  await page.getByLabel("Tekst do oceny").fill(sampleText(secret));
  const [response] = await Promise.all([
    page.waitForResponse((r) => r.url().endsWith("/analyze")),
    page.getByRole("button", { name: "Oceń styl tekstu" }).click(),
  ]);
  await expect(page.locator("#result [data-category]")).toBeVisible();
  const requestId = response.headers()["x-request-id"] ?? "";
  expect(requestId).toMatch(/^[0-9a-f-]{36}$/);

  for (const url of urls) expect(url).not.toContain(secret);
  expect(htmlCacheHeaders.length).toBeGreaterThan(0);
  for (const value of htmlCacheHeaders) expect(value).toBe("no-store");
  for (const [name, value] of Object.entries(response.headers())) expect(`${name}: ${value}`).not.toContain(secret);
  await expectNoClientState(page, secret);

  const log = await workerLogAfter(requestId);
  expect(log).not.toContain(secret);
  expect(log).not.toContain("syntetyczne zdanie testowe");
  // The log does carry the technical facts of the same evaluation.
  const entries = log.split("\n").filter((line) => line.includes(`"request_id":"${requestId}"`) && line.includes('"event":"evaluation"'));
  expect(entries).toHaveLength(1);
  expect(entries[0]).toContain('"char_count":');
});

test.describe("without JavaScript", () => {
  test.use({ javaScriptEnabled: false });

  test("WN-10: the marker is not in the URL, cookies or Worker logs after a form post", async ({ page }) => {
    const secret = marker();
    await page.goto("/");
    await page.getByLabel("Tekst do oceny").fill(sampleText(secret));
    const [response] = await Promise.all([
      page.waitForResponse((r) => r.url().endsWith("/analyze")),
      page.getByRole("button", { name: "Oceń styl tekstu" }).click(),
    ]);
    await expect(page.locator("#result [data-category]")).toBeVisible();
    expect(page.url()).not.toContain(secret);
    expect(await page.context().cookies()).toEqual([]);
    const log = await workerLogAfter(response.headers()["x-request-id"] ?? "missing");
    expect(log).not.toContain(secret);
  });
});

test("every page is served with the hardened headers and a strict CSP", async ({ page }) => {
  for (const path of ["/", "/methodology", "/privacy"]) {
    const response = await page.goto(path);
    const headers = response?.headers() ?? {};
    expect(headers["content-security-policy"]).toContain("default-src 'none'");
    expect(headers["content-security-policy"]).not.toContain("unsafe-inline");
    expect(headers["cache-control"]).toBe("no-store");
    expect(headers["referrer-policy"]).toBe("no-referrer");
    expect(headers["x-content-type-options"]).toBe("nosniff");
  }
});
