// Releases of the evaluation service (#113): form errors without starting a release. The view belongs to M02.
import { expect, expectAccessible, responseTo, test } from "../src/fixtures.ts";

test("a wrong image tag is refused with 422 at the field and nothing is released", async ({ page }) => {
  await page.goto("/admin/releases");
  const form = page.locator('form[action="/admin/releases/code"]');
  // The browser checks the pattern first; switch that off to reach the server rule.
  await form.evaluate((element: HTMLFormElement) => {
    element.noValidate = true;
  });
  const tag = page.getByLabel("Tag obrazu");
  await tag.fill("latest");
  const refused = await responseTo(page, "/admin/releases/code", () => page.getByRole("button", { name: "Wydaj kod" }).click());

  expect(refused.status()).toBe(422);
  await expect(tag).toHaveAttribute("aria-invalid", "true");
  await expect(tag).toHaveValue("latest");
  await expect(page.locator("#imageTag-error")).toContainText("od 7 do 40 znaków");
  await expect(page.locator("main")).toContainText("Nie było jeszcze wydań z panelu.");
  await expectAccessible(page, "release form with a field error");
});
