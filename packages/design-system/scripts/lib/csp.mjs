// Static check that markup works under a strict CSP without 'unsafe-inline'
// (default-src 'self'; no inline styles or scripts, no third-party resources).

/** Elements whose src/href/data attributes load a resource (unlike <a href>). */
const RESOURCE_TAGS = new Set([
  "link", "script", "img", "iframe", "source", "video", "audio", "embed", "object", "track", "image", "use",
]);

const TAG_RE = /<([a-zA-Z][a-zA-Z0-9-]*)\b[^>]*>/g;
const ATTR_URL_RE = /\s(?:src|href|xlink:href|data|srcset|poster)\s*=\s*(["']?)([^"'\s>]+)\1/gi;

const lineOf = (text, index) => text.slice(0, index).split("\n").length;

/** Replaces comments with spaces, keeping newlines so line numbers stay correct. */
const stripComments = (html) => html.replace(/<!--[\s\S]*?-->/g, (c) => c.replace(/[^\n]/g, " "));

/**
 * @param {string} rawHtml
 * @returns {{ kind: string, line: number }[]}
 */
export function findCspViolations(rawHtml) {
  const html = stripComments(rawHtml);
  /** @type {{ kind: string, line: number }[]} */
  const violations = [];
  const add = (kind, index) => violations.push({ kind, line: lineOf(html, index) });

  for (const match of html.matchAll(TAG_RE)) {
    const [tag, rawName] = match;
    const name = rawName.toLowerCase();
    const at = match.index;

    if (name === "style") add("inline <style> element", at);
    if (name === "script" && !/\ssrc\s*=/i.test(tag)) add("inline <script>", at);
    if (/\sstyle\s*=/i.test(tag)) add("inline style attribute", at);
    if (/\son[a-z]+\s*=/i.test(tag)) add("inline event handler", at);

    for (const [, , url] of tag.matchAll(ATTR_URL_RE)) {
      if (/^javascript:/i.test(url)) add("javascript: URL", at);
      else if (RESOURCE_TAGS.has(name) && /^(https?:)?\/\//i.test(url)) add("external resource", at);
    }
  }
  return violations;
}
