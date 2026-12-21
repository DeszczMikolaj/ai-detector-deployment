import { cloudflareTest } from "@cloudflare/vitest-plugin";
import { defineConfig } from "vitest/config";

export default defineConfig({
  plugins: [cloudflareTest({ wrangler: { configPath: "./wrangler.jsonc" } })],
  test: {
    include: ["test/**/*.test.{ts,tsx}"],
    coverage: {
      // v8 coverage is not available inside workerd; istanbul instruments the source.
      provider: "istanbul",
      include: ["src/**/*.{ts,tsx}"],
      // progressive.ts is DOM wiring only; Z04 (Playwright) covers it in a real browser.
      exclude: ["src/generated/**", "src/client/progressive.ts"],
      reporter: ["text", "lcov"],
      thresholds: { lines: 80, functions: 80, branches: 80, statements: 80 },
    },
  },
});
