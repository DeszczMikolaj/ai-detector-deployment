// Login, lock and expired session of the real security chain (M08) as the browser sees them.
import { expect, expectAccessible, signIn, test } from "../src/fixtures.ts";

test.use({ signedIn: false });

test("the panel needs a login, returns to the requested page and keeps the session in a hardened cookie", async ({ page, app }) => {
  await page.goto("/admin/models");
  await expect(page).toHaveURL(/\/login$/);
  await expectAccessible(page, "login");
  await page.getByLabel("Login").fill("admin");
  await page.getByLabel("Hasło").fill(app.password);
  await page.keyboard.press("Enter");
  await expect(page).toHaveURL(/\/admin\/models/);

  const [session, ...others] = await page.context().cookies();
  expect(others).toEqual([]);
  expect(session).toMatchObject({ name: "JSESSIONID", httpOnly: true, secure: true, sameSite: "Strict" });
});

test("logout from the header ends the session; without JavaScript too", async ({ page, app }) => {
  await signIn(page, app.password);
  await expect(page).toHaveURL(/\/admin$/);
  const sessionId = async () => (await page.context().cookies()).find((c) => c.name === "JSESSIONID")?.value;
  const signedInSession = await sessionId();
  const logout = page.getByRole("button", { name: "Wyloguj" });
  await logout.focus();
  await expect(logout).toBeFocused();
  await expectAccessible(page, "header with the logout button");
  await logout.click();
  await expect(page).toHaveURL(/\/login\?logout$/);
  await expect(page.getByRole("status")).toContainText("Wylogowano.");
  // The login page starts a new anonymous session for its CSRF token; the signed-in one is gone.
  expect(await sessionId()).not.toBe(signedInSession);
  await page.goto("/admin");
  await expect(page).toHaveURL(/\/login$/);
});

test("five wrong passwords lock the login, even for the right password", async ({ page, app }) => {
  for (let i = 0; i < 5; i++) {
    await signIn(page, "example-wrong-password");
    await expect(page).toHaveURL(/\/login\?error/);
  }
  await expect(page.getByRole("alert")).toContainText("Nieprawidłowy login lub hasło.");
  await signIn(page, app.password);
  await expect(page).toHaveURL(/\/login\?locked/);
  await expect(page.getByRole("alert")).toBeVisible();
  await expectAccessible(page, "locked login");
  expect(app.log()).not.toContain("example-wrong-password");
});

test("a form without a valid CSRF token is refused with a page of the panel", async ({ page, app }) => {
  await signIn(page, app.password);
  await page.goto("/admin/samples/new");
  await page.locator('#sample-form input[name="_csrf"], form[action="/admin/samples"] input[name="_csrf"]').first().evaluate((input) => {
    (input as HTMLInputElement).value = "example-stale-token";
  });
  const refused = await page.evaluate(async () => {
    const form = document.querySelector<HTMLFormElement>('form[action="/admin/samples"]');
    const response = await fetch("/admin/samples", { method: "POST", body: new URLSearchParams(new FormData(form ?? undefined) as unknown as Record<string, string>) });
    return { status: response.status, text: await response.text() };
  });
  expect(refused.status).toBe(403);
  expect(refused.text).toContain("Odmowa dostępu.");
});

test("an expired session sends htmx polling back to the login page", async ({ page, app }) => {
  await signIn(page, app.password);
  await expect(page).toHaveURL(/\/admin$/);
  await page.context().clearCookies();
  // The overview polls every 10 s; the answer is 401 with HX-Refresh.
  await page.waitForURL(/\/login/, { timeout: 20_000 });
});

test.describe("without JavaScript", () => {
  test.use({ javaScriptEnabled: false });

  test("login and logout work as plain forms", async ({ page, app }) => {
    await signIn(page, app.password);
    await expect(page).toHaveURL(/\/admin$/);
    await page.getByRole("button", { name: "Wyloguj" }).click();
    await expect(page).toHaveURL(/\/login\?logout$/);
  });
});
