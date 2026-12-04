// Usage: node scripts/check-dist.mjs dist
// Exits with 1 when compiled CSS has unprocessed directives, third-party URLs or missing files.
import { existsSync, readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { findDistViolations } from "./lib/dist.mjs";

const dir = process.argv[2] ?? "dist";
const cssFiles = readdirSync(dir).filter((f) => f.endsWith(".css"));
if (cssFiles.length === 0) {
  console.error(`check-dist: no CSS files in ${dir} - did the build run?`);
  process.exit(1);
}

let failed = false;
for (const file of cssFiles) {
  const violations = findDistViolations(readFileSync(join(dir, file), "utf8"), (p) => existsSync(join(dir, p)));
  for (const v of violations) console.error(`${file}: ${v.kind}: ${v.detail}`);
  console.log(`${file}: ${violations.length === 0 ? "OK" : `${violations.length} problem(s)`}`);
  failed ||= violations.length > 0;
}
if (failed) process.exit(1);
