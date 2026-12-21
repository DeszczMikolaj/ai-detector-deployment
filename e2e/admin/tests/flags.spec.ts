// S6: model actions behind admin.models.actions-enabled. Off (the default outside the fake profile): no buttons, no
// dialogs and 404 for the confirmation pages and commands, so nothing can start a procedure before R08.
import { expect, expectAccessible, postFromElsewhere, test } from "../src/fixtures.ts";

test.use({ appArgs: ["--admin.models.actions-enabled=false"] });

test("with the flag off model pages have no actions and the action addresses answer 404", async ({ page }) => {
  for (const version of ["v1", "v2"]) {
    await page.goto(`/admin/models/${version}`);
    await expect(page.locator("#gates, h1").first()).toBeVisible();
    await expect(page.locator("#actions, dialog, a[data-dialog-open]")).toHaveCount(0);
    await expectAccessible(page, `model ${version} without actions`);
  }
  for (const path of ["/admin/models/v2/promote/confirm", "/admin/models/rollback/confirm?target=v1"]) {
    const response = await page.goto(path);
    expect(response?.status(), path).toBe(404);
  }
  expect(await postFromElsewhere(page, "/admin/models/rollback")).toBe(404);
  await page.goto("/admin");
  await expect(page.locator("#champion-title + p")).toHaveText("v2");
});
