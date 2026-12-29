// Z02 preparation: smoke tests of a DEPLOYED Worker. Nothing is started here and no secret
// is needed; the address comes from E2E_BASE_URL.
//   E2E_BASE_URL=https://web.plai-detektor.workers.dev npm run test:remote
// E2E_REMOTE_EVAL=1 evaluates one synthetic text with the real service, exactly once (the
// test has no retries). Without it the evaluation service is never called.
import { defineConfig, devices } from "@playwright/test";

const baseURL = process.env.E2E_BASE_URL;
if (!baseURL || !URL.canParse(baseURL)) throw new Error("Set E2E_BASE_URL to the address of the deployed Worker, e.g. https://web.plai-detektor.workers.dev");
const channel = process.env.E2E_CHANNEL;

export default defineConfig({
  testDir: "e2e-remote",
  outputDir: ".e2e/remote-results",
  workers: 1,
  fullyParallel: false,
  forbidOnly: Boolean(process.env.CI),
  // A real network is involved here, unlike in the local suite. The evaluation test opts out.
  retries: process.env.CI ? 2 : 0,
  // Pages answer in about a second. A hanging panel must fail well before the job timeout, so
  // that the run ends as a failure; the evaluation test sets a longer limit itself.
  timeout: 30_000,
  expect: { timeout: 10_000 },
  reporter: process.env.CI ? [["list"], ["html", { outputFolder: ".e2e/remote-report", open: "never" }]] : "list",
  use: { baseURL, trace: "retain-on-failure", locale: "pl-PL" },
  projects: [{ name: "remote", use: { ...devices["Desktop Chrome"], ...(channel ? { channel } : {}) } }],
});
