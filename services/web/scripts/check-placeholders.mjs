// Usage: node scripts/check-placeholders.mjs
// Reports every placeholder that the team still has to fill in the message catalogue
// (decision S3, 16.12.2026: contact details of the data controller on /privacy). In CI
// each one becomes a ::warning:: annotation. Always exits 0: it reminds, it never blocks
// a deployment.
import { readFileSync } from "node:fs";
import { findPlaceholders, formatWarning } from "./lib/placeholders.mjs";

const CATALOGUE = "src/messages-pl.ts";

const found = findPlaceholders(readFileSync(CATALOGUE, "utf8"));
for (const line of found) console.log(formatWarning(`services/web/${CATALOGUE}`, line, process.env.GITHUB_ACTIONS === "true"));
if (found.length === 0) console.log("No placeholders left in the message catalogue.");
