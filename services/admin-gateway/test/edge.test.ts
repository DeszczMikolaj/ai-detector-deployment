// Edge cases of the gateway's request hardening (D3, ADR-0027): every forwarding or secret
// header a client could forge is dropped or replaced, the login limit cannot be dodged
// through the query string or a missing client IP, and the 503 page stays safe with an
// unusual START_URL.
import { afterEach, describe, expect, it, vi } from "vitest";
import { createApp, STOPPED_RETRY_AFTER_SECONDS } from "../src/app.tsx";
import { GATEWAY_VERIFY_HEADER, STRIPPED_REQUEST_HEADERS } from "../src/proxy.ts";
import { failingUpstream, freshIp, ORIGIN, SECRET, testEnv, upstream } from "./helpers.ts";

afterEach(() => {
  vi.restoreAllMocks();
});

const ok = () => new Response("ok", { headers: { "Content-Type": "text/plain" } });

/** Headers the gateway sets itself after stripping; everything else must be gone. */
const REPLACED: Record<string, (ip: string) => string | null> = {
  "x-gateway-verify": () => SECRET,
  "x-forwarded-for": (ip) => ip,
  "x-forwarded-host": () => "admin.plai-detektor.workers.dev",
  "x-forwarded-proto": () => "https",
};

describe("client-supplied forwarding and secret headers", () => {
  it.each(STRIPPED_REQUEST_HEADERS)("never passes a forged %s through", async (name) => {
    const up = upstream(ok);
    const ip = freshIp();
    // Upper case on the wire: header names are case-insensitive.
    await createApp().request(
      `${ORIGIN}/models`,
      { headers: { [name.toUpperCase()]: "forged-value", "CF-Connecting-IP": ip } },
      testEnv({ ADMIN_API: up.binding }),
    );
    const sent = up.requests[0]?.headers;
    if (!sent) throw new Error("no upstream request");
    const expected = REPLACED[name]?.(ip) ?? null;
    expect(sent.get(name)).toBe(expected);
    for (const [, value] of sent) expect(value).not.toContain("forged-value");
  });

  it("replaces a multi-hop X-Forwarded-For list with CF-Connecting-IP only (no append)", async () => {
    const up = upstream(ok);
    await createApp().request(
      `${ORIGIN}/`,
      { headers: { "X-Forwarded-For": "10.0.0.1, 10.0.0.2", "CF-Connecting-IP": "203.0.113.50" } },
      testEnv({ ADMIN_API: up.binding }),
    );
    expect(up.requests[0]?.headers.get("X-Forwarded-For")).toBe("203.0.113.50");
  });

  it("sends exactly one gateway secret even when the client repeats the header", async () => {
    const up = upstream(ok);
    const headers = new Headers();
    headers.append(GATEWAY_VERIFY_HEADER, "forged-1");
    headers.append(GATEWAY_VERIFY_HEADER, "forged-2");
    await createApp().request(`${ORIGIN}/`, { headers }, testEnv({ ADMIN_API: up.binding }));
    expect(up.requests[0]?.headers.get(GATEWAY_VERIFY_HEADER)).toBe(SECRET);
  });

  it("never returns the gateway secret to the client, also on the 503 page", async () => {
    const proxied = await createApp().request(`${ORIGIN}/`, {}, testEnv({ ADMIN_API: upstream(ok).binding }));
    const stopped = await createApp().request(`${ORIGIN}/`, {}, testEnv({ ADMIN_API: failingUpstream(new Error("down")).binding }));
    for (const res of [proxied, stopped]) {
      for (const [, value] of res.headers) expect(value).not.toContain(SECRET);
      expect(await res.text()).not.toContain(SECRET);
    }
  });
});

describe("login limit edges", () => {
  const login = (app: ReturnType<typeof createApp>, path: string, headers: Record<string, string>, binding: Fetcher) =>
    app.request(`${ORIGIN}${path}`, { method: "POST", body: "username=a&password=b", headers }, testEnv({ ADMIN_API: binding }));

  it("counts POST /login with a query string against the same limit", async () => {
    const up = upstream(() => new Response(null, { status: 302, headers: { Location: "/login?error" } }));
    const app = createApp();
    const ip = freshIp();
    for (let i = 0; i < 5; i++) expect((await login(app, `/login?attempt=${String(i)}`, { "CF-Connecting-IP": ip }, up.binding)).status).toBe(302);
    expect((await login(app, "/login?continue", { "CF-Connecting-IP": ip }, up.binding)).status).toBe(429);
    expect(up.requests).toHaveLength(5);
  });

  // Suggested by M. Deszcz in the review of #94.
  it.each(["/login/", "/LOGIN", "//login", "/login;a=1", "/%6Cogin", "/login%2F", "/login%20", "/%4C%4FGIN//"])(
    "counts POST %s against the login limit and forwards the path unchanged",
    async (path) => {
      vi.spyOn(console, "log").mockImplementation(() => undefined);
      const up = upstream(() => new Response(null, { status: 302 }));
      const app = createApp();
      const ip = freshIp();
      // The variant shares the bucket with the canonical address.
      for (let i = 0; i < 4; i++) expect((await login(app, "/login", { "CF-Connecting-IP": ip }, up.binding)).status).toBe(302);
      expect((await login(app, path, { "CF-Connecting-IP": ip }, up.binding)).status).toBe(302);
      expect((await login(app, path, { "CF-Connecting-IP": ip }, up.binding)).status).toBe(429);
      expect(new URL(up.requests[4]?.url ?? "").pathname).toBe(path);
    },
  );

  it.each(["/", "/logins", "/login/reset", "/admin/login", "/%E0%A4%A"])("does not limit POST %s", async (path) => {
    const up = upstream(() => new Response(null, { status: 302 }));
    const app = createApp();
    const ip = freshIp();
    for (let i = 0; i < 7; i++) expect((await login(app, path, { "CF-Connecting-IP": ip }, up.binding)).status).toBe(302);
  });

  it("fails closed without CF-Connecting-IP: all such requests share one bucket", async () => {
    vi.spyOn(console, "log").mockImplementation(() => undefined);
    const up = upstream(() => new Response(null, { status: 302 }));
    const app = createApp();
    const statuses: number[] = [];
    for (let i = 0; i < 6; i++) statuses.push((await login(app, "/login", {}, up.binding)).status);
    expect(statuses.at(-1)).toBe(429);
  });

  it("ignores a forged X-Forwarded-For as the limiter key", async () => {
    const up = upstream(() => new Response(null, { status: 302 }));
    const app = createApp();
    const ip = freshIp();
    for (let i = 0; i < 5; i++) await login(app, "/login", { "CF-Connecting-IP": ip, "X-Forwarded-For": `10.9.9.${String(i)}` }, up.binding);
    vi.spyOn(console, "log").mockImplementation(() => undefined);
    expect((await login(app, "/login", { "CF-Connecting-IP": ip, "X-Forwarded-For": "10.9.9.99" }, up.binding)).status).toBe(429);
  });
});

describe("503 page for a stopped instance", () => {
  it("escapes START_URL in the link", async () => {
    vi.spyOn(console, "error").mockImplementation(() => undefined);
    const res = await createApp().request(
      `${ORIGIN}/`,
      {},
      testEnv({ ADMIN_API: failingUpstream(new Error("down")).binding, START_URL: 'https://example.invalid/start?a=1&b="x"' }),
    );
    const html = await res.text();
    expect(html).toContain('href="https://example.invalid/start?a=1&amp;b=&quot;x&quot;"');
  });

  it("answers a POST (form submit while stopped) with the same page and Retry-After", async () => {
    vi.spyOn(console, "error").mockImplementation(() => undefined);
    const res = await createApp().request(
      `${ORIGIN}/samples`,
      { method: "POST", body: "a=1", headers: { "Content-Type": "application/x-www-form-urlencoded", "CF-Connecting-IP": freshIp() } },
      testEnv({ ADMIN_API: failingUpstream(new Error("down")).binding }),
    );
    expect(res.status).toBe(503);
    expect(res.headers.get("Retry-After")).toBe(String(STOPPED_RETRY_AFTER_SECONDS));
    expect(res.headers.get("Cache-Control")).toBe("no-store");
  });
});
