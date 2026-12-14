import { describe as group, expect, it } from "vitest";
import { codePoints, describe, estimateTokens, fill, readiness } from "../src/client/estimate.ts";
import { MAX_TEXT_CHARS, MIN_ESTIMATED_TOKENS, TARGET_TOKENS } from "../src/evaluation/limits.ts";
import { messages } from "../src/messages-pl.ts";

const limits = { minTokens: MIN_ESTIMATED_TOKENS, targetTokens: TARGET_TOKENS, maxChars: MAX_TEXT_CHARS };
const words = (n: number) => Array.from({ length: n }, (_, i) => `słowo${String(i)}`).join(" ");

group("estimateTokens", () => {
  it.each([
    ["", 0],
    ["   \n\t ", 0],
    ["Ala ma kota.", 4],
    ["Zażółć gęślą jaźń!", 4],
    ["biało-czerwony sztandar", 2],
    ["„Cytat”, (nawias) i 3,14", 9],
    ["Ile? Tyle... Dobrze", 7],
  ])("%j -> %i", (text, tokens) => {
    expect(estimateTokens(text)).toBe(tokens);
  });
});

group("codePoints", () => {
  it("counts code points like Python len()", () => {
    expect(codePoints("😀a")).toBe(2);
    expect("😀a".length).toBe(3);
  });
});

group("readiness", () => {
  it("is empty for whitespace", () => {
    expect(readiness("  \n", limits)).toEqual({ state: "empty" });
  });

  it("is short below 270 estimated tokens and reports what is missing to 300", () => {
    expect(readiness(words(269), limits)).toEqual({ state: "short", tokens: 269, missing: 31 });
  });

  it("is ready at 270 estimated tokens", () => {
    expect(readiness(words(270), limits)).toEqual({ state: "ready", tokens: 270 });
  });

  it("is long above 20 000 code points, counted before tokens", () => {
    expect(readiness("a".repeat(20_000), limits).state).not.toBe("long");
    expect(readiness("😀".repeat(20_001), limits)).toEqual({ state: "long", chars: 20_001, over: 1 });
  });
});

group("describe and fill", () => {
  const t = messages.home.estimate;

  it("fills catalogue templates with Polish number formatting", () => {
    expect(describe({ state: "long", chars: 20_500, over: 500 }, limits, t)).toEqual({
      ready: false,
      message: "Tekst ma 20 500 znaków, o 500 za dużo. Skróć go do 20 000 znaków.",
    });
    expect(describe({ state: "short", tokens: 100, missing: 200 }, limits, t).message).toContain("Brakuje około 200 do 300");
    expect(describe({ state: "ready", tokens: 450 }, limits, t)).toEqual({ ready: true, message: "Około 450 tokenów. Tekst można ocenić." });
    expect(describe({ state: "empty" }, limits, t).ready).toBe(false);
  });

  it("groups thousands with a no-break space, so numbers never wrap", () => {
    expect(fill("{n}", { n: 20_000 })).toBe("20 000");
  });

  it("leaves unknown placeholders visible", () => {
    expect(fill("{a} i {b}", { a: 1 })).toBe("1 i {b}");
  });
});
