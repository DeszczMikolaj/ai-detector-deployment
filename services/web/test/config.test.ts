import { env } from "cloudflare:workers";
import { describe, expect, it } from "vitest";
import { evaluationConfig } from "../src/config.ts";

const base = { ...env };

describe("evaluationConfig", () => {
  it("is null when secrets are missing", () => {
    expect(evaluationConfig({ ...base })).toBeNull();
  });

  it.each([
    ["blank secret", { EVALUATE_URL: "https://example-api.invalid/evaluate", ORIGIN_VERIFY_SECRET: "  " }],
    ["invalid URL", { EVALUATE_URL: "not a url", ORIGIN_VERIFY_SECRET: "example-secret" }],
    ["plain HTTP", { EVALUATE_URL: "http://example-api.invalid/evaluate", ORIGIN_VERIFY_SECRET: "example-secret" }],
  ])("is null for %s", (_, secrets) => {
    expect(evaluationConfig({ ...base, ...secrets })).toBeNull();
  });

  it("returns trimmed values when both secrets are valid", () => {
    expect(
      evaluationConfig({
        ...base,
        EVALUATE_URL: " https://example-api.invalid/evaluate ",
        ORIGIN_VERIFY_SECRET: "example-secret",
      }),
    ).toEqual({ url: "https://example-api.invalid/evaluate", originVerifySecret: "example-secret" });
  });
});
