// Samples: add, duplicate, decisions, bulk actions and the JSON Lines import.
import { expect, expectAccessible, postFromElsewhere, responseTo, test } from "../src/fixtures.ts";

const TEXT = "Wczoraj po południu sąsiadka przyniosła słoik powideł i opowiedziała, jak dawniej wyglądał targ.";

test("a sample is added, found as a duplicate with a link and approved from the drawer", async ({ page }) => {
  await page.goto("/admin/samples/new");
  await expectAccessible(page, "new sample form");
  await page.getByLabel("Tekst próbki").fill(TEXT);
  await page.getByLabel("Domena (kod)").fill("blog");
  await page.getByRole("button", { name: "Dodaj próbkę" }).click();
  await page.waitForURL(/\/admin\/samples\/\d+\?done=added$/);
  const sample = new URL(page.url()).pathname;
  await expect(page.getByText("Czeka na sprawdzenia i decyzję.")).toBeVisible();
  await expectAccessible(page, "sample page");

  await page.goto("/admin/samples/new");
  await page.getByLabel("Tekst próbki").fill(TEXT);
  const duplicate = await responseTo(page, "/admin/samples", () => page.getByRole("button", { name: "Dodaj próbkę" }).click());
  expect(duplicate.status()).toBe(422);
  await expect(page.getByLabel("Tekst próbki")).toBeFocused();
  await expect(page.getByLabel("Tekst próbki"), "the typed text is kept").toHaveValue(TEXT);
  await expectAccessible(page, "sample form with a duplicate");
  await page.getByRole("link", { name: "Otwórz istniejącą próbkę" }).click();
  await expect(page).toHaveURL(new RegExp(`${sample}$`));

  await page.goto("/admin/samples?status=PENDING");
  const rows = page.locator("#samples tbody tr");
  await expect(rows).toHaveCount(3);
  await expect(page.locator("body"), "the list never shows the text").not.toContainText(TEXT);
  await expectAccessible(page, "sample queue");
  await page.getByRole("link", { name: `#${sample.split("/").at(-1) ?? ""}`, exact: true }).click();
  const drawer = page.getByRole("complementary", { name: "Szczegóły próbki" });
  await expect(drawer).toContainText(TEXT);
  await expect(drawer.getByRole("heading", { level: 2 })).toBeFocused();
  await expectAccessible(page, "queue with the drawer");

  await drawer.getByRole("button", { name: "Zatwierdź próbkę" }).click();
  await expect(drawer.getByRole("status")).toContainText("zatwierdzona");
  await expect(rows, "the queue reloads with its filter").toHaveCount(2);
  await expect(page).toHaveURL(/status=PENDING/);
  await expectAccessible(page, "after the decision");
});

test("rejecting from the drawer needs a comment for the last reason", async ({ page }) => {
  await page.goto("/admin/samples?status=PENDING");
  await page.getByRole("link", { name: "#8", exact: true }).click();
  const drawer = page.getByRole("complementary", { name: "Szczegóły próbki" });
  await drawer.getByLabel("Powód odrzucenia").selectOption("OTHER");
  const refused = await responseTo(page, "/admin/samples/8/reject", () =>
    drawer.getByRole("button", { name: "Odrzuć próbkę" }).click(),
  );
  expect(refused.status()).toBe(422);
  await expect(drawer.getByLabel("Komentarz")).toBeFocused();
  await expectAccessible(page, "drawer with a field error");
  await drawer.getByLabel("Komentarz").fill("za krótki fragment");
  await drawer.getByRole("button", { name: "Odrzuć próbkę" }).click();
  await expect(drawer).toContainText("Odrzucona: Inny powód");
});

test("a bulk action reports skipped samples", async ({ page }) => {
  await page.goto("/admin/samples?status=PENDING");
  // Sample 9 is decided elsewhere while this list is open.
  expect(await postFromElsewhere(page, "/admin/samples/9/approve")).toBe(200);
  await page.getByRole("checkbox", { name: "Zaznacz próbkę #8" }).check();
  await page.getByRole("checkbox", { name: "Zaznacz próbkę #9" }).check();
  await page.getByRole("button", { name: "Wykonaj" }).click();
  await expect(page.locator("#samples").getByRole("status")).toContainText("Zatwierdzone: 1, pominięte: 1.");
  await expect(page.locator("#samples")).toContainText("nie czeka już na decyzję");
  await expectAccessible(page, "after a bulk action");
});

test("a refused bulk action keeps the selection and points at the missing reason", async ({ page }) => {
  await page.goto("/admin/samples?status=PENDING");
  const sample = page.locator('#samples-bulk input[name="ids"]').first();
  await sample.check();
  await page.getByLabel("Akcja", { exact: true }).selectOption("reject");
  const refused = await responseTo(page, "/admin/samples/bulk", () => page.getByRole("button", { name: "Wykonaj" }).click());
  expect(refused.status()).toBe(422);
  await expect(sample).toBeChecked();
  await expect(page.getByLabel("Akcja", { exact: true })).toHaveValue("reject");
  await expect(page.locator("#samples-bulk-reason")).toBeFocused();
  await expectAccessible(page, "queue after a refused bulk action");
});

test("the JSON Lines import reports every rejected record", async ({ page }) => {
  await page.goto("/admin/samples/import");
  await expectAccessible(page, "import form");
  const lines = [
    JSON.stringify({ text: TEXT, domain: "blog" }),
    JSON.stringify({ text: "Trzeci dzień deszczu, a kot nadal patrzy na mnie tak, jakbym to ja odpowiadała za pogodę." }),
    "[1, 2]",
  ];
  await page.getByLabel("Plik JSON Lines (.jsonl)").setInputFiles({
    name: "probki.jsonl",
    mimeType: "application/x-ndjson",
    buffer: Buffer.from(lines.join("\n"), "utf8"),
  });
  await page.getByRole("button", { name: "Importuj" }).click();
  await expect(page.getByText("Rekordy: 3, przyjęte: 1, odrzucone: 2.")).toBeVisible();
  const issues = page.locator("#sample-import tbody tr");
  await expect(issues).toHaveCount(2);
  await expect(issues.first().getByRole("link", { name: "Otwórz" })).toHaveAttribute("href", "/admin/samples/9");
  await expectAccessible(page, "import report");
  await page.setViewportSize({ width: 320, height: 800 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(320);
  await expectAccessible(page, "import report at 320 px");
});

test("a file over 5 MB answers 413 on the import page", async ({ page }) => {
  await page.goto("/admin/samples/import");
  await page.getByLabel("Plik JSON Lines (.jsonl)").setInputFiles({
    name: "duzy.jsonl",
    mimeType: "application/x-ndjson",
    buffer: Buffer.alloc(5 * 1024 * 1024 + 1, "x"),
  });
  const refused = await responseTo(page, "/admin/samples/import", () => page.getByRole("button", { name: "Importuj" }).click());
  expect(refused.status()).toBe(413);
  await expect(page.getByText("Plik ma więcej niż 5 MB.")).toBeVisible();
  await expectAccessible(page, "import form after 413");
});

test.describe("without JavaScript", () => {
  test.use({ javaScriptEnabled: false });

  test("a file over 5 MB answers with a page of the panel, although the CSRF filter rejects it first", async ({ page }) => {
    await page.goto("/admin/samples/import");
    await page.getByLabel("Plik JSON Lines (.jsonl)").setInputFiles({
      name: "duzy.jsonl",
      mimeType: "application/x-ndjson",
      buffer: Buffer.alloc(5 * 1024 * 1024 + 1, "x"),
    });
    const refused = await responseTo(page, "/admin/samples/import", () => page.getByRole("button", { name: "Importuj" }).click());
    expect(refused.status()).toBe(413);
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Za duże żądanie.");
  });

  test("add, duplicate, decision and import work as plain forms", async ({ page }) => {
    await page.goto("/admin/samples/new");
    await page.getByLabel("Tekst próbki").fill(TEXT);
    await page.getByRole("button", { name: "Dodaj próbkę" }).click();
    await expect(page).toHaveURL(/done=added$/);
    await page.getByRole("button", { name: "Zatwierdź próbkę" }).click();
    await expect(page).toHaveURL(/done=approved$/);

    await page.goto("/admin/samples/new");
    await page.getByLabel("Tekst próbki").fill(TEXT);
    const duplicate = await responseTo(page, "/admin/samples", () => page.getByRole("button", { name: "Dodaj próbkę" }).click());
    expect(duplicate.status()).toBe(422);
    await expect(page.getByRole("link", { name: "Otwórz istniejącą próbkę" })).toBeVisible();

    await page.goto("/admin/samples/import");
    await page.getByLabel("Plik JSON Lines (.jsonl)").setInputFiles({
      name: "p.jsonl",
      mimeType: "application/x-ndjson",
      buffer: Buffer.from(JSON.stringify({ text: `${TEXT} Drugi wariant.` })),
    });
    await page.getByRole("button", { name: "Importuj" }).click();
    await expect(page.getByText("Rekordy: 1, przyjęte: 1, odrzucone: 0.")).toBeVisible();

    await page.goto("/admin/samples?status=PENDING");
    await page.getByRole("checkbox", { name: "Zaznacz próbkę #8" }).check();
    await page.getByRole("button", { name: "Wykonaj" }).click();
    await expect(page.getByText("Zatwierdzone: 1, pominięte: 0.")).toBeVisible();
  });
});
