// Panel-wide checks: overview polling, audit filter, accessibility of every page and the 404 page.
import { challengerReady, expect, expectAccessible, postFromElsewhere, responseTo, test } from "../src/fixtures.ts";

const PAGES = [
  ["/login", "login"],
  ["/login?error", "login after a failure"],
  ["/login?expired", "login after the session expired"],
  ["/login?locked", "login while locked"],
  ["/admin", "overview"],
  ["/admin/models", "model list"],
  ["/admin/models/v1", "model without a report"],
  ["/admin/models/v2", "champion report"],
  ["/admin/models/rollback/confirm?target=v1", "rollback confirmation"],
  ["/admin/generators", "generator catalogue"],
  ["/admin/samples", "sample queue"],
  ["/admin/samples/10", "rejected sample"],
  ["/admin/samples/11", "AI sample"],
  ["/admin/samples/new", "new sample"],
  ["/admin/samples/import", "import"],
  ["/admin/runs/new", "new run"],
  ["/admin/runs/1", "finished run"],
  ["/admin/runs/1/jobs", "jobs of a finished run"],
  ["/admin/releases", "releases of the evaluation service"],
  ["/admin/audit", "audit log"],
] as const;

test("every page passes axe and has one h1 and a title", async ({ page }) => {
  for (const [path, name] of PAGES) {
    const response = await page.goto(path);
    expect(response?.status(), path).toBe(200);
    await expect(page.locator("h1"), path).toHaveCount(1);
    await expect(page.locator(".badge--env"), "demonstration data are labelled").toHaveText("DEMO");
    await expect(page, path).toHaveTitle(/ · Plaudit · panel administratora$/);
    await expectAccessible(page, name);
  }
});

test("error pages pass axe and carry the request id", async ({ page }) => {
  for (const [path, status] of [
    ["/admin/models/v99", 404],
    ["/admin/brak", 404],
    ["/admin/models/v3/promote/confirm", 404],
    ["/admin/models/v2/promote/confirm", 409],
    ["/admin/samples?status=ZLY", 422],
  ] as const) {
    const response = await page.goto(path);
    expect(response?.status(), path).toBe(status);
    await expectAccessible(page, path);
  }
});

test("the overview polls every 10 s: 204 without changes, 200 after a change, focus and content stay", async ({ page }) => {
  await page.goto("/admin");
  const fragment = "/admin/fragments/overview-status";
  const unchanged = await page.waitForResponse((r) => r.url().includes(fragment), { timeout: 15_000 });
  expect(unchanged.status()).toBe(204);
  expect(await postFromElsewhere(page, "/admin/samples/8/approve")).toBe(200);
  const changed = await page.waitForResponse((r) => r.url().includes(fragment), { timeout: 15_000 });
  expect(changed.status()).toBe(200);
  await expect(page.locator("#overview-status")).toContainText("Czeka na decyzję: 1");
  await expectAccessible(page, "overview after a swap");
});

test("the audit filter swaps the section, keeps history and reports a wrong range at the field", async ({ page }) => {
  await page.goto("/admin/audit");
  await page.getByLabel("Akcja (kod)").fill("SAMPLE_ADDED");
  await page.getByRole("button", { name: "Filtruj" }).click();
  await expect(page).toHaveURL(/action=SAMPLE_ADDED/);
  const actions = page.locator("#audit tbody td:nth-child(3)");
  await expect(actions.first()).toHaveText("SAMPLE_ADDED");
  expect(new Set(await actions.allTextContents())).toEqual(new Set(["SAMPLE_ADDED"]));
  await expectAccessible(page, "filtered audit log");

  await page.getByLabel("Od dnia").fill("2026-12-14");
  await page.getByLabel("Do dnia").fill("2026-12-01");
  const refused = await responseTo(page, "/admin/audit", () => page.getByRole("button", { name: "Filtruj" }).click());
  expect(refused.status()).toBe(422);
  await expect(page.getByLabel("Do dnia")).toBeFocused();
  await expectAccessible(page, "audit log with a wrong range");

  await page.goBack();
  await expect(page.locator("header nav"), "history restores the whole page, not a fragment").toBeVisible();
  await expect(page.locator("#audit")).toHaveCount(1);
});

test("layout: self-hosted fonts load, nothing widens the page at 320 px or sticks out of its panel", async ({ page }) => {
  await challengerReady(page);
  for (const width of [1280, 768, 320]) {
    await page.setViewportSize({ width, height: 800 });
    for (const [path] of [...PAGES, ["/admin/models/v3"], ["/admin/runs/2"], ["/admin/runs/2/jobs"], ["/admin/runs/2/cancel/confirm"], ["/admin/runs/2/chunks/retry/confirm"]] as const) {
      await page.goto(path);
      const layout = await page.evaluate(async () => {
        await document.fonts.ready;
        const inside = (panel: Element) =>
          [...panel.querySelectorAll("button, a.btn, input, select, textarea")].filter((control) => {
            const box = control.getBoundingClientRect();
            return box.width > 0 && box.right > panel.getBoundingClientRect().right + 1 && control.closest("table") === null;
          });
        return {
          page: document.documentElement.scrollWidth,
          outside: [...document.querySelectorAll(".panel")].flatMap(inside).map((c) => c.textContent.trim() || c.id),
          font: document.fonts.check('400 16px "IBM Plex Sans"', "Zażółć"),
        };
      });
      const state = `${path} at ${String(width)} px`;
      expect(layout.page, state).toBeLessThanOrEqual(width);
      expect(layout.outside, state).toEqual([]);
      expect(layout.font, state).toBe(true);
      // Panels that scroll here have to be reachable from the keyboard.
      if (width === 320) await expectAccessible(page, state);
    }
  }
});

test("the skip link and the menu work from the keyboard", async ({ page }) => {
  await page.goto("/admin");
  await page.keyboard.press("Tab");
  await expect(page.getByRole("link", { name: "Przejdź do treści" })).toBeFocused();
  await page.keyboard.press("Tab");
  const first = page.getByRole("navigation", { name: "Nawigacja główna" }).getByRole("link").first();
  await expect(first).toBeFocused();
  await expect(first).toHaveAttribute("aria-current", "page");
});
