import { parseConfigFileTextToJson } from "typescript";
import { describe, expect, it } from "vitest";
import adminGateway from "../../../services/admin-gateway/wrangler.jsonc?raw";
import web from "../../../services/web/wrangler.jsonc?raw";

interface WranglerConfig {
  observability?: {
    logs?: { enabled?: boolean; invocation_logs?: boolean };
    traces?: { enabled?: boolean };
  };
  logpush?: boolean;
}

function parse(source: string): WranglerConfig {
  const { config, error } = parseConfigFileTextToJson("wrangler.jsonc", source) as { config?: WranglerConfig; error?: unknown };
  expect(error).toBeUndefined();
  return config ?? {};
}

// /privacy promises that no IP address is stored (ADR-0006, S12). Cloudflare turns the
// invocation log on by default, so a missing key is a leak as well: only `false` passes.
describe.each([
  ["services/web", web],
  ["services/admin-gateway", adminGateway],
])("%s/wrangler.jsonc keeps client IP addresses out of the logs", (_service, source) => {
  const config = parse(source);

  it("turns the automatic invocation log off", () => {
    expect(config.observability?.logs?.invocation_logs).toBe(false);
  });

  it("keeps the Worker's own JSON logs on", () => {
    expect(config.observability?.logs?.enabled).toBe(true);
  });

  it("does not export request data another way (traces, Logpush)", () => {
    expect(config.observability?.traces?.enabled ?? false).toBe(false);
    expect(config.logpush ?? false).toBe(false);
  });
});
