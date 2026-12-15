// Checks the compiled CSS in dist/: fully processed by Tailwind, no third-party URLs,
// and every local url() (fonts) points to a file that ships with the build.

const TAILWIND_DIRECTIVE_RE = /@(apply|theme|source|tailwind|config|plugin|utility|variant|custom-variant|reference)\b/g;
const URL_RE = /url\(\s*(["']?)(.*?)\1\s*\)/g;

/**
 * @param {string} css compiled CSS
 * @param {(relativePath: string) => boolean} exists checks a path relative to the CSS file
 * @returns {{ kind: string, detail: string }[]}
 */
export function findDistViolations(css, exists) {
  /** @type {{ kind: string, detail: string }[]} */
  const violations = [];

  for (const match of css.matchAll(/@import\b[^;]*;?/g)) {
    violations.push({ kind: "unresolved @import", detail: match[0] });
  }
  for (const match of css.matchAll(TAILWIND_DIRECTIVE_RE)) {
    violations.push({ kind: "unprocessed Tailwind directive", detail: match[0] });
  }
  for (const [, , url] of css.matchAll(URL_RE)) {
    if (/^(data:|#)/i.test(url)) continue;
    if (/^([a-z]+:)?\/\//i.test(url)) {
      violations.push({ kind: "external URL", detail: url });
      continue;
    }
    const path = url.replace(/^\.\//, "").replace(/[?#].*$/, "");
    if (!exists(path)) violations.push({ kind: "missing file", detail: path });
  }
  return violations;
}
