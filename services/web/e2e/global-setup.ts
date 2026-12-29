// Starts the local stack for Z04 and keeps the Worker output in .e2e/worker.log (WN-10 test).
import { mkdirSync, rmSync } from "node:fs";
import { startLocalStack } from "./local-stack.ts";
import { MOCK_PORT, OUTPUT_DIR, WEB_PORT, WORKER_LOG } from "./settings.ts";

export default async function globalSetup(): Promise<() => Promise<void>> {
  rmSync(OUTPUT_DIR, { recursive: true, force: true });
  mkdirSync(OUTPUT_DIR, { recursive: true });
  return startLocalStack({ webPort: WEB_PORT, mockPort: MOCK_PORT, logFile: WORKER_LOG });
}
