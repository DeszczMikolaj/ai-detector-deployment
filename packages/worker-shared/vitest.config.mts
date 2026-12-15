import { defineConfig } from "vitest/config";

// Framework-free code: plain Node.js is enough (Headers and Web Crypto are globals).
// The Workers that import this package run their own tests in workerd.
export default defineConfig({
  test: {
    include: ["test/**/*.test.ts"],
    coverage: {
      provider: "v8",
      include: ["src/**/*.ts"],
      reporter: ["text", "lcov"],
      thresholds: { lines: 80, functions: 80, branches: 80, statements: 80 },
    },
  },
});
