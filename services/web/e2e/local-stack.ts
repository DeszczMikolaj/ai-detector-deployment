// Local stack shared by the end-to-end tests (Z04) and `npm run demo` (P14): the
// /evaluate stand-in and `wrangler dev` in local mode, with no calls to Cloudflare.
import type { ChildProcess } from "node:child_process";
import { spawn, spawnSync } from "node:child_process";
import { createWriteStream } from "node:fs";
import { startMockEvaluate } from "./mock-evaluate.mjs";
import { ORIGIN_VERIFY, WEB_DIR } from "./settings.ts";

const STARTUP_TIMEOUT_MS = 90_000;

export interface LocalStackOptions {
  webPort: number;
  mockPort: number;
  /** Everything wrangler dev prints, including the Worker's JSON logs. */
  logFile: string;
  /** Extra Worker variables for this run only (wrangler dev --var). */
  vars?: Readonly<Record<string, string>>;
}

async function waitForHealth(child: ChildProcess, baseUrl: string, logFile: string): Promise<void> {
  const deadline = Date.now() + STARTUP_TIMEOUT_MS;
  while (Date.now() < deadline) {
    if (child.exitCode !== null) throw new Error(`wrangler dev exited with ${String(child.exitCode)}; see ${logFile}`);
    try {
      const res = await fetch(`${baseUrl}/healthz`);
      if (res.ok) return;
    } catch {
      // not listening yet
    }
    await new Promise((r) => setTimeout(r, 500));
  }
  throw new Error(`wrangler dev did not answer /healthz in ${String(STARTUP_TIMEOUT_MS / 1000)} s; see ${logFile}`);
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

/** Starts the stack, waits until it answers, and returns the function that stops it. */
export async function startLocalStack({ webPort, mockPort, logFile, vars = {} }: LocalStackOptions): Promise<() => Promise<void>> {
  const mock = await startMockEvaluate({ port: mockPort, secret: ORIGIN_VERIFY });
  const workerVars = {
    EVALUATE_URL: `http://127.0.0.1:${String(mockPort)}/evaluate`,
    ORIGIN_VERIFY_SECRET: ORIGIN_VERIFY,
    ...vars,
  };

  const log = createWriteStream(logFile);
  const wrangler = spawn(
    process.execPath,
    [
      "node_modules/wrangler/bin/wrangler.js",
      "dev",
      "--ip",
      "127.0.0.1",
      "--port",
      String(webPort),
      ...Object.entries(workerVars).flatMap(([name, value]) => ["--var", `${name}:${value}`]),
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
    await waitForHealth(wrangler, `http://127.0.0.1:${String(webPort)}`, logFile);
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
