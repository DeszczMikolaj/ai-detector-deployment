// WF-C-15 (S14): sample texts with and without JavaScript.
import { expect, expectNoAxeViolations, test } from "./fixtures.ts";

const FIELD = "Tekst do oceny";
const CASUAL = "Wstaw przykład: styl swobodny";
const FORMAL = "Wstaw przykład: styl formalny";

test.describe("with JavaScript", () => {
  test("fills the field in place and makes the text ready to evaluate", async ({ page }) => {
    await page.goto("/");
    await page.getByRole("link", { name: CASUAL }).click();
    await expect(page.getByLabel(FIELD)).toHaveValue(/^W zeszłym tygodniu/);
    await expect(page.getByLabel(FIELD)).toBeFocused();
    await expect(page.getByRole("button", { name: "Oceń styl tekstu" })).toBeEnabled();
    expect(new URL(page.url()).search).toBe("");
    await expectNoAxeViolations(page);

    // One example replaces the other without a question: no own text is lost.
    page.on("dialog", () => {
      throw new Error("unexpected question");
    });
    await page.getByRole("link", { name: FORMAL }).click();
    await expect(page.getByLabel(FIELD)).toHaveValue(/^Miejska zieleń/);
    await page.getByRole("button", { name: "Oceń styl tekstu" }).click();
    await expect(page.locator("#result [data-category]")).toBeVisible();
  });

  test("asks before it replaces own text", async ({ page }) => {
    await page.goto("/");
    await page.getByLabel(FIELD).fill("Mój własny tekst");
    page.once("dialog", (dialog) => void dialog.dismiss());
    await page.getByRole("link", { name: CASUAL }).click();
    await expect(page.getByLabel(FIELD)).toHaveValue("Mój własny tekst");

    page.once("dialog", (dialog) => void dialog.accept());
    await page.getByRole("link", { name: CASUAL }).click();
    await expect(page.getByLabel(FIELD)).toHaveValue(/^W zeszłym tygodniu/);
  });

  test("fits a 320 px screen without horizontal scrolling", async ({ page }) => {
    await page.setViewportSize({ width: 320, height: 640 });
    await page.goto("/");
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true);
  });
});

test.describe("without JavaScript", () => {
  test.use({ javaScriptEnabled: false });

  test("the link loads the page with the example and only its number in the URL", async ({ page }) => {
    await page.goto("/");
    await page.getByRole("link", { name: FORMAL }).click();
    await expect(page.getByLabel(FIELD)).toHaveValue(/^Miejska zieleń/);
    expect(new URL(page.url()).search).toBe("?przyklad=2");
    await page.getByRole("button", { name: "Oceń styl tekstu" }).click();
    await expect(page.locator("#result [data-category]")).toBeVisible();
    expect(new URL(page.url()).search).toBe("");
  });
});
