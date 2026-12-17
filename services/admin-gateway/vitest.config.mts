import { cloudflareTest } from "@cloudflare/vitest-plugin";
import { defineConfig } from "vitest/config";

export default defineConfig({
  plugins: [
    cloudflareTest({
      wrangler: { configPath: "./wrangler.jsonc" },
      // Tests never reach the Cloudflare account: the VPC binding would otherwise open a
      // remote proxy session with the local wrangler login. Tests inject a double instead.
      remoteBindings: false,
    }),
  ],
  test: {
    include: ["test/**/*.test.{ts,tsx}"],
    coverage: {
      // v8 coverage is not available inside workerd; istanbul instruments the source.
      provider: "istanbul",
      include: ["src/**/*.{ts,tsx}"],
      exclude: ["src/generated/**"],
      reporter: ["text", "lcov"],
      thresholds: { lines: 80, functions: 80, branches: 80, statements: 80 },
    },
  },
});
