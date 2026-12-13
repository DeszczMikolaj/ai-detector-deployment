import { describe, expect, it } from "vitest";
import {
  contrastRatio,
  oklchToHex,
  oklchToLinearSrgb,
  parseColorTokens,
  relativeLuminance,
} from "../scripts/lib/color.mjs";

describe("oklchToLinearSrgb", () => {
  it("maps white and black to the sRGB extremes", () => {
    const white = oklchToLinearSrgb({ l: 1, c: 0, h: 0 });
    const black = oklchToLinearSrgb({ l: 0, c: 0, h: 0 });
    white.forEach((v) => expect(v).toBeCloseTo(1, 4));
    black.forEach((v) => expect(v).toBeCloseTo(0, 6));
  });
});

describe("oklchToHex", () => {
  it("converts a known colour (CSS Color 4: oklch(0.628 0.2577 29.23) is sRGB red)", () => {
    expect(oklchToHex({ l: 0.628, c: 0.2577, h: 29.23 })).toBe("#FF0000");
  });

  it("clamps out-of-gamut channels instead of producing invalid hex", () => {
    expect(oklchToHex({ l: 0.9, c: 0.4, h: 140 })).toMatch(/^#[0-9A-F]{6}$/);
  });
});

describe("relativeLuminance and contrastRatio", () => {
  it("gives 21:1 for black on white and 1:1 for equal colours", () => {
    const white = { l: 1, c: 0, h: 0 };
    const black = { l: 0, c: 0, h: 0 };
    expect(relativeLuminance(white)).toBeCloseTo(1, 4);
    expect(contrastRatio(black, white)).toBeCloseTo(21, 2);
    expect(contrastRatio(white, black)).toBeCloseTo(21, 2);
    expect(contrastRatio(white, white)).toBeCloseTo(1, 6);
  });
});

describe("parseColorTokens", () => {
  it("reads --color-* custom properties with oklch() values", () => {
    const css = `@theme {
      --*: initial;
      --color-paper-0: oklch(0.985 0.004 85);
      --color-ink-1:   oklch(0.215 0.010 85);
      --font-ui: "IBM Plex Sans", system-ui;
    }`;
    expect(parseColorTokens(css)).toEqual({
      "paper-0": { l: 0.985, c: 0.004, h: 85 },
      "ink-1": { l: 0.215, c: 0.01, h: 85 },
    });
  });

  it("rejects colour tokens that are not written in OKLCH", () => {
    expect(() => parseColorTokens("--color-x: #fff;")).toThrow(/--color-x/);
  });
});
