// Accessibility (megaprompt §5, WCAG 2.2 AA): axe-core reports no violations on every
// page and state of the client panel, with and without JavaScript.
import { expect, expectNoAxeViolations, sampleText, test } from "./fixtures.ts";

for (const path of ["/", "/methodology", "/privacy", "/no-such-page"]) {
  test(`axe: ${path}`, async ({ page }) => {
    await page.goto(path);
    await expectNoAxeViolations(page);
  });
}

for (const fixture of ["ok-whole-ai", "ok-whole-human", "ok-whole-ambiguous", "ok-uncalibrated", "ok-windows-ai-ood"]) {
  test(`axe: result ${fixture}, with the technical details open`, async ({ page }) => {
    await page.goto("/");
    await page.getByLabel("Tekst do oceny").fill(sampleText(`E2E-FIXTURE:${fixture}`));
    await page.getByRole("button", { name: "Oceń styl tekstu" }).click();
    await expect(page.locator("#result [data-category]")).toBeVisible();
    await expectNoAxeViolations(page);
    await page.locator("[data-tech-details] > summary").click();
    await expectNoAxeViolations(page);
  });
}

test("axe: error box with the retry button", async ({ page }) => {
  await page.goto("/");
  await page.getByLabel("Tekst do oceny").fill(sampleText("E2E-DROP"));
  await page.getByRole("button", { name: "Oceń styl tekstu" }).click();
  await expect(page.locator("[data-error-status]")).toBeVisible();
  await expectNoAxeViolations(page);
});

// axe needs JavaScript, so the page a browser without JavaScript gets (POST /analyze,
// no HX-Request) is fetched as is and served back at a same-origin URL for the audit.
test("axe: full result page served to browsers without JavaScript", async ({ page }) => {
  const answer = await page.request.post("/analyze", { form: { text: sampleText("E2E-FIXTURE:ok-windows-ai-ood") } });
  expect(answer.status()).toBe(200);
  const html = await answer.text();
  expect(html).toContain("<!DOCTYPE html>");
  await page.route("**/e2e-no-js-result", (route) =>
    route.fulfill({ status: 200, body: html, headers: { "Content-Type": "text/html; charset=utf-8", "Content-Security-Policy": answer.headers()["content-security-policy"] ?? "" } }),
  );
  await page.goto("/e2e-no-js-result");
  await expect(page.locator("#result [data-category]")).toBeVisible();
  await expectNoAxeViolations(page);
});
