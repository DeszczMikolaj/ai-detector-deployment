// Usage: node scripts/check-placeholders.mjs
// Reports every placeholder that the team still has to fill in the message catalogue
// (decisions S3 and S9: data controller contact, data protection officer, transfers outside
// the EEA on /privacy). In CI each marked line becomes a ::warning:: annotation with the
// page and the total count. Always exits 0: it reminds, it never blocks a deployment.
import { readFileSync } from "node:fs";
import { findPlaceholders, formatWarning, summarize } from "./lib/placeholders.mjs";

const CATALOGUE = "src/messages-pl.ts";
const ci = process.env.GITHUB_ACTIONS === "true";

const found = findPlaceholders(readFileSync(CATALOGUE, "utf8"));
const { total, pages } = summarize(found);
for (const item of found) console.log(formatWarning(`services/web/${CATALOGUE}`, item, total, ci));
if (total === 0) {
  console.log("No placeholders left in the message catalogue.");
} else {
  const perPage = Object.entries(pages).map(([page, n]) => `${page}: ${String(n)}`).join(", ");
  console.log(`${ci ? "::warning::" : ""}${String(total)} placeholder(s) to fill in before Z07 (${perPage})`);
}
