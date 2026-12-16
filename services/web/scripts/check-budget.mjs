// Usage: node scripts/check-budget.mjs public
// JS and CSS of the client panel: each <= 25 KB gzip in total (OGR-06). Reuses the
// design-system budget helpers so both panels are measured the same way.
import { readdirSync, readFileSync } from "node:fs";
import { extname, join } from "node:path";
import { BUDGET_BYTES, checkBudget, formatReport, gzipSize } from "../../../packages/design-system/scripts/lib/budget.mjs";

const dir = join(process.argv[2] ?? "public", "assets");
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
