import { describe, expect, it } from "vitest";
import { findDistViolations } from "../scripts/lib/dist.mjs";

const exists = (known) => (path) => known.includes(path);

describe("findDistViolations", () => {
  it("accepts self-contained CSS with existing local fonts", () => {
    const css = '@font-face{src:url(./fonts/plex-sans-400.woff2) format("woff2")}.btn{color:red}';
    expect(findDistViolations(css, exists(["fonts/plex-sans-400.woff2"]))).toEqual([]);
  });

  it.each([
    ['@import "theme.css";', "unresolved @import"],
    ['@font-face{src:url("https://fonts.example.com/a.woff2")}', "external URL"],
    ["@font-face{src:url(//fonts.example.com/a.woff2)}", "external URL"],
    ["@font-face{src:url(fonts/missing.woff2)}", "missing file"],
    [".a{@apply btn;}", "unprocessed Tailwind directive"],
    ["@theme { --x: 1 }", "unprocessed Tailwind directive"],
    ['@source "../src";', "unprocessed Tailwind directive"],
  ])("flags %s", (css, kind) => {
    const violations = findDistViolations(css, exists([]));
    expect(violations.map((v) => v.kind)).toContain(kind);
  });

  it("ignores data: URLs and fragment references", () => {
    const css = "a{background:url(data:image/svg+xml;base64,AA==)}b{mask:url(#m)}";
    expect(findDistViolations(css, exists([]))).toEqual([]);
  });
});
