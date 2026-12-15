// OKLCH -> sRGB conversion and WCAG 2.x contrast, used by the contrast test.
// Matrices: Björn Ottosson, "A perceptual color space for image processing" (OKLab),
// the same ones CSS Color 4 uses for oklch().

/** @typedef {{ l: number, c: number, h: number }} Oklch */

/** @param {Oklch} color @returns {[number, number, number]} linear sRGB, not clamped */
export function oklchToLinearSrgb({ l, c, h }) {
  const hue = (h * Math.PI) / 180;
  const a = c * Math.cos(hue);
  const b = c * Math.sin(hue);

  const l_ = l + 0.3963377774 * a + 0.2158037573 * b;
  const m_ = l - 0.1055613458 * a - 0.0638541728 * b;
  const s_ = l - 0.0894841775 * a - 1.291485548 * b;
  const [L, M, S] = [l_ ** 3, m_ ** 3, s_ ** 3];

  return [
    4.0767416621 * L - 3.3077115913 * M + 0.2309699292 * S,
    -1.2684380046 * L + 2.6097574011 * M - 0.3413193965 * S,
    -0.0041960863 * L - 0.7034186147 * M + 1.707614701 * S,
  ];
}

const clamp01 = (v) => Math.min(1, Math.max(0, v));

/** sRGB transfer function (linear -> gamma-encoded). */
const encode = (v) => (v <= 0.0031308 ? 12.92 * v : 1.055 * v ** (1 / 2.4) - 0.055);

/** @param {Oklch} color @returns {string} "#RRGGBB" (channels clamped to the sRGB gamut) */
export function oklchToHex(color) {
  return (
    "#" +
    oklchToLinearSrgb(color)
      .map((v) => Math.round(encode(clamp01(v)) * 255))
      .map((v) => v.toString(16).toUpperCase().padStart(2, "0"))
      .join("")
  );
}

/** WCAG 2.x relative luminance, computed from unrounded linear sRGB. */
export function relativeLuminance(color) {
  const [r, g, b] = oklchToLinearSrgb(color).map(clamp01);
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

/** WCAG 2.x contrast ratio (order of arguments does not matter). */
export function contrastRatio(a, b) {
  const [hi, lo] = [relativeLuminance(a), relativeLuminance(b)].sort((x, y) => y - x);
  return (hi + 0.05) / (lo + 0.05);
}

const TOKEN_RE = /--color-([a-z0-9-]+)\s*:\s*([^;]+);/gi;
const OKLCH_RE = /^oklch\(\s*([\d.]+)\s+([\d.]+)\s+([\d.]+)\s*\)$/i;

/**
 * Reads `--color-<name>: oklch(L C H);` declarations from a CSS source.
 * @param {string} css
 * @returns {Record<string, Oklch>}
 */
export function parseColorTokens(css) {
  /** @type {Record<string, Oklch>} */
  const tokens = {};
  for (const [, name, rawValue] of css.matchAll(TOKEN_RE)) {
    const match = OKLCH_RE.exec(rawValue.trim());
    if (!match) {
      throw new Error(`--color-${name} must be written as oklch(L C H), got "${rawValue.trim()}"`);
    }
    tokens[name] = { l: Number(match[1]), c: Number(match[2]), h: Number(match[3]) };
  }
  return tokens;
}
