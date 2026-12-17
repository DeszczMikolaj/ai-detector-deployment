import js from "@eslint/js";
import tseslint from "typescript-eslint";

export default tseslint.config(
  { ignores: ["node_modules/", "public/", "coverage/", ".wrangler/", "src/generated/", ".build/", ".e2e/", ".demo/", "dist/"] },
  js.configs.recommended,
  ...tseslint.configs.strictTypeChecked,
  {
    languageOptions: {
      // Two programs: Worker code (workers-types) and browser code (DOM), see tsconfig.client.json.
      parserOptions: { project: ["./tsconfig.json", "./tsconfig.client.json", "./tsconfig.e2e.json"], tsconfigRootDir: import.meta.dirname },
    },
    rules: {
      // Client text must never reach logs (ADR-0006): logging goes through src/log.ts only.
      "no-console": "error",
      // `interface Env extends Bindings {}` is how Cloudflare.Env is augmented.
      "@typescript-eslint/no-empty-object-type": ["error", { allowInterfaces: "with-single-extends" }],
    },
  },
  { files: ["src/log.ts", "scripts/**", "test/**", "e2e/**", "e2e-remote/**"], rules: { "no-console": "off" } },
  {
    files: ["**/*.mjs"],
    ...tseslint.configs.disableTypeChecked,
    languageOptions: {
      ...tseslint.configs.disableTypeChecked.languageOptions,
      globals: { process: "readonly", console: "readonly", URL: "readonly", Buffer: "readonly", setTimeout: "readonly" },
    },
  },
);
