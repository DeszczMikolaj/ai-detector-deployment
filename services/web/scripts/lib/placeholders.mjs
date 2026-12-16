/** Visible marker of a text that only the team can supply (decision S3, 16.12.2026). */
export const PLACEHOLDER = "[DO UZUPEŁNIENIA PRZEZ ZESPÓŁ]";

/** 1-based line numbers of the source that still contain the marker. */
export function findPlaceholders(source) {
  return source.split("\n").flatMap((line, index) => (line.includes(PLACEHOLDER) ? [index + 1] : []));
}

/** A GitHub annotation in CI, a plain line in a terminal. */
export function formatWarning(file, line, ci) {
  const text = `Placeholder ${PLACEHOLDER} is still on the page; fill it in before Z07`;
  return ci ? `::warning file=${file},line=${String(line)}::${text}` : `warning: ${file}:${String(line)}: ${text}`;
}
