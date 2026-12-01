// @font-face rules against the spec (section "Typografia"): three families, exact weights,
// self-hosted WOFF2, font-display: swap, total size under the 300 KB target.
import { existsSync, readFileSync, statSync } from "node:fs";
import { describe, expect, it } from "vitest";

const pkg = new URL("..", import.meta.url);
const css = readFileSync(new URL("src/fonts.css", pkg), "utf8");
const faces = [...css.matchAll(/@font-face\s*{([^}]*)}/g)].map(([, body]) => ({
  family: /font-family:\s*"([^"]+)"/.exec(body)?.[1],
  weight: Number(/font-weight:\s*(\d+)/.exec(body)?.[1]),
  display: /font-display:\s*([a-z]+)/.exec(body)?.[1],
  style: /font-style:\s*([a-z]+)/.exec(body)?.[1],
  urls: [...body.matchAll(/url\("?([^")]+)"?\)/g)].map((m) => m[1]),
  formats: [...body.matchAll(/format\("([^"]+)"\)/g)].map((m) => m[1]),
}));

// Family names must match the --font-* tokens in theme.css.
const EXPECTED = {
  "IBM Plex Sans": [400, 600],
  "IBM Plex Mono": [400, 500],
  "Source Serif 4": [400, 600],
};

describe("src/fonts.css", () => {
  it("declares exactly the spec families and weights", () => {
    const declared = {};
    for (const f of faces) (declared[f.family] ??= []).push(f.weight);
    for (const weights of Object.values(declared)) weights.sort((a, b) => a - b);
    expect(declared).toEqual(EXPECTED);
  });

  it("uses family names that theme.css references", () => {
    const theme = readFileSync(new URL("src/theme.css", pkg), "utf8");
    for (const family of Object.keys(EXPECTED)) expect(theme).toContain(`"${family}"`);
  });

  it.each(faces)("$family $weight: swap, normal style, one local WOFF2 that exists", (face) => {
    expect(face.display).toBe("swap");
    expect(face.style).toBe("normal");
    expect(face.formats).toEqual(["woff2"]);
    expect(face.urls).toHaveLength(1);
    expect(face.urls[0]).toMatch(/^\.\/fonts\/[a-z0-9-]+\.woff2$/);
    expect(existsSync(new URL(face.urls[0].replace("./", ""), pkg))).toBe(true);
  });

  it("keeps the font files under the 300 KB target in total", () => {
    const total = faces.reduce((sum, f) => sum + statSync(new URL(f.urls[0].replace("./", ""), pkg)).size, 0);
    expect(total).toBeLessThan(300 * 1024);
  });
});
