// Usage: node scripts/check-budget.mjs dist/web.css dist/admin.css
// Exits with 1 when any file is over 25 KB gzip (OGR-06).
import { readFileSync } from "node:fs";
import { basename } from "node:path";
import { checkBudget, formatReport, gzipSize } from "./lib/budget.mjs";

const files = process.argv.slice(2).map((path) => ({
  name: basename(path),
  gzipBytes: gzipSize(readFileSync(path)),
}));

const results = checkBudget(files);
console.log(formatReport(results));
if (results.some((r) => !r.ok)) process.exit(1);
