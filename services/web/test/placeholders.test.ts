/// <reference types="vite/client" />
import { env } from "cloudflare:workers";
import { describe, expect, it } from "vitest";
import catalogue from "../src/messages-pl.ts?raw";
import { findPlaceholders, formatWarning, PLACEHOLDER } from "../scripts/lib/placeholders.mjs";
import { createApp } from "../src/app.tsx";

describe("placeholder guard (decision S3)", () => {
  it("finds every marked line and nothing else", () => {
    expect(findPlaceholders(`a\n${PLACEHOLDER}\nb\nx ${PLACEHOLDER} y`)).toEqual([2, 4]);
    expect(findPlaceholders("no marker here")).toEqual([]);
  });

  it("writes a GitHub annotation in CI and a plain line locally", () => {
    expect(formatWarning("a.ts", 7, true)).toMatch(/^::warning file=a\.ts,line=7::/);
    expect(formatWarning("a.ts", 7, false)).toMatch(/^warning: a\.ts:7: /);
  });

  // Holds before and after the team fills the text in: the guard must see exactly what
  // the visitor sees, so a reworded marker cannot slip past the CI warning.
  it("warns if and only if a marker is visible on a page", async () => {
    const pages = await Promise.all(["/", "/methodology", "/privacy"].map(async (p) => (await createApp().request(p, {}, env)).text()));
    const visible = pages.some((html) => html.includes("DO UZUPEŁNIENIA"));
    expect(findPlaceholders(catalogue).length > 0).toBe(visible);
  });
});
