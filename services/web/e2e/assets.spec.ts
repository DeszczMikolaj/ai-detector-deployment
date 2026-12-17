// Every file a page asks for exists. A missing asset does not fail a page by itself: the
// request falls through to the Worker, which answers 404, and the page looks almost right.
import { expect, test } from "./fixtures.ts";

test("all assets load and the self-hosted fonts are used", async ({ page }) => {
  const failed: string[] = [];
  page.on("response", (r) => {
    if (r.status() >= 400) failed.push(`${String(r.status())} ${new URL(r.url()).pathname}`);
  });
  for (const path of ["/", "/methodology", "/privacy"]) await page.goto(path, { waitUntil: "networkidle" });
  expect(failed).toEqual([]);
  const loaded = await page.evaluate(async () => {
    await document.fonts.ready;
    return [...document.fonts].filter((f) => f.status === "loaded").map((f) => f.family.replaceAll('"', ""));
  });
  expect(loaded).toContain("IBM Plex Sans");
  expect(loaded).toContain("Source Serif 4");
});
