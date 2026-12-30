/// <reference types="vite/client" />
import { env } from "cloudflare:workers";
import { describe, expect, it } from "vitest";
import catalogue from "../src/messages-pl.ts?raw";
import { findPlaceholders, formatWarning, PLACEHOLDER, SECTION_PAGES, summarize } from "../scripts/lib/placeholders.mjs";
import { createApp } from "../src/app.tsx";

const page = async (path: string) => (await createApp().request(path, {}, env)).text();
const occurrences = (text: string) => text.split(PLACEHOLDER).length - 1;

describe("placeholder guard (decisions S3 and S9)", () => {
  it("counts every occurrence, several on one line too, with its section and page", () => {
    const source = [`  privacy: {`, `    a: "${PLACEHOLDER}",`, `    b: "${PLACEHOLDER} i ${PLACEHOLDER}",`, `  },`, `  home: {`, `    c: "${PLACEHOLDER}",`].join("\n");
    expect(findPlaceholders(source)).toEqual([
      { line: 2, count: 1, section: "privacy", page: "/privacy" },
      { line: 3, count: 2, section: "privacy", page: "/privacy" },
      { line: 6, count: 1, section: "home", page: "/" },
    ]);
    expect(summarize(findPlaceholders(source))).toEqual({ total: 4, pages: { "/privacy": 3, "/": 1 } });
    expect(findPlaceholders("no marker here")).toEqual([]);
  });

  it("writes a GitHub annotation with the page and the total in CI, a plain line locally", () => {
    const item = { line: 7, count: 2, section: "privacy", page: "/privacy" };
    expect(formatWarning("a.ts", item, 3, true)).toBe(
      `::warning file=a.ts,line=7::2 placeholders ${PLACEHOLDER} on /privacy (section "privacy"); 3 in total, fill them in before Z07`,
    );
    expect(formatWarning("a.ts", { ...item, count: 1 }, 1, false)).toMatch(/^warning: a\.ts:7: placeholder \[/);
  });

  it("knows the page of every top-level section of the catalogue", () => {
    const sections = [...catalogue.matchAll(/^ {2}([A-Za-z]\w*): \{/gm)].map((m) => m[1] ?? "");
    expect(sections.length).toBeGreaterThan(0);
    for (const section of sections) expect(Object.keys(SECTION_PAGES), section).toContain(section);
  });

  // The guard must see exactly what a visitor sees: the same number per page.
  it("finds as many markers in each page section as the page shows", async () => {
    const found = summarize(findPlaceholders(catalogue));
    for (const [path, label] of [["/privacy", "/privacy"], ["/methodology", "/methodology"]] as const) {
      expect(occurrences(await page(path)), path).toBe(found.pages[label] ?? 0);
    }
    expect(occurrences(await page("/"))).toBe((found.pages["/"] ?? 0) + (found.pages["every page"] ?? 0));
  });

  it("S9: the data protection officer is marked until the team has a source", async () => {
    const privacy = await page("/privacy");
    expect(privacy).toContain(`Inspektor ochrony danych: ${PLACEHOLDER}`);
    expect(privacy).not.toMatch(/nie wyznacz/i);
  });
});

describe("/privacy states facts of the running system", () => {
  it("names the contact of the data controller and the basis of the transfer to the USA", async () => {
    const privacy = await page("/privacy");
    expect(privacy).toMatch(/Kontakt z administratorem: \S+@\S+\.\w+/);
    expect(privacy).toContain("ramach ochrony danych UE–USA (Data Privacy Framework)");
    expect(privacy).toContain("standardowe klauzule umowne");
  });

  // V7 drops whole monthly partitions 90 days after the month ends (up to 121 days). Backups
  // expire after 30 days, but the bucket is versioned and keeps the expired version for 90
  // more (infra/terraform/envs/dev/artifacts.tf), so shorter periods would be false.
  it("gives the real retention of the technical data", async () => {
    const privacy = await page("/privacy");
    expect(privacy).toContain("ok. 4 miesięcy, a w kopiach zapasowych bazy do ok. 4 miesięcy dłużej");
    expect(privacy).not.toContain("90 dni");
  });

  it("does not promise a sub-second evaluation for long texts", async () => {
    for (const path of ["/privacy", "/methodology"]) {
      expect(await page(path), path).toMatch(/poniżej sekundy, (?:a )?dłuższe teksty: kilka sekund/);
    }
  });
});

describe("S10: the first use of 'token' on /methodology is explained", () => {
  it("defines the word before any other mention on the page", async () => {
    const text = (await page("/methodology")).replace(/<[^>]+>/g, " ");
    const first = text.search(/token/i);
    expect(first).toBeGreaterThan(0);
    expect(text.slice(first)).toMatch(/^Token to słowo albo znak interpunkcyjny\. /);
  });
});
