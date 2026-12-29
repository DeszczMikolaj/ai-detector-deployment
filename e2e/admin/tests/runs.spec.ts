// UC-A5 and UC-A6: start a retraining run and follow its steps until the polling stops.
import { expect, expectAccessible, postFromElsewhere, responseTo, runStatus, startRun, test } from "../src/fixtures.ts";

test("UC-A5: a run goes through every step, waits for the decision and stops polling after it", async ({ page }) => {
  await page.goto("/admin/runs/new");
  await expect(page.locator("#run-preconditions .badge--ok")).toHaveCount(5);
  await expectAccessible(page, "new run form");

  const run = await startRun(page);
  await expect(page.locator('[aria-current="step"]')).toHaveCount(1);
  await expectAccessible(page, "run in progress");

  const polls: number[] = [];
  page.on("response", (r) => {
    if (r.url().includes(`${run}/fragments/status`)) polls.push(r.status());
  });
  // One chunk of the generation fails (WF-P-08): the run waits until the administrator retries it from the job list.
  await expect(runStatus(page)).toHaveAttribute("data-status", "GENERATING", { timeout: 20_000 });
  const jobs = await page.context().newPage();
  await jobs.goto(`${run}/jobs`);
  await expect(jobs.locator('#run-jobs tr[data-state="FAILED"]')).toHaveCount(1);
  await expectAccessible(jobs, "job list with a failed chunk");
  await jobs.getByRole("link", { name: "Ponów nieudane porcje…" }).click();
  await expectAccessible(jobs, "retry dialog");
  await jobs.getByRole("dialog").getByRole("button", { name: "Ponów porcje" }).click();
  await expect(jobs.locator('#run-jobs tr[data-state="FAILED"]')).toHaveCount(0);
  await jobs.close();

  await expect(runStatus(page)).toHaveAttribute("data-status", "AWAITING_DECISION", { timeout: 60_000 });
  await expect(runStatus(page)).toContainText("czeka na decyzję");
  await expectAccessible(page, "run waiting for the decision");
  expect(polls).toContain(200);
  expect(polls).not.toContain(286);
  // Nothing changes while the administrator decides: the state version answers 204.
  await expect.poll(() => polls.at(-1), { timeout: 10_000 }).toBe(204);

  // Decision in a second tab; the run page learns about it from its own polling and then stops.
  const decision = await page.context().newPage();
  await decision.goto("/admin/models/v3");
  await decision.getByRole("link", { name: "Odrzuć v3…" }).click();
  const dialog = decision.getByRole("dialog");
  await dialog.getByLabel("Powód").selectOption("CALIBRATION");
  await dialog.getByRole("button", { name: "Odrzuć v3" }).click();
  await decision.waitForURL(/done=rejected/);

  await expect(runStatus(page)).toHaveAttribute("data-status", "REJECTED", { timeout: 10_000 });
  expect(polls.at(-1)).toBe(286);
  const count = polls.length;
  await page.waitForTimeout(4_000);
  expect(polls.length, "no requests after 286").toBe(count);
});

test("on-demand needs a confirmed cost and a second run is a conflict", async ({ page }) => {
  await page.goto("/admin/runs/new");
  await page.getByRole("radio", { name: /bielik/ }).check();
  await page.getByLabel("Szablon promptu").selectOption("rewrite:3");
  await page.getByRole("radio", { name: /On-demand/ }).check();
  const refused = await responseTo(page, "/admin/runs", () => page.getByRole("button", { name: "Uruchom douczanie" }).click());
  expect(refused.status()).toBe(422);
  const confirm = page.getByRole("checkbox", { name: /kosztuje więcej/ });
  await expect(confirm).toHaveAttribute("aria-invalid", "true");
  await expect(confirm).toBeFocused();
  await expectAccessible(page, "run form with a field error");

  // Another administrator starts a run while this form is open.
  const other = await page.context().newPage();
  await startRun(other);
  await confirm.check();
  const conflict = await responseTo(page, "/admin/runs", () => page.getByRole("button", { name: "Uruchom douczanie" }).click());
  expect(conflict.status()).toBe(409);
  await expect(page.getByRole("alert")).toContainText("Uruchomienie już trwa.");
  await expectAccessible(page, "run form with a conflict");
});

test("WF-P-11: the job list polls every 5 s, keeps an open dialog and stops when the run ends", async ({ page }) => {
  const run = await startRun(page);
  await expect(runStatus(page)).toHaveAttribute("data-status", "GENERATING", { timeout: 20_000 });
  await page.getByRole("link", { name: "Zadania AWS Batch" }).click();
  await expect(page).toHaveURL(new RegExp(`${run}/jobs$`));
  const fragment = `${run}/fragments/jobs`;

  await page.getByRole("link", { name: "Ponów nieudane porcje…" }).click();
  const dialog = page.getByRole("dialog");
  const unchanged = await page.waitForResponse((r) => r.url().includes(fragment), { timeout: 10_000 });
  expect(unchanged.status()).toBe(204);
  await expect(dialog).toBeVisible();

  // Another administrator retries first: the conflict is readable inside the dialog.
  expect(await postFromElsewhere(page, `${run}/chunks/retry`)).toBe(200);
  const conflict = await responseTo(page, `${run}/chunks/retry`, () => dialog.getByRole("button", { name: "Ponów porcje" }).click());
  expect(conflict.status()).toBe(409);
  await expect(dialog.getByRole("alert")).toContainText("nie ma już nieudanych porcji");
  await expectAccessible(page, "retry dialog with a conflict");
  await page.keyboard.press("Escape");

  expect(await postFromElsewhere(page, `${run}/cancel`)).toBe(200);
  const last = await page.waitForResponse((r) => r.url().includes(fragment) && r.status() === 286, { timeout: 15_000 });
  expect(last.status()).toBe(286);
  await expect(page.locator("#run-jobs")).not.toHaveAttribute("hx-trigger");
  await expectAccessible(page, "job list of a cancelled run");
});

test("cancelling asks first and ends the polling", async ({ page }) => {
  const run = await startRun(page);
  await page.getByRole("link", { name: "Anuluj uruchomienie…" }).click();
  const dialog = page.getByRole("dialog");
  await expect(dialog.getByRole("button", { name: "Anuluj", exact: true })).toBeFocused();
  await expectAccessible(page, "cancel dialog");
  await page.keyboard.press("Escape");
  await expect(dialog).toBeHidden();

  await page.getByRole("link", { name: "Anuluj uruchomienie…" }).click();
  await dialog.getByRole("button", { name: "Anuluj uruchomienie" }).click();
  await expect(runStatus(page)).toHaveAttribute("data-status", "CANCELLED");
  await expect(runStatus(page)).not.toHaveAttribute("hx-trigger");
  expect(new URL(page.url()).pathname).toBe(run);
  await expectAccessible(page, "cancelled run");
});

test.describe("without JavaScript", () => {
  test.use({ javaScriptEnabled: false });

  test("a run starts from the plain form and field errors come back as a page", async ({ page }) => {
    await page.goto("/admin/runs/new");
    await page.getByRole("radio", { name: /bielik/ }).check();
    await page.getByLabel("Szablon promptu").selectOption("rewrite:3");
    await page.getByRole("radio", { name: /On-demand/ }).check();
    const refused = await responseTo(page, "/admin/runs", () => page.getByRole("button", { name: "Uruchom douczanie" }).click());
    expect(refused.status()).toBe(422);
    await page.getByRole("radio", { name: /Spot/ }).check();
    await page.getByRole("button", { name: "Uruchom douczanie" }).click();
    await expect(page).toHaveURL(/\/admin\/runs\/\d+$/);
    await expect(runStatus(page)).toHaveAttribute("data-status", /QUEUED|VALIDATING/);

    // Without polling every page load moves the fake run on.
    const run = new URL(page.url()).pathname;
    await expect(async () => {
      await page.goto(`${run}/jobs`);
      await expect(page.locator('#run-jobs tr[data-state="FAILED"]')).toHaveCount(1, { timeout: 100 });
    }).toPass();
    await page.getByRole("link", { name: "Ponów nieudane porcje…" }).click();
    await expect(page).toHaveURL(/\/chunks\/retry\/confirm$/);
    await page.getByRole("button", { name: "Ponów porcje" }).click();
    await expect(page).toHaveURL(/\/jobs$/);
    await expect(page.locator('#run-jobs tr[data-state="FAILED"]')).toHaveCount(0);

    await page.goto(run);
    await page.getByRole("link", { name: "Anuluj uruchomienie…" }).click();
    await page.getByRole("button", { name: "Anuluj uruchomienie" }).click();
    await expect(runStatus(page)).toHaveAttribute("data-status", "CANCELLED");
  });
});
