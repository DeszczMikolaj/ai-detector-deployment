// The ready texts of the interpretation test (P14): each passes the browser pre-check and
// gets the answer that docs/research/p14-test-interpretacji.md promises to the moderator.
import { readFileSync } from "node:fs";
import type { Locator, Page } from "@playwright/test";
import { expect, test } from "./fixtures.ts";

const textOf = (n: number) => readFileSync(new URL(`../demo/przypadek-${String(n)}.txt`, import.meta.url), "utf8");

async function evaluateCase(page: Page, n: number): Promise<Locator> {
  await page.goto("/");
  await page.getByLabel("Tekst do oceny").fill(textOf(n));
  await page.getByRole("button", { name: "Oceń styl tekstu" }).click();
  return page.locator("#result");
}

for (const [n, category, flags] of [
  [1, "ambiguous", 0],
  [2, "human_style", 0],
  [4, "ai_style", 0],
  [5, "ai_style", 1],
] as const) {
  test(`case ${String(n)} shows ${category}`, async ({ page }) => {
    const result = await evaluateCase(page, n);
    await expect(result.locator(`[data-category="${category}"]`)).toBeVisible();
    await expect(result.locator("[data-flags]")).toHaveCount(flags);
  });
}

test("case 3 is rejected as too short", async ({ page }) => {
  const result = await evaluateCase(page, 3);
  await expect(result.locator('[data-error-status="422"]')).toContainText("Tekst jest za krótki");
});

test("the demonstration footer is absent outside npm run demo", async ({ page }) => {
  await page.goto("/");
  await expect(page.locator("[data-demo-mode]")).toHaveCount(0);
});
