// Actions behind flags: models (S6, admin.models.actions-enabled) and chunk retry (S14, admin.runs.chunk-retry-enabled).
// Off (the default outside the fake profile): no buttons, no dialogs and 404 for the confirmation pages and commands,
// so nothing can start a procedure the backend does not have yet.
import { expect, expectAccessible, postFromElsewhere, runStatus, startRun, test } from "../src/fixtures.ts";

test.use({ appArgs: ["--admin.models.actions-enabled=false", "--admin.runs.chunk-retry-enabled=false"] });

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

test("with the flag off a failed chunk is listed without a retry and the retry addresses answer 404", async ({ page }) => {
  const run = await startRun(page);
  await expect(runStatus(page)).toHaveAttribute("data-status", "GENERATING", { timeout: 20_000 });
  await page.goto(`${run}/jobs`);
  await expect(page.locator('#run-jobs tr[data-state="FAILED"]')).toHaveCount(1);
  await expect(page.locator("#retry-chunks, dialog")).toHaveCount(0);
  await expectAccessible(page, "job list without retry");
  expect(await postFromElsewhere(page, `${run}/chunks/retry`)).toBe(404);
  expect((await page.goto(`${run}/chunks/retry/confirm`))?.status()).toBe(404);
});
