// UC-K1 "Ocena tekstu" with and without JavaScript (etap IV, tab. 2).
import { expect, sampleText, test } from "./fixtures.ts";

test.describe("UC-K1 with JavaScript (htmx)", () => {
  test("evaluates a text and shows the result without leaving the page", async ({ page }) => {
    const text = sampleText();
    await page.goto("/");
    const submit = page.getByRole("button", { name: "Oceń styl tekstu" });
    await expect(submit).toBeDisabled();
    await page.getByLabel("Tekst do oceny").fill(text);
    await expect(submit).toBeEnabled();
    await submit.click();

    const result = page.locator("#result");
    await expect(result.locator('[data-category="ai_style"]')).toBeVisible();
    await expect(page.locator("#result-title")).toBeFocused();
    await expect(result.locator("[data-shap-list] > li")).toHaveCount(5);
    await expect(result.locator("[data-disclaimer]")).toBeVisible();
    // No hx-push-url: the result never gets an address, and the text stays in the form.
    expect(new URL(page.url()).pathname).toBe("/");
    await expect(page.getByLabel("Tekst do oceny")).toHaveValue(text);
  });

  test("shows 'wynik modelu' for an uncalibrated model and the OOD flag", async ({ page }) => {
    await page.goto("/");
    await page.getByLabel("Tekst do oceny").fill(sampleText("E2E-FIXTURE:ok-uncalibrated"));
    await page.getByRole("button", { name: "Oceń styl tekstu" }).click();
    await expect(page.locator("#result [data-score]")).toContainText("Wynik modelu");
    await expect(page.locator("#result [data-score]")).not.toContainText("P(AI)");

    await page.getByLabel("Tekst do oceny").fill(sampleText("E2E-FIXTURE:ok-windows-ai-ood"));
    await page.getByRole("button", { name: "Oceń styl tekstu" }).click();
    await expect(page.locator("#result [data-flags]")).toBeVisible();
  });

  test("says after 3 s that the model may be starting (cold start)", async ({ page }) => {
    await page.goto("/");
    await page.getByLabel("Tekst do oceny").fill(sampleText("E2E-DELAY:4500"));
    await page.getByRole("button", { name: "Oceń styl tekstu" }).click();
    // Screen readers get the same texts through the live region (B4).
    await expect(page.getByRole("status").filter({ hasText: "Trwa ocena tekstu." })).toHaveCount(1);
    await expect(page.locator("[data-cold-start]")).toBeVisible({ timeout: 4_500 });
    await expect(page.locator("[data-evaluate-status]")).toHaveText(/^Model się uruchamia\./);
    await expect(page.locator("#result [data-category]")).toBeVisible();
    await expect(page.locator("[data-cold-start]")).toBeHidden();
    await expect(page.locator("[data-evaluate-status]")).toHaveText("");
  });

  test("works with the keyboard alone", async ({ page }) => {
    await page.goto("/");
    await page.getByLabel("Tekst do oceny").focus();
    await page.keyboard.insertText(sampleText());
    await page.keyboard.press("Tab");
    await expect(page.getByRole("link", { name: "Jak chronimy tekst" })).toBeFocused();
    await page.keyboard.press("Tab");
    await expect(page.getByRole("button", { name: "Oceń styl tekstu" })).toBeFocused();
    await page.keyboard.press("Enter");
    await expect(page.locator("#result-title")).toBeFocused();
  });
});

test.describe("UC-K1 without JavaScript", () => {
  test.use({ javaScriptEnabled: false });

  test("posts the form and gets the full page with the result and the text kept", async ({ page }) => {
    const text = sampleText();
    await page.goto("/");
    await page.getByLabel("Tekst do oceny").fill(text);
    const [response] = await Promise.all([
      page.waitForResponse((r) => r.url().endsWith("/analyze")),
      page.getByRole("button", { name: "Oceń styl tekstu" }).click(),
    ]);
    expect(response.status()).toBe(200);
    expect(response.headers()["cache-control"]).toBe("no-store");
    await expect(page.locator('#result [data-category="ai_style"]')).toBeVisible();
    await expect(page.getByLabel("Tekst do oceny")).toHaveValue(text);
    expect(new URL(page.url()).search).toBe("");
  });
});
