import { describe, expect, it } from "vitest";
import { applySecurityHeaders, CONTENT_SECURITY_POLICY, SECURITY_HEADERS } from "../src/security-policy.ts";

describe("CONTENT_SECURITY_POLICY", () => {
  it("has no unsafe sources and denies framing", () => {
    expect(CONTENT_SECURITY_POLICY).not.toMatch(/unsafe-|\*|data:|https?:/);
    expect(CONTENT_SECURITY_POLICY).toContain("default-src 'none'");
    expect(CONTENT_SECURITY_POLICY).toContain("frame-ancestors 'none'");
  });
});

describe("applySecurityHeaders", () => {
  it("overwrite sets every header, replacing existing values", () => {
    const headers = new Headers({ "Content-Security-Policy": "default-src *" });
    applySecurityHeaders(headers, "overwrite");
    for (const [name, value] of Object.entries(SECURITY_HEADERS)) expect(headers.get(name)).toBe(value);
  });

  it("fill-missing keeps upstream values and adds only absent headers", () => {
    const upstreamCsp = "default-src 'self'; form-action 'self'";
    const headers = new Headers({ "Content-Security-Policy": upstreamCsp, "X-Frame-Options": "SAMEORIGIN" });
    applySecurityHeaders(headers, "fill-missing");
    expect(headers.get("Content-Security-Policy")).toBe(upstreamCsp);
    expect(headers.get("X-Frame-Options")).toBe("SAMEORIGIN");
    expect(headers.get("X-Content-Type-Options")).toBe("nosniff");
    expect(headers.get("Referrer-Policy")).toBe("no-referrer");
  });
});
