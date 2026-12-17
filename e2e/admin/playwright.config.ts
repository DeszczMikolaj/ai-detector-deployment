// Z06: end-to-end tests of the admin panel on its fake,demo profile (in-memory fakes, no database, no Docker,
// no secrets, nothing beyond 127.0.0.1). Every test starts its own application, see src/fixtures.ts.
// Chromium only (CI time). Locally E2E_CHANNEL=chrome uses an installed Chrome instead of the Playwright build.
import { defineConfig, devices } from "@playwright/test";

const channel = process.env.E2E_CHANNEL;

export default defineConfig({
  testDir: "tests",
  outputDir: ".e2e/results",
  // Applications are isolated per test (own port, state and log), so workers may run in parallel.
  workers: 2,
  fullyParallel: true,
  forbidOnly: Boolean(process.env.CI),
  // No retries: a flaky test is a bug to fix, not to hide.
  retries: 0,
  // Includes the start of the JVM; the run scenario polls six steps every 3 s.
  timeout: 120_000,
  expect: { timeout: 10_000 },
  reporter: process.env.CI ? [["list"], ["html", { outputFolder: ".e2e/report", open: "never" }]] : "list",
  use: {
    trace: "retain-on-failure",
    locale: "pl-PL",
    timezoneId: "Europe/Warsaw",
  },
  projects: [{ name: "chromium", use: { ...devices["Desktop Chrome"], ...(channel ? { channel } : {}) } }],
});
