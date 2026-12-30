// Z04: end-to-end tests of the client panel on `wrangler dev` with a local stand-in of
// POST /evaluate (contract C1 fixtures). No network beyond 127.0.0.1, no secrets.
// Chromium only (CI time). Locally E2E_CHANNEL=chrome uses an installed Chrome instead
// of downloading the Playwright build.
import { defineConfig, devices } from "@playwright/test";
import { BASE_URL } from "./e2e/settings.ts";

const channel = process.env.E2E_CHANNEL;

export default defineConfig({
  testDir: "e2e",
  globalSetup: "./e2e/global-setup.ts",
  outputDir: ".e2e/results",
  // One wrangler dev instance; tests are independent but share the Worker log (WN-10).
  workers: 1,
  fullyParallel: false,
  forbidOnly: Boolean(process.env.CI),
  retries: 0,
  timeout: 30_000,
  expect: { timeout: 10_000 },
  reporter: process.env.CI ? [["list"], ["html", { outputFolder: ".e2e/report", open: "never" }]] : "list",
  use: {
    baseURL: BASE_URL,
    trace: "retain-on-failure",
    // The panel answers in Polish; axe and dates assume it.
    locale: "pl-PL",
  },
  projects: [
    {
      name: "chromium",
      use: { ...devices["Desktop Chrome"], ...(channel ? { channel } : {}) },
    },
  ],
});
