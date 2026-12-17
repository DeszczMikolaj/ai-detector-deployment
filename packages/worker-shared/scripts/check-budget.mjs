// Usage (from a Worker's directory): node <path>/check-budget.mjs public
// JS and CSS served by a panel: each <= 25 KB gzip in total (OGR-06). Measures every
// file under the given directory and reuses the design-system budget helpers, so both
// panels and the design system are measured the same way.
import { readdirSync, readFileSync } from "node:fs";
import { extname, join } from "node:path";
import { BUDGET_BYTES, checkBudget, formatReport, gzipSize } from "../../design-system/scripts/lib/budget.mjs";

const dir = process.argv[2] ?? "public";
const files = readdirSync(dir, { recursive: true, withFileTypes: true }).filter((f) => f.isFile());

const total = (ext) =>
  files
    .filter((f) => extname(f.name) === ext)
    .reduce((sum, f) => sum + gzipSize(readFileSync(join(f.parentPath, f.name))), 0);

const results = checkBudget([
  { name: "CSS (all files)", gzipBytes: total(".css") },
  { name: "JS (all files)", gzipBytes: total(".js") },
], BUDGET_BYTES);
console.log(formatReport(results));
if (results.some((r) => !r.ok)) process.exit(1);
