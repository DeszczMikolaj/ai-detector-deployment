// WN-10 for samples: a unique marker in the sample text appears in no log, URL, header, cookie or browser storage.
// Security headers on every page. Controls at the end prove that the guards can fail.
import AxeBuilder from "@axe-core/playwright";
import type { Page } from "@playwright/test";
import type { App } from "../src/app.ts";
import { expect, test } from "../src/fixtures.ts";

const marker = () => `ZNACZNIK-WN10-${crypto.randomUUID()}`;

/** The access log line is written after the response; wait for it before searching the log. */
async function logAfter(app: App, requestId: string | undefined): Promise<string> {
  expect(requestId).toMatch(/^[0-9a-f-]{36}$/);
  await expect.poll(() => app.log().includes(requestId ?? "missing"), { message: "access log of the last request" }).toBe(true);
  return app.log();
}

async function expectNoClientState(page: Page, secret: string): Promise<void> {
  expect(JSON.stringify(await page.context().cookies())).not.toContain(secret);
  const state = await page.evaluate(async () => ({
    local: Object.fromEntries(Object.entries(localStorage)),
    session: Object.fromEntries(Object.entries(sessionStorage)),
    caches: "caches" in window ? await caches.keys() : [],
    history: JSON.stringify(history.state),
  }));
  expect(state.local).toEqual({});
  expect(state.caches).toEqual([]);
  expect(JSON.stringify(state)).not.toContain(secret);
}

test("WN-10: the sample text stays out of logs, URLs, headers, cookies and browser storage", async ({ page, app }) => {
  const secret = marker();
  const text = `${secret} Zdanie napisane ręcznie na potrzeby testu, z opisem pogody i drogi do pracy.`;
  const traffic: string[] = [];
  page.on("request", (r) => traffic.push(r.url(), r.headers().referer ?? ""));
  page.on("response", (r) => traffic.push(JSON.stringify(r.headers())));

  // Rejected form (the text returns in the body), created sample, duplicate, drawer, decision, import, overview, audit.
  await page.goto("/admin/samples/new");
  await page.getByLabel("Tekst próbki").fill(text);
  await page.getByLabel("Domena (kod)").fill("Zła Domena");
  await page.getByRole("button", { name: "Dodaj próbkę" }).click();
  await expect(page.getByLabel("Domena (kod)")).toHaveAttribute("aria-invalid", "true");
  await page.getByLabel("Domena (kod)").fill("blog");
  await page.getByRole("button", { name: "Dodaj próbkę" }).click();
  await page.waitForURL(/done=added$/);
  await expect(page.getByText(secret)).toBeVisible();
  await expectNoClientState(page, secret);

  await page.goto("/admin/samples/new");
  await page.getByLabel("Tekst próbki").fill(text);
  await page.getByRole("button", { name: "Dodaj próbkę" }).click();
  await expect(page.getByRole("link", { name: "Otwórz istniejącą próbkę" })).toBeVisible();

  await page.goto("/admin/samples/import");
  await page.getByLabel("Plik JSON Lines (.jsonl)").setInputFiles({
    name: "p.jsonl",
    mimeType: "application/x-ndjson",
    buffer: Buffer.from(`${JSON.stringify({ text })}\n${JSON.stringify({ text: `${text} Wariant.` })}\n{"text": "${secret}`),
  });
  await page.getByRole("button", { name: "Importuj" }).click();
  await expect(page.getByText("Rekordy: 3, przyjęte: 1, odrzucone: 2.")).toBeVisible();

  await page.goto("/admin/samples?status=PENDING");
  await expect(page.locator("#samples")).not.toContainText(secret);
  await page.locator("#samples tbody th a").first().click();
  await expect(page.locator("#sample-detail")).toContainText(secret);
  await page.getByRole("button", { name: "Zatwierdź próbkę" }).click();
  await expect(page.locator("#sample-detail").getByRole("status")).toContainText("zatwierdzona");
  for (const path of ["/admin", "/admin/audit"]) {
    await page.goto(path);
    await expect(page.locator("body")).not.toContainText(secret);
  }
  await expectNoClientState(page, secret);

  const last = await page.goto("/admin/samples");
  const log = await logAfter(app, last?.headers()["x-request-id"]);
  expect(log).not.toContain(secret);
  expect(log).not.toContain("Zdanie napisane ręcznie");
  expect(traffic.filter((entry) => entry.includes(secret))).toEqual([]);
  // The log does describe the same requests, by route pattern and without identifiers.
  const entries = log.split("\n").filter((line) => line.includes("http_request"));
  expect(entries.some((line) => line.includes("/admin/samples/{id}"))).toBe(true);
});

test("pages and fragments carry the security headers and are not cached", async ({ page }) => {
  for (const path of ["/login", "/admin", "/admin/models/v2", "/admin/samples/8", "/admin/runs/1", "/admin/audit", "/admin/brak"]) {
    const response = await page.goto(path);
    const headers = response?.headers() ?? {};
    const csp = headers["content-security-policy"] ?? "";
    expect(csp, path).toContain("default-src 'none'");
    expect(csp, path).toContain("frame-ancestors 'none'");
    expect(csp, path).not.toMatch(/unsafe-|\*/);
    expect(headers["cache-control"], path).toBe("no-store");
    expect(headers["x-content-type-options"], path).toBe("nosniff");
    expect(headers["referrer-policy"], path).toBe("same-origin");
    expect(headers["permissions-policy"], path).toBeTruthy();
    expect(headers["x-request-id"], path).toMatch(/^[0-9a-f-]{36}$/);
  }
  for (const path of ["/admin/fragments/overview-status?v=0", "/admin/runs/1/fragments/status?v=0", "/admin/samples"]) {
    const response = await page.request.get(path, { headers: { "HX-Request": "true" } });
    expect(response.headers()["cache-control"], path).toBe("no-store");
    expect(response.headers().vary, path).toContain("HX-Request");
    expect(await response.text(), path).not.toContain("<html");
  }
});

test("control: the CSP guard sees a violation", async ({ page, cspViolations }) => {
  await page.goto("/admin");
  await page.evaluate(() => {
    document.body.insertAdjacentHTML("beforeend", '<p style="color: red">x</p>');
  });
  await expect.poll(() => cspViolations.length).toBeGreaterThan(0);
  // Expected here; everywhere else it fails the test.
  cspViolations.length = 0;
});

test("control: axe sees a missing label and the searched log is the live one", async ({ page, app }) => {
  await page.goto("/admin/samples/new");
  await page.locator('label[for="sample-text"]').evaluate((label) => {
    label.remove();
  });
  const results = await new AxeBuilder({ page }).analyze();
  expect(results.violations.map((v) => v.id)).toContain("label");
  // The route pattern of this page is in the log the marker test reads.
  await expect.poll(() => app.log().includes("/admin/samples/new")).toBe(true);
});
