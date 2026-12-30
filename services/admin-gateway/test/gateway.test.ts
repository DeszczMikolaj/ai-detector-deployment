import { afterEach, describe, expect, it, vi } from "vitest";
import { env } from "cloudflare:workers";
import { SECURITY_HEADERS } from "@tai-detektor/worker-shared/security-policy";
import { findCspViolations } from "../../../packages/design-system/scripts/lib/csp.mjs";
import { createApp, STOPPED_RETRY_AFTER_SECONDS } from "../src/app.tsx";
import { failingUpstream, freshIp, hangingUpstream, ORIGIN, SECRET, testEnv, upstream } from "./helpers.ts";

type LogLine = Record<string, unknown>;

function captureLogs(): { lines: () => LogLine[]; raw: () => string } {
  const out: string[] = [];
  const push = (line: unknown) => out.push(String(line));
  vi.spyOn(console, "log").mockImplementation(push);
  vi.spyOn(console, "error").mockImplementation(push);
  return { lines: () => out.map((l) => JSON.parse(l) as LogLine), raw: () => out.join("\n") };
}

afterEach(() => {
  vi.restoreAllMocks();
});

const ok = () => new Response("<!DOCTYPE html><title>admin</title>", { headers: { "Content-Type": "text/html" } });

describe("proxy to admin-api", () => {
  it("adds X-Gateway-Verify and forwarding headers, strips client-supplied ones", async () => {
    const up = upstream(ok);
    const app = createApp();
    const res = await app.request(
      `${ORIGIN}/jobs?page=2`,
      {
        headers: {
          "X-Gateway-Verify": "forged",
          "X-Forwarded-For": "10.0.0.1",
          "X-Forwarded-Host": "evil.example",
          Forwarded: "for=10.0.0.1",
          "X-Real-IP": "10.0.0.1",
          "Cf-Access-Jwt-Assertion": "forged.jwt.token",
          "CF-Connecting-IP": "203.0.113.9",
          Cookie: "SESSION=abc",
        },
      },
      testEnv({ ADMIN_API: up.binding }),
    );
    expect(res.status).toBe(200);
    expect(up.requests).toHaveLength(1);
    const sent = up.requests[0];
    if (!sent) throw new Error("no upstream request");
    expect(new URL(sent.url).pathname + new URL(sent.url).search).toBe("/jobs?page=2");
    // VPC service has only http_port: the upstream scheme is always http (TLS ends at the tunnel).
    expect(new URL(sent.url).protocol).toBe("http:");
    expect(sent.headers.get("X-Gateway-Verify")).toBe(SECRET);
    expect(sent.headers.get("X-Forwarded-For")).toBe("203.0.113.9");
    expect(sent.headers.get("X-Forwarded-Host")).toBe("admin.plai-detektor.workers.dev");
    expect(sent.headers.get("X-Forwarded-Proto")).toBe("https");
    expect(sent.headers.get("Forwarded")).toBeNull();
    expect(sent.headers.get("X-Real-IP")).toBeNull();
    expect(sent.headers.get("Cf-Access-Jwt-Assertion")).toBeNull();
    expect(sent.headers.get("Cookie")).toBe("SESSION=abc");
    expect(sent.headers.get("X-Request-Id")).toBe(res.headers.get("X-Request-Id"));
    expect(sent.redirect).toBe("manual");
  });

  it("omits X-Forwarded-For when Cloudflare sent no client IP", async () => {
    const up = upstream(ok);
    await createApp().request(`${ORIGIN}/`, { headers: { "X-Forwarded-For": "10.0.0.1" } }, testEnv({ ADMIN_API: up.binding }));
    expect(up.requests[0]?.headers.get("X-Forwarded-For")).toBeNull();
  });

  it("passes the request body and method through", async () => {
    const up = upstream(async (req) => new Response(await req.text(), { status: 201 }));
    const res = await createApp().request(
      `${ORIGIN}/samples`,
      { method: "PUT", body: "a=1&b=2", headers: { "Content-Type": "application/x-www-form-urlencoded" } },
      testEnv({ ADMIN_API: up.binding }),
    );
    expect(res.status).toBe(201);
    expect(await res.text()).toBe("a=1&b=2");
    expect(up.requests[0]?.method).toBe("PUT");
  });

  it("relays redirects and every Set-Cookie unchanged", async () => {
    const up = upstream(() => {
      const headers = new Headers({ Location: "/dashboard" });
      headers.append("Set-Cookie", "SESSION=new; Path=/; Secure; HttpOnly; SameSite=Strict");
      headers.append("Set-Cookie", "XSRF-TOKEN=t; Path=/; Secure; SameSite=Strict");
      return new Response(null, { status: 302, headers });
    });
    const res = await createApp().request(`${ORIGIN}/dashboard-redirect`, {}, testEnv({ ADMIN_API: up.binding }));
    expect(res.status).toBe(302);
    expect(res.headers.get("Location")).toBe("/dashboard");
    expect(res.headers.getSetCookie()).toEqual([
      "SESSION=new; Path=/; Secure; HttpOnly; SameSite=Strict",
      "XSRF-TOKEN=t; Path=/; Secure; SameSite=Strict",
    ]);
  });

  it("keeps admin-api security headers and fills in the missing ones", async () => {
    const upstreamCsp = "default-src 'self'; form-action 'self'";
    const up = upstream(
      () => new Response("x", { headers: { "Content-Security-Policy": upstreamCsp, "Cache-Control": "no-cache, no-store, max-age=0" } }),
    );
    const res = await createApp().request(`${ORIGIN}/`, {}, testEnv({ ADMIN_API: up.binding }));
    expect(res.headers.get("Content-Security-Policy")).toBe(upstreamCsp);
    expect(res.headers.get("Cache-Control")).toBe("no-cache, no-store, max-age=0");
    expect(res.headers.get("X-Content-Type-Options")).toBe("nosniff");
    expect(res.headers.get("X-Frame-Options")).toBe("DENY");
    expect(res.headers.get("Strict-Transport-Security")).toBe(SECURITY_HEADERS["Strict-Transport-Security"]);
    expect(SECURITY_HEADERS["Strict-Transport-Security"]).toMatch(/^max-age=31536000\b/);
  });

  it("adds no-store when admin-api sent no Cache-Control", async () => {
    const res = await createApp().request(`${ORIGIN}/`, {}, testEnv({ ADMIN_API: upstream(ok).binding }));
    expect(res.headers.get("Cache-Control")).toBe("no-store");
  });

  it("streams the upstream body after the header deadline has passed", async () => {
    const stream = new ReadableStream<Uint8Array>({
      async start(controller) {
        controller.enqueue(new TextEncoder().encode("part1,"));
        await new Promise((r) => setTimeout(r, 80));
        controller.enqueue(new TextEncoder().encode("part2"));
        controller.close();
      },
    });
    const app = createApp({ upstreamTimeoutMs: 30 });
    const res = await app.request(`${ORIGIN}/export.csv`, {}, testEnv({ ADMIN_API: upstream(() => new Response(stream)).binding }));
    expect(res.status).toBe(200);
    expect(await res.text()).toBe("part1,part2");
  });

  it("logs the proxied request as route 'proxy' without URL, query or cookies", async () => {
    const logs = captureLogs();
    await createApp().request(
      `${ORIGIN}/samples?search=tajny-tekst`,
      { headers: { Cookie: "SESSION=abc", "CF-Connecting-IP": "203.0.113.5" } },
      testEnv({ ADMIN_API: upstream(ok).binding }),
    );
    expect(logs.lines()).toContainEqual(expect.objectContaining({ event: "request", route: "proxy", status: 200 }));
    expect(logs.raw()).not.toMatch(/tajny-tekst|SESSION|203\.0\.113\.5|samples|example-gateway-secret/);
  });
});

describe("deadline of requests that change data", () => {
  const slow = () => upstream(async () => {
    await new Promise((resolve) => setTimeout(resolve, 80));
    return new Response("imported");
  });
  const options = { upstreamTimeoutMs: 20, writeTimeoutMs: 5_000 };

  it.each(["POST", "PUT", "PATCH", "DELETE"])("waits longer for %s, so a slow import does not look like a stopped panel", async (method) => {
    const res = await createApp(options).request(`${ORIGIN}/admin/samples/import`, { method }, testEnv({ ADMIN_API: slow().binding }));
    expect(res.status).toBe(200);
    expect(await res.text()).toBe("imported");
  });

  it("keeps the short deadline for reads and still ends a hanging write", async () => {
    vi.spyOn(console, "error").mockImplementation(() => undefined);
    const read = await createApp(options).request(`${ORIGIN}/admin`, {}, testEnv({ ADMIN_API: slow().binding }));
    expect(read.status).toBe(503);
    const write = await createApp({ writeTimeoutMs: 20 }).request(`${ORIGIN}/admin/x`, { method: "POST" }, testEnv({ ADMIN_API: hangingUpstream().binding }));
    expect(write.status).toBe(503);
  });
});

describe("stopped instance (503 page)", () => {
  it.each([
    ["fetch exception", () => failingUpstream(new Error("Network connection lost")), "fetch_error"],
    ["timeout", () => hangingUpstream(), "timeout"],
  ])("renders the budget page on %s", async (_, make, reason) => {
    const logs = captureLogs();
    const up = make();
    const res = await createApp({ upstreamTimeoutMs: 20 }).request(`${ORIGIN}/`, {}, testEnv({ ADMIN_API: up.binding }));
    expect(res.status).toBe(503);
    expect(res.headers.get("Retry-After")).toBe(String(STOPPED_RETRY_AFTER_SECONDS));
    expect(res.headers.get("Cache-Control")).toBe("no-store");
    for (const [name, value] of Object.entries(SECURITY_HEADERS)) expect(res.headers.get(name)).toBe(value);
    const html = await res.text();
    expect(html).toContain("Panel administratora jest wyłączony, żeby oszczędzać budżet");
    expect(html).toContain(`href="${env.START_URL}"`);
    expect(html).toMatch(/href="\/_gateway\/assets\/admin\.[0-9a-f]{10}\.css"/);
    expect(html).toContain(res.headers.get("X-Request-Id") ?? "missing");
    expect(findCspViolations(html)).toEqual([]);
    expect(logs.lines()).toContainEqual(expect.objectContaining({ event: "upstream_unavailable", reason, level: "error" }));
  });

  it("aborts the upstream call when the deadline passes", async () => {
    const up = hangingUpstream();
    await createApp({ upstreamTimeoutMs: 10 }).request(`${ORIGIN}/`, {}, testEnv({ ADMIN_API: up.binding }));
    expect(up.aborted()).toBe(true);
  });
});

describe("configuration", () => {
  it.each([
    ["missing gateway secret", { GATEWAY_VERIFY_SECRET: undefined }, "missing_gateway_secret"],
    ["blank gateway secret", { GATEWAY_VERIFY_SECRET: "  " }, "missing_gateway_secret"],
    ["only ACCESS_AUD", { ACCESS_AUD: "aud" }, "partial_access_config"],
    ["only ACCESS_TEAM_DOMAIN", { ACCESS_TEAM_DOMAIN: "team.cloudflareaccess.com" }, "partial_access_config"],
    ["foreign team domain", { ACCESS_AUD: "aud", ACCESS_TEAM_DOMAIN: "evil.example" }, "invalid_access_team_domain"],
  ])("fails closed with 503 on %s, without calling admin-api", async (_, overrides, reason) => {
    const logs = captureLogs();
    const up = upstream(ok);
    const res = await createApp().request(`${ORIGIN}/`, {}, testEnv({ ADMIN_API: up.binding, ...overrides }));
    expect(res.status).toBe(503);
    expect(res.headers.get("Retry-After")).toBeNull();
    expect(await res.text()).toContain("nie ma kompletnej konfiguracji");
    expect(up.requests).toHaveLength(0);
    expect(logs.lines()).toContainEqual(expect.objectContaining({ event: "config_error", reason, level: "error" }));
  });
});

describe("login rate limit", () => {
  it("allows 5 POST /login per minute per IP, then answers 429 without calling admin-api", async () => {
    const up = upstream(() => new Response(null, { status: 302, headers: { Location: "/login?error" } }));
    const app = createApp();
    const ip = freshIp();
    const login = () =>
      app.request(
        `${ORIGIN}/login`,
        { method: "POST", body: "username=a&password=b", headers: { "CF-Connecting-IP": ip, "Content-Type": "application/x-www-form-urlencoded" } },
        testEnv({ ADMIN_API: up.binding }),
      );
    for (let i = 0; i < 5; i++) expect((await login()).status).toBe(302);
    const logs = captureLogs();
    const limited = await login();
    expect(limited.status).toBe(429);
    expect(limited.headers.get("Retry-After")).toBe("60");
    expect(await limited.text()).toContain("Za dużo prób logowania");
    expect(up.requests).toHaveLength(5);
    expect(logs.lines()).toContainEqual(expect.objectContaining({ event: "login_rate_limited" }));
    expect(logs.raw()).not.toContain(ip);
  });

  it("does not limit other IPs or GET /login", async () => {
    const up = upstream(ok);
    const app = createApp();
    for (let i = 0; i < 7; i++) {
      const res = await app.request(`${ORIGIN}/login`, { headers: { "CF-Connecting-IP": "192.0.2.77" } }, testEnv({ ADMIN_API: up.binding }));
      expect(res.status).toBe(200);
    }
    const other = await app.request(`${ORIGIN}/login`, { method: "POST", headers: { "CF-Connecting-IP": freshIp() } }, testEnv({ ADMIN_API: up.binding }));
    expect(other.status).toBe(200);
  });
});

describe("own endpoints and errors", () => {
  it("GET /_gateway/healthz answers without admin-api", async () => {
    const up = upstream(ok);
    const res = await createApp().request(`${ORIGIN}/_gateway/healthz`, {}, testEnv({ ADMIN_API: up.binding, GATEWAY_VERIFY_SECRET: undefined }));
    expect(res.status).toBe(200);
    expect(await res.json()).toEqual({ status: "ok" });
    expect(up.requests).toHaveLength(0);
  });

  it("returns the deployed commit in X-App-Version and omits the header without a tag", async () => {
    const health = async (tag: string) =>
      createApp().request(`${ORIGIN}/_gateway/healthz`, {}, testEnv({ CF_VERSION_METADATA: { id: "test", tag, timestamp: "2026-12-29T00:00:00Z" } }));
    expect((await health("0123456789ab")).headers.get("X-App-Version")).toBe("0123456789ab");
    expect((await health("")).headers.has("X-App-Version")).toBe(false);
  });

  it("echoes a canonical client X-Request-Id and replaces an invalid one", async () => {
    const id = "3b241101-e2bb-4255-8caf-4136c566a962";
    const app = createApp();
    const e = testEnv({ ADMIN_API: upstream(ok).binding });
    expect((await app.request(`${ORIGIN}/`, { headers: { "X-Request-Id": id.toUpperCase() } }, e)).headers.get("X-Request-Id")).toBe(id);
    const replaced = (await app.request(`${ORIGIN}/`, { headers: { "X-Request-Id": "not-a-uuid" } }, e)).headers.get("X-Request-Id");
    expect(replaced).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-7/);
  });

  it("renders 500 and logs only the error name on an unexpected failure", async () => {
    const logs = captureLogs();
    const brokenLimiter = { limit: () => Promise.reject(new TypeError("secret detail")) } as unknown as RateLimit;
    const res = await createApp().request(
      `${ORIGIN}/login`,
      { method: "POST" },
      testEnv({ ADMIN_API: upstream(ok).binding, LOGIN_LIMITER: brokenLimiter }),
    );
    expect(res.status).toBe(500);
    expect(await res.text()).toContain("Błąd bramy");
    expect(logs.lines()).toContainEqual(expect.objectContaining({ event: "unhandled_error", error: "TypeError" }));
    expect(logs.raw()).not.toContain("secret detail");
  });

  it("logs route patterns: the health route by name, everything proxied as proxy", async () => {
    const logs = captureLogs();
    const app = createApp();
    const e = testEnv({ ADMIN_API: upstream(ok).binding });
    await app.request(`${ORIGIN}/_gateway/healthz`, {}, e);
    await app.request(`${ORIGIN}/login`, { method: "POST", headers: { "CF-Connecting-IP": freshIp() } }, e);
    const routes = logs.lines().filter((l) => l.event === "request").map((l) => l.route);
    expect(routes).toEqual(["/_gateway/healthz", "proxy"]);
  });
});

describe("static assets", () => {
  it("serves the hashed admin.css with immutable caching and security headers", async () => {
    const page = await (await createApp().request(`${ORIGIN}/x`, {}, testEnv({ ADMIN_API: failingUpstream(new Error("down")).binding }))).text();
    const href = /href="(\/_gateway\/assets\/admin\.[0-9a-f]{10}\.css)"/.exec(page)?.[1];
    expect(href).toBeDefined();
    const res = await env.ASSETS.fetch(`${ORIGIN}${href ?? ""}`);
    expect(res.status).toBe(200);
    expect(res.headers.get("Cache-Control")).toBe("public, max-age=31536000, immutable");
    expect(res.headers.get("Content-Security-Policy")).toBe(SECURITY_HEADERS["Content-Security-Policy"]);
  });
});
