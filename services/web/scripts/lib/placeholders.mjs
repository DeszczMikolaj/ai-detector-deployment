/** Visible marker of a text that only the team can supply (decisions S3 and S9). */
export const PLACEHOLDER = "[DO UZUPEŁNIENIA PRZEZ ZESPÓŁ]";

/** Where the texts of each top-level section of messages-pl.ts are shown. */
export const SECTION_PAGES = {
  site: "every page",
  home: "/",
  result: "/ (result)",
  info: "/methodology, /privacy",
  methodology: "/methodology",
  privacy: "/privacy",
  errors: "error pages and boxes",
};

/**
 * Every occurrence of the marker in the catalogue source, also several on one line:
 * [{ line, count, section, page }], with the section of the enclosing top-level key.
 */
export function findPlaceholders(source) {
  let section = "";
  return source.split("\n").flatMap((text, index) => {
    const key = /^ {2}([A-Za-z]\w*): \{/.exec(text)?.[1];
    if (key) section = key;
    const count = text.split(PLACEHOLDER).length - 1;
    return count > 0 ? [{ line: index + 1, count, section, page: SECTION_PAGES[section] ?? "unknown page" }] : [];
  });
}

/** Total and per page, e.g. { total: 3, pages: { "/privacy": 3 } }. */
export function summarize(found) {
  const pages = {};
  for (const { page, count } of found) pages[page] = (pages[page] ?? 0) + count;
  return { total: found.reduce((sum, f) => sum + f.count, 0), pages };
}

/** One annotation per marked line: a GitHub ::warning:: in CI, a plain line locally. */
export function formatWarning(file, item, total, ci) {
  const times = item.count > 1 ? `${String(item.count)} placeholders` : "placeholder";
  const text = `${times} ${PLACEHOLDER} on ${item.page} (section "${item.section}"); ${String(total)} in total, fill them in before Z07`;
  return ci ? `::warning file=${file},line=${String(item.line)}::${text}` : `warning: ${file}:${String(item.line)}: ${text}`;
}
