// UC-A8 (promotion), UC-A9 (rollback) and rejection of a challenger, with and without JavaScript.
import { challengerReady, expect, expectAccessible, promotionStatus, responseTo, runStatus, test } from "../src/fixtures.ts";

test("UC-A8: promotion needs the typed version, shows honest progress and ends with a new champion", async ({ page }) => {
  const run = await challengerReady(page);
  await page.goto("/admin/models/v3");
  await expect(page.locator("#gates tbody tr")).toHaveCount(6);
  await expectAccessible(page, "challenger with a report");

  await page.getByRole("link", { name: "Promuj v3…" }).click();
  const dialog = page.getByRole("dialog");
  const version = dialog.getByLabel(/Wpisz wersję v3/);
  await expect(version).toBeFocused();
  expect(new URL(page.url()).pathname, "the dialog opens in place").toBe("/admin/models/v3");
  const box = await dialog.boundingBox();
  const viewport = page.viewportSize();
  expect(box && viewport && Math.abs(box.x * 2 + box.width - viewport.width), "the dialog is centred").toBeLessThan(20);
  expect(box?.y).toBeGreaterThan(20);
  await expectAccessible(page, "promotion dialog");

  await version.fill("3");
  const refused = await responseTo(page, "/admin/models/v3/promote", () => page.keyboard.press("Enter"));
  expect(refused.status()).toBe(422);
  await expect(dialog, "the dialog stays open with the error").toBeVisible();
  await expect(version).toBeFocused();
  await expect(version).toHaveAccessibleDescription(/nie zgadza się z promowanym modelem/);
  await expectAccessible(page, "promotion dialog with a field error");

  const polls: number[] = [];
  page.on("response", (r) => {
    if (r.url().includes("/fragments/status")) polls.push(r.status());
  });
  await version.fill("v3");
  await dialog.getByRole("button", { name: "Promuj v3" }).click();
  await page.waitForURL(/\/admin\/promotions\/\d+$/);
  await expect(promotionStatus(page)).toHaveAttribute("data-status", "RUNNING");
  await expect(page.getByRole("progressbar")).not.toHaveAttribute("aria-valuenow");
  await expect(page.getByRole("main").locator("[aria-current]"), "no step is marked as current (D1)").toHaveCount(0);
  await expectAccessible(page, "promotion in progress");

  await expect(promotionStatus(page)).toHaveAttribute("data-status", "DONE", { timeout: 30_000 });
  await expect(promotionStatus(page)).toContainText("Championem jest teraz model v3.");
  expect(polls.filter((status) => status === 286)).toHaveLength(1);
  expect(new Set(polls)).toEqual(new Set([200, 286]));
  await expectAccessible(page, "finished promotion");

  await page.goto("/admin");
  await expect(page.locator("#champion-title + p")).toHaveText("v3");
  await page.goto(run);
  await expect(runStatus(page)).toHaveAttribute("data-status", "PROMOTED");
  await expect(runStatus(page), "a terminal run does not poll").not.toHaveAttribute("hx-trigger");

  // The previous champion can be restored, this time successfully.
  await page.goto("/admin/models/v2");
  await page.getByRole("link", { name: "Przywróć v2…" }).click();
  await page.getByRole("dialog").getByRole("button", { name: "Przywróć v2" }).click();
  await expect(promotionStatus(page)).toHaveAttribute("data-status", "DONE", { timeout: 30_000 });
  await expect(promotionStatus(page)).toContainText("Championem jest teraz model v2.");
});

test("a champion changed in the meantime is a conflict inside the dialog", async ({ page }) => {
  await challengerReady(page);
  await page.goto("/admin/models/v3");
  await page.getByRole("link", { name: "Promuj v3…" }).click();
  const dialog = page.getByRole("dialog");

  // A second tab promotes first; this form still names v2 as the expected champion.
  const other = await page.context().newPage();
  await other.goto("/admin/models/v3/promote/confirm");
  await other.getByLabel(/Wpisz wersję v3/).fill("v3");
  await other.getByRole("button", { name: "Promuj v3" }).click();
  await expect(promotionStatus(other)).toHaveAttribute("data-status", "DONE", { timeout: 30_000 });

  await dialog.getByLabel(/Wpisz wersję v3/).fill("v3");
  const conflict = await responseTo(page, "/admin/models/v3/promote", () =>
    dialog.getByRole("button", { name: "Promuj v3" }).click(),
  );
  expect(conflict.status()).toBe(409);
  await expect(dialog.getByRole("alert")).toContainText("Champion się zmienił.");
  await expect(dialog.getByRole("alert")).toBeFocused();
  await expectAccessible(page, "promotion dialog with a conflict");
});

test("UC-A9: rollback warns about the warm-up; a failed procedure leaves the champion unchanged", async ({ page }) => {
  await page.goto("/admin/models/v1");
  await page.getByRole("link", { name: "Przywróć v1…" }).click();
  const dialog = page.getByRole("dialog");
  await expect(dialog.getByRole("note")).toContainText("Dłuższe rozgrzewanie");
  await expect(dialog.getByRole("note").locator("time")).toHaveAttribute("datetime", /^2026-/);
  await expect(dialog.getByRole("button", { name: "Anuluj" }), "Enter must not start the rollback").toBeFocused();
  await expectAccessible(page, "rollback dialog");

  await dialog.getByRole("button", { name: "Przywróć v1" }).click();
  await expect(promotionStatus(page)).toHaveAttribute("data-status", "FAILED", { timeout: 30_000 });
  await expect(page.getByRole("alert")).toContainText("Champion bez zmian: model v2.");
  await expect(promotionStatus(page)).not.toHaveAttribute("hx-trigger");
  await expectAccessible(page, "failed procedure");
  await page.goto("/admin");
  await expect(page.locator("#champion-title + p")).toHaveText("v2");
});

test("an error outside the form closes the dialog, so its message is readable", async ({ page }) => {
  await page.goto("/admin/models/v1");
  await page.getByRole("link", { name: "Przywróć v1…" }).click();
  const dialog = page.getByRole("dialog");
  await expect(dialog).toBeVisible();
  // A wrong CSRF token: the filter answers 403 before the form handler.
  await page.evaluate(() => {
    document.querySelector('meta[name="_csrf"]')?.setAttribute("content", "example-wrong-token");
    document.querySelector('dialog input[name="_csrf"]')?.setAttribute("value", "example-wrong-token");
  });
  const refused = await responseTo(page, "/admin/models/rollback", () => dialog.getByRole("button", { name: "Przywróć v1" }).click());
  expect(refused.status()).toBe(403);
  await expect(dialog).toBeHidden();
  await expect(page.locator("#toasts .toast")).toBeVisible();
  await expectAccessible(page, "error toast after a closed dialog");
});

test("rejection takes a reason from the list and a description for the last one", async ({ page }) => {
  await challengerReady(page);
  await page.goto("/admin/models/v3");
  await page.getByRole("link", { name: "Odrzuć v3…" }).click();
  const dialog = page.getByRole("dialog");
  await dialog.getByLabel("Powód").selectOption({ label: "Inny powód" });
  const refused = await responseTo(page, "/admin/models/v3/reject", () =>
    dialog.getByRole("button", { name: "Odrzuć v3" }).click(),
  );
  expect(refused.status()).toBe(422);
  await expect(dialog.getByLabel("Opis")).toBeFocused();
  await expectAccessible(page, "rejection dialog with a field error");

  await dialog.getByLabel("Opis").fill("test na nowym zbiorze");
  await dialog.getByRole("button", { name: "Odrzuć v3" }).click();
  await page.waitForURL(/done=rejected/);
  await expect(page.getByText("Challenger v3 odrzucony.")).toBeVisible();
  await expect(page.locator("#actions")).toHaveCount(0);
  await expectAccessible(page, "rejected challenger");

  await page.goto("/admin/audit?action=MODEL_REJECTED");
  await expect(page.locator("#audit tbody tr")).toHaveCount(1);
});

test.describe("without JavaScript", () => {
  test.use({ javaScriptEnabled: false });

  test("promotion works through the confirmation page", async ({ page }) => {
    await challengerReady(page);
    await page.goto("/admin/models/v3");
    await page.getByRole("link", { name: "Promuj v3…" }).click();
    await expect(page).toHaveURL(/\/promote\/confirm$/);
    await page.getByLabel(/Wpisz wersję v3/).fill("v2");
    const refused = await responseTo(page, "/admin/models/v3/promote", () =>
      page.getByRole("button", { name: "Promuj v3" }).click(),
    );
    expect(refused.status()).toBe(422);
    await expect(page.getByLabel(/Wpisz wersję v3/)).toHaveAttribute("aria-invalid", "true");
    await page.getByLabel(/Wpisz wersję v3/).fill("v3");
    await page.getByRole("button", { name: "Promuj v3" }).click();
    await expect(page).toHaveURL(/\/admin\/promotions\/\d+$/);
    await expect(promotionStatus(page)).toHaveAttribute("data-status", /RUNNING|DONE/);
  });

  test("rollback and rejection have confirmation pages", async ({ page }) => {
    await challengerReady(page);
    await page.goto("/admin/models/v3");
    await page.getByRole("link", { name: "Odrzuć v3…" }).click();
    await page.getByLabel("Powód").selectOption("DATA_QUALITY");
    await page.getByRole("button", { name: "Odrzuć v3" }).click();
    await expect(page).toHaveURL(/done=rejected$/);

    await page.goto("/admin/models/v1");
    await page.getByRole("link", { name: "Przywróć v1…" }).click();
    await expect(page.getByRole("note")).toContainText("Dłuższe rozgrzewanie");
    await page.getByRole("button", { name: "Przywróć v1" }).click();
    await expect(page).toHaveURL(/\/admin\/promotions\/\d+$/);
  });
});
