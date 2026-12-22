// Builds dist/web.css and dist/admin.css with the pinned Tailwind standalone CLI
// (scripts/tailwind.sh downloads and verifies it) and copies fonts/*.woff2 to dist/fonts/.
// No Node.js is needed to *use* the output: services copy dist/ as static files.
import { spawnSync } from "node:child_process";
import { cpSync, existsSync, mkdirSync, readdirSync, rmSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const dist = join(root, "dist");
const ENTRIES = ["web", "admin"];

function run(cmd, args) {
  const result = spawnSync(cmd, args, { cwd: root, encoding: "utf8", stdio: ["ignore", "pipe", "inherit"] });
  if (result.error) throw result.error;
  if (result.status !== 0) {
    throw new Error(`${cmd} ${args.join(" ")} exited with ${result.status}`);
  }
  return result.stdout.trim();
}

/**
 * bash for scripts/tailwind.sh. On Windows a plain "bash" in PowerShell is often the WSL
 * launcher (System32\bash.exe), which cannot run this script against the Windows files,
 * so the bash of Git for Windows is used when it can be found.
 */
function findBash() {
  if (process.platform !== "win32") return "bash";
  const execPath = spawnSync("git", ["--exec-path"], { encoding: "utf8" }).stdout?.trim();
  const candidates = [
    execPath && join(execPath, "..", "..", "..", "bin", "bash.exe"),
    process.env.ProgramFiles && join(process.env.ProgramFiles, "Git", "bin", "bash.exe"),
  ].filter(Boolean);
  return candidates.find((p) => existsSync(p)) ?? "bash";
}

const tailwind = run(findBash(), ["scripts/tailwind.sh"]).split("\n").pop();

rmSync(dist, { recursive: true, force: true });
mkdirSync(dist, { recursive: true });

for (const entry of ENTRIES) {
  run(tailwind, ["--input", `src/${entry}.css`, "--output", `dist/${entry}.css`, "--minify"]);
  console.log(`built dist/${entry}.css`);
}

const fonts = join(root, "fonts");
if (existsSync(fonts)) {
  const woff2 = readdirSync(fonts).filter((f) => f.endsWith(".woff2"));
  mkdirSync(join(dist, "fonts"), { recursive: true });
  for (const file of [...woff2, "OFL.txt"].filter((f) => existsSync(join(fonts, f)))) {
    cpSync(join(fonts, file), join(dist, "fonts", file));
  }
  console.log(`copied ${woff2.length} font files to dist/fonts/`);
}
