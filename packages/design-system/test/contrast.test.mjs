// Contrast pairs and sRGB values from docs/design/frontend/system-projektowy.md
// (sections "Kolory" and "Pary kontrastu (test w P04)"). Ratios are computed from
// the OKLCH values in src/theme.css - the same source the browser uses.
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { contrastRatio, oklchToHex, parseColorTokens } from "../scripts/lib/color.mjs";

const theme = readFileSync(new URL("../src/theme.css", import.meta.url), "utf8");
const tokens = parseColorTokens(theme);

const TEXT = 4.5; // WCAG 1.4.3
const GRAPHIC = 3; // WCAG 1.4.11

// Spec table "Kolory": token -> sRGB.
const SPEC_HEX = {
  "paper-0": "#FBFAF7",
  "paper-1": "#F4F2EE",
  "paper-2": "#ECE9E4",
  "line-1": "#DAD7D2",
  "line-3": "#89867F",
  "ink-3": "#6B6963",
  "ink-2": "#4A4742",
  "ink-1": "#1C1914",
  focus: "#F4CE23",
  "human-mark": "#0B67A9",
  "ai-mark": "#CF6F19",
  "ai-text": "#9B4805",
  "human-3": "#ACD1F1",
  "human-1": "#E4F0FB",
  "ai-3": "#F7C39E",
  "ai-1": "#FDEDE0",
  ok: "#246E3A",
  warn: "#DFA635",
  "warn-text": "#7E5403",
  danger: "#B02B27",
};

// Spec table "Pary kontrastu (test w P04)": [foregrounds, backgrounds, role, threshold].
const PAIRS = [
  [["ink-1"], ["paper-0", "paper-1", "paper-2"], "main text", TEXT],
  [["ink-2"], ["paper-0", "paper-1"], "secondary text", TEXT],
  [["ink-3"], ["paper-0", "paper-1"], "helper text, axis captions, sidebar", TEXT],
  [["paper-0"], ["ink-1", "danger"], "button text", TEXT],
  [["human-mark", "ai-text", "ok", "warn-text", "danger"], ["paper-0"], "coloured text", TEXT],
  [["ok", "danger"], ["paper-1"], "statuses in admin tables", TEXT],
  [["ink-1"], ["human-3", "human-1", "ai-3", "ai-1"], "text on the text map", TEXT],
  [["ink-1"], ["warn"], "DEV environment badge", TEXT],
  [["line-3"], ["paper-0", "paper-1"], "field and control borders", GRAPHIC],
  [["human-mark", "ai-mark"], ["paper-0"], "marks and bars on the axis", GRAPHIC],
  [["human-mark"], ["human-3", "human-1"], "text map underline (human side)", GRAPHIC],
  [["ai-text"], ["ai-3", "ai-1"], "text map underline (AI side)", GRAPHIC],
  [["ink-1"], ["focus"], "focus outline on the glow", GRAPHIC],
];

const cases = PAIRS.flatMap(([fgs, bgs, role, min]) =>
  fgs.flatMap((fg) => bgs.map((bg) => ({ fg, bg, role, min }))),
);

describe("theme.css colour tokens", () => {
  it("defines exactly the tokens from the spec", () => {
    expect(Object.keys(tokens).sort()).toEqual(Object.keys(SPEC_HEX).sort());
  });

  it.each(Object.entries(SPEC_HEX))("%s converts to the spec sRGB value %s", (name, hex) => {
    expect(oklchToHex(tokens[name])).toBe(hex);
  });
});

describe("contrast pairs", () => {
  it.each(cases)("$fg on $bg ($role) >= $min:1", ({ fg, bg, min }) => {
    expect(tokens[fg], `missing token ${fg}`).toBeDefined();
    expect(tokens[bg], `missing token ${bg}`).toBeDefined();
    expect(contrastRatio(tokens[fg], tokens[bg])).toBeGreaterThanOrEqual(min);
  });

  // Findings from the 1.12.2026 review: these pairs must NOT be used; the test documents why.
  it.each([
    ["warn-text", "warn", TEXT],
    ["ai-mark", "ai-3", GRAPHIC],
    ["ai-mark", "paper-2", GRAPHIC],
  ])("%s on %s stays below %d:1 (pair excluded by the spec)", (fg, bg, min) => {
    expect(contrastRatio(tokens[fg], tokens[bg])).toBeLessThan(min);
  });
});
