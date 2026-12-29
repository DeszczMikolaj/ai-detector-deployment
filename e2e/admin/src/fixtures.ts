// Fixtures of the admin panel tests: a fresh application per test and guards that run in every test.
import AxeBuilder from "@axe-core/playwright";
import type { Locator, Page, Response } from "@playwright/test";
import { test as base, expect } from "@playwright/test";
import type { App } from "./app.ts";
import { startApp } from "./app.ts";

export { expect };

export const test = base.extend<{ app: App; appArgs: string[]; signedIn: boolean; cspViolations: string[]; pageErrors: string[]; failedAssets: string[] }>({
  // The fakes keep their state in memory and scenarios change it, so each test gets its own application.
  // Extra Spring Boot arguments for one test or file: test.use({ appArgs: ["--admin.models.actions-enabled=false"] }).
  appArgs: [[], { option: true }],
  app: async ({ appArgs }, use, testInfo) => {
    const app = await startApp(testInfo.outputPath("admin-api.log"), appArgs);
    await use(app);
    await app.stop();
  },
  baseURL: async ({ app }, use) => {
    await use(app.baseURL);
  },
  // Tests start as the administrator, logged in through the real form; test.use({ signedIn: false }) opts out.
  signedIn: [true, { option: true }],
  page: async ({ page, app, signedIn }, use) => {
    if (signedIn) {
      await signIn(page, app.password);
      await expect(page).toHaveURL(/\/admin$/);
    }
    await use(page);
  },
  // Any Content Security Policy violation reported by the browser fails the test (megaprompt §5).
  cspViolations: [
    async ({ page }, use) => {
      const violations: string[] = [];
      page.on("console", (message) => {
        if (/Content Security Policy/i.test(message.text())) violations.push(message.text());
      });
      await use(violations);
      expect(violations, "CSP violations reported by the browser").toEqual([]);
    },
    { auto: true },
  ],
  // A missing font, style or script does not break a page visibly, so it has to fail the test.
  failedAssets: [
    async ({ page }, use) => {
      const failed: string[] = [];
      page.on("response", (r) => {
        const asset = ["font", "stylesheet", "script", "image"].includes(r.request().resourceType());
        if (asset && r.status() >= 400) failed.push(`${String(r.status())} ${r.url()}`);
      });
      await use(failed);
      expect(failed, "assets that could not be loaded").toEqual([]);
    },
    { auto: true },
  ],
  pageErrors: [
    async ({ page }, use) => {
      const errors: string[] = [];
      page.on("pageerror", (error) => errors.push(error.message));
      await use(errors);
      expect(errors, "uncaught JavaScript errors").toEqual([]);
    },
    { auto: true },
  ],
});

export async function signIn(page: Page, password: string): Promise<void> {
  await page.goto("/login");
  await page.getByLabel("Login").fill("admin");
  await page.getByLabel("Hasło").fill(password);
  await page.getByRole("button", { name: "Zaloguj" }).click();
}

/** POST made outside the page (another administrator's action) with the CSRF token of the current page. */
export async function postFromElsewhere(page: Page, path: string): Promise<number> {
  const token = (await page.locator('meta[name="_csrf"]').getAttribute("content")) ?? "";
  const response = await page.request.post(path, { headers: { "X-CSRF-TOKEN": token } });
  return response.status();
}

/** WCAG 2.2 AA rules of axe-core on the current DOM; call it again after an htmx swap. */
export async function expectAccessible(page: Page, state: string): Promise<void> {
  const results = await new AxeBuilder({ page })
    .withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa", "wcag22aa", "best-practice"])
    .analyze();
  const summary = results.violations.map((v) => ({
    id: v.id,
    impact: v.impact,
    nodes: v.nodes.map((n) => `${n.target.join(" ")}: ${n.failureSummary ?? ""}`),
  }));
  expect(summary, `axe violations: ${state}`).toEqual([]);
}

/** Runs the action and returns the response whose path matches (htmx requests are not navigations). */
export async function responseTo(page: Page, path: string | RegExp, action: () => Promise<unknown>): Promise<Response> {
  const [response] = await Promise.all([
    page.waitForResponse((r) => {
      const { pathname } = new URL(r.url());
      return typeof path === "string" ? pathname === path : path.test(pathname);
    }),
    action(),
  ]);
  return response;
}

/** Starts a retraining run from the form and returns the path of its page. */
export async function startRun(page: Page): Promise<string> {
  await page.goto("/admin/runs/new");
  await page.getByRole("radio", { name: /bielik/ }).check();
  await page.getByLabel("Szablon promptu").selectOption("rewrite:3");
  await page.getByRole("button", { name: "Uruchom douczanie" }).click();
  await page.waitForURL(/\/admin\/runs\/\d+$/);
  return new URL(page.url()).pathname;
}

/**
 * Drives the fake run to the decision by polling the status fragment, without waiting for the browser timer. One
 * chunk of the generation always fails in the fakes, so the run needs a retry to go on.
 */
export async function challengerReady(page: Page): Promise<string> {
  const run = await startRun(page);
  await expect
    .poll(
      async () => {
        const response = await page.request.get(`${run}/fragments/status?v=0`, { headers: { "HX-Request": "true" } });
        const status = /data-status="([A-Z_]+)"/.exec(await response.text())?.[1];
        if (status === "GENERATING") await postFromElsewhere(page, `${run}/chunks/retry`);
        return status;
      },
      { intervals: [50] },
    )
    .toBe("AWAITING_DECISION");
  return run;
}

export const runStatus = (page: Page): Locator => page.locator("#run-status");
export const promotionStatus = (page: Page): Locator => page.locator("#promotion-status");
