// Per-panel size budget (OGR-06): CSS <= 25 KB gzip per panel.
import { gzipSync } from "node:zlib";

export const BUDGET_BYTES = 25 * 1024;

/**
 * Gzip size with zlib's default level (6). Servers rarely use level 9 on the fly,
 * so the default level is the conservative estimate.
 * @param {Buffer | string} content
 */
export function gzipSize(content) {
  return gzipSync(content).length;
}

/**
 * @param {{ name: string, gzipBytes: number }[]} files
 * @param {number} [limit]
 * @returns {{ name: string, gzipBytes: number, limit: number, ok: boolean }[]}
 */
export function checkBudget(files, limit = BUDGET_BYTES) {
  if (files.length === 0) {
    throw new Error("checkBudget: no files to check - did the build run?");
  }
  return files.map((f) => ({ ...f, limit, ok: f.gzipBytes <= limit }));
}

const kb = (bytes) => `${(bytes / 1024).toFixed(1)} KB`;

/** @param {ReturnType<typeof checkBudget>} results */
export function formatReport(results) {
  const width = Math.max(...results.map((r) => r.name.length));
  return results
    .map(
      (r) =>
        `${r.name.padEnd(width)}  ${kb(r.gzipBytes)} / ${kb(r.limit)} gzip  ${r.ok ? "OK" : "OVER BUDGET"}`,
    )
    .join("\n");
}
