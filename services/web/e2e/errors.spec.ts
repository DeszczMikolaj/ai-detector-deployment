// UC-K4 "Obsługa błędu i ponowienie" (etap IV, tab. 2 and tab. 11): the text always stays
// in the form, the error says what to do, and the retry works with and without JavaScript.
import { expect, sampleText, test } from "./fixtures.ts";

const submitButton = "Oceń styl tekstu";

test.describe("UC-K4 with JavaScript", () => {
  test("retries after a 502 and then shows the result", async ({ page }) => {
    const text = sampleText(`E2E-FAIL-ONCE:js-502-${crypto.randomUUID()}`);
    await page.goto("/");
    await page.getByLabel("Tekst do oceny").fill(text);
    await page.getByRole("button", { name: submitButton }).click();

    const box = page.locator('[data-error-status="502"]');
    await expect(box).toBeVisible();
    await expect(page.locator("#error-box-title")).toBeFocused();
    await expect(box).toContainText("Identyfikator zgłoszenia");
    await expect(page.getByLabel("Tekst do oceny")).toHaveValue(text);

    await box.getByRole("button", { name: "Spróbuj ponownie" }).click();
    await expect(page.locator("#result [data-category]")).toBeVisible();
    await expect(page.locator("[data-error-status]")).toHaveCount(0);
  });

  for (const [control, status, title] of [
    ["E2E-FIXTURE:problem-text-too-short", 422, "Tekst jest za krótki"],
    ["E2E-FIXTURE:problem-text-not-polish", 422, "Tekst nie jest po polsku"],
    ["E2E-FIXTURE:problem-text-too-long", 413, "Tekst jest za długi"],
  ] as const) {
    test(`asks to fix the text for ${control}`, async ({ page }) => {
      await page.goto("/");
      await page.getByLabel("Tekst do oceny").fill(sampleText(control));
      await page.getByRole("button", { name: submitButton }).click();
      const box = page.locator(`[data-error-status="${String(status)}"]`);
      await expect(box).toContainText(title);
      await expect(box.getByRole("button", { name: "Spróbuj ponownie" })).toHaveCount(0);
      await box.getByRole("link", { name: "Popraw tekst" }).click();
      expect(new URL(page.url()).hash).toBe("#text");
    });
  }

  for (const [control, status, title] of [
    ["E2E-DROP", 503, "Usługa oceny jest chwilowo niedostępna"],
    ["E2E-THROTTLE", 429, "Usługa oceny jest obciążona"],
  ] as const) {
    test(`offers a retry for ${control}`, async ({ page }) => {
      await page.goto("/");
      await page.getByLabel("Tekst do oceny").fill(sampleText(control));
      await page.getByRole("button", { name: submitButton }).click();
      const box = page.locator(`[data-error-status="${String(status)}"]`);
      await expect(box).toContainText(title);
      await expect(box.getByRole("button", { name: "Spróbuj ponownie" })).toBeVisible();
    });
  }

  // EVAL_LIMITER counts in fixed 60 s windows, so 11 requests may straddle two windows and
  // all pass. What always holds: at least 10 pass before the first 429, and 21 requests
  // cannot fit into one window without a 429.
  test("stops the Worker rate limit after 10 evaluations per minute (429 with Retry-After)", async ({ page }) => {
    await page.goto("/");
    const form = { text: sampleText() };
    const saturate = async (): Promise<number[]> => {
      const statuses: number[] = [];
      while (statuses.length < 21 && !statuses.includes(429)) {
        statuses.push((await page.request.post("/analyze", { form, headers: { "HX-Request": "true" } })).status());
      }
      return statuses;
    };

    const statuses = await saturate();
    const firstLimited = statuses.indexOf(429);
    expect(firstLimited, statuses.join(",")).toBeGreaterThanOrEqual(10);
    expect(statuses.slice(0, firstLimited).every((s) => s === 200)).toBe(true);

    // The form right after the limit was reached; a window could roll over in between,
    // so the bucket is filled again once if the form got through.
    const submit = async () => {
      await page.getByLabel("Tekst do oceny").fill(form.text);
      const [response] = await Promise.all([
        page.waitForResponse((r) => r.url().endsWith("/analyze")),
        page.getByRole("button", { name: submitButton }).click(),
      ]);
      return response;
    };
    let response = await submit();
    if (response.status() === 200) {
      await saturate();
      response = await submit();
    }
    expect(response.status()).toBe(429);
    expect(response.headers()["retry-after"]).toBe("60");
    await expect(page.locator('[data-error-status="429"]')).toContainText("Za dużo ocen w krótkim czasie");
  });

  test("gives up after 28 s with the cold-start message (504)", async ({ page }) => {
    test.slow();
    await page.goto("/");
    await page.getByLabel("Tekst do oceny").fill(sampleText("E2E-HANG"));
    await page.getByRole("button", { name: submitButton }).click();
    const box = page.locator('[data-error-status="504"]');
    await expect(box).toContainText("Model się uruchamia", { timeout: 40_000 });
    await expect(box.getByRole("link", { name: /Dlaczego pierwsza ocena trwa dłużej/ })).toHaveAttribute("href", "/methodology#zimny-start");
    await expect(box.getByRole("button", { name: "Spróbuj ponownie" })).toBeVisible();
  });
});

test.describe("UC-K4 without JavaScript", () => {
  test.use({ javaScriptEnabled: false });

  test("retries after a 502 with a plain form post and keeps the text", async ({ page }) => {
    const text = sampleText(`E2E-FAIL-ONCE:nojs-502-${crypto.randomUUID()}`);
    await page.goto("/");
    await page.getByLabel("Tekst do oceny").fill(text);
    await page.getByRole("button", { name: submitButton }).click();
    await expect(page.locator('[data-error-status="502"]')).toBeVisible();
    await expect(page.getByLabel("Tekst do oceny")).toHaveValue(text);

    await page.getByRole("button", { name: "Spróbuj ponownie" }).click();
    await expect(page.locator("#result [data-category]")).toBeVisible();
    await expect(page.getByLabel("Tekst do oceny")).toHaveValue(text);
  });
});
