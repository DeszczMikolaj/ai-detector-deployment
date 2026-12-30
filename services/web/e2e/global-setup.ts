// Starts the local /evaluate stand-in and `wrangler dev` (local mode, no network calls to
// Cloudflare), and writes the Worker output to .e2e/worker.log for the WN-10 test.
import type { ChildProcess } from "node:child_process";
import { spawn, spawnSync } from "node:child_process";
import { createWriteStream, mkdirSync, rmSync } from "node:fs";
import { startMockEvaluate } from "./mock-evaluate.mjs";
import { BASE_URL, MOCK_PORT, MOCK_URL, ORIGIN_VERIFY, OUTPUT_DIR, WEB_DIR, WEB_PORT, WORKER_LOG } from "./settings.ts";

const STARTUP_TIMEOUT_MS = 90_000;

async function waitForHealth(child: ChildProcess): Promise<void> {
  const deadline = Date.now() + STARTUP_TIMEOUT_MS;
  while (Date.now() < deadline) {
    if (child.exitCode !== null) throw new Error(`wrangler dev exited with ${String(child.exitCode)}; see ${WORKER_LOG}`);
    try {
      const res = await fetch(`${BASE_URL}/healthz`);
      if (res.ok) return;
    } catch {
      // not listening yet
    }
    await new Promise((r) => setTimeout(r, 500));
  }
  throw new Error(`wrangler dev did not answer /healthz in ${String(STARTUP_TIMEOUT_MS / 1000)} s; see ${WORKER_LOG}`);
}

/** wrangler starts workerd as a child; the whole tree has to go. */
function killTree(child: ChildProcess): void {
  if (child.pid === undefined || child.exitCode !== null) return;
  if (process.platform === "win32") {
    spawnSync("taskkill", ["/PID", String(child.pid), "/T", "/F"], { stdio: "ignore" });
  } else {
    try {
      process.kill(-child.pid, "SIGTERM");
    } catch {
      // already gone
    }
  }
}

export default async function globalSetup(): Promise<() => Promise<void>> {
  rmSync(OUTPUT_DIR, { recursive: true, force: true });
  mkdirSync(OUTPUT_DIR, { recursive: true });
  const mock = await startMockEvaluate({ port: MOCK_PORT, secret: ORIGIN_VERIFY });

  const log = createWriteStream(WORKER_LOG);
  const wrangler = spawn(
    process.execPath,
    [
      "node_modules/wrangler/bin/wrangler.js",
      "dev",
      "--ip",
      "127.0.0.1",
      "--port",
      String(WEB_PORT),
      "--var",
      `EVALUATE_URL:${MOCK_URL}`,
      "--var",
      `ORIGIN_VERIFY_SECRET:${ORIGIN_VERIFY}`,
      "--show-interactive-dev-session=false",
    ],
    {
      cwd: WEB_DIR,
      env: { ...process.env, WRANGLER_SEND_METRICS: "false", NO_COLOR: "1", FORCE_COLOR: "0", CI: "true" },
      // Own process group on POSIX, so killTree can stop workerd as well.
      detached: process.platform !== "win32",
      stdio: ["ignore", "pipe", "pipe"],
    },
  );
  wrangler.stdout.pipe(log);
  wrangler.stderr.pipe(log);

  try {
    await waitForHealth(wrangler);
  } catch (error) {
    killTree(wrangler);
    await mock.close();
    throw error;
  }

  return async () => {
    killTree(wrangler);
    await mock.close();
    await new Promise<void>((resolve) => log.end(resolve));
  };
}
