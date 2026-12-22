// Usage: node scripts/ensure-design-system.mjs
// Builds the CSS of packages/design-system when dist/ is missing or older than its sources,
// so `npm ci && npm run demo` works in a fresh clone without a separate step (P14).
// The build itself verifies the pinned Tailwind CLI by SHA-256 (scripts/tailwind.sh).
import { spawnSync } from "node:child_process";
import { existsSync, readdirSync, statSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

const pkg = fileURLToPath(new URL("../../../packages/design-system/", import.meta.url));
const output = join(pkg, "dist", "web.css");

function newest(dir) {
  return readdirSync(dir, { recursive: true, withFileTypes: true })
    .filter((f) => f.isFile())
    .reduce((max, f) => Math.max(max, statSync(join(f.parentPath, f.name)).mtimeMs), 0);
}

function npm(args) {
  // One command string with a shell: npm is npm.cmd on Windows. The arguments are constants.
  const result = spawnSync(`npm ${args.join(" ")}`, { cwd: pkg, stdio: "inherit", shell: true });
  if (result.status !== 0) {
    console.error(`npm ${args.join(" ")} w packages/design-system zakończył się błędem (${String(result.status)}).`);
    process.exit(result.status ?? 1);
  }
}

const sources = Math.max(newest(join(pkg, "src")), newest(join(pkg, "fonts")));
if (existsSync(output) && statSync(output).mtimeMs >= sources && existsSync(join(pkg, "dist", "fonts"))) {
  console.log("CSS systemu projektowego jest aktualny.");
} else {
  console.log("Buduję CSS systemu projektowego (packages/design-system)…");
  if (!existsSync(join(pkg, "node_modules"))) npm(["ci", "--no-audit", "--no-fund"]);
  npm(["run", "build"]);
}
