import { afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import type { JWTVerifyGetKey } from "jose";
import { createLocalJWKSet, exportJWK, generateKeyPair, SignJWT } from "jose";
import { remoteKeySet, verifyAccessJwt } from "../src/access-jwt.ts";
import { createApp } from "../src/app.tsx";
import type { AccessConfig } from "../src/config.ts";
import { ORIGIN, testEnv, upstream } from "./helpers.ts";

const TEAM = "example-team.cloudflareaccess.com";
const config: AccessConfig = {
  issuer: `https://${TEAM}`,
  audience: "example-aud-tag",
  certsUrl: `https://${TEAM}/cdn-cgi/access/certs`,
};

let keys: JWTVerifyGetKey;
let sign: (claims: { aud?: string; iss?: string; exp?: number | string }) => Promise<string>;
let foreignToken: string;

beforeAll(async () => {
  const { publicKey, privateKey } = await generateKeyPair("RS256");
  const jwk = { ...(await exportJWK(publicKey)), kid: "k1", alg: "RS256" };
  keys = createLocalJWKSet({ keys: [jwk] });
  sign = ({ aud = config.audience, iss = config.issuer, exp = "5m" }) =>
    new SignJWT({ email: "admin@example.com" })
      .setProtectedHeader({ alg: "RS256", kid: "k1" })
      .setIssuer(iss)
      .setAudience(aud)
      .setIssuedAt()
      .setExpirationTime(exp)
      .sign(privateKey);
  const other = await generateKeyPair("RS256");
  foreignToken = await new SignJWT({})
    .setProtectedHeader({ alg: "RS256", kid: "k1" })
    .setIssuer(config.issuer)
    .setAudience(config.audience)
    .setExpirationTime("5m")
    .sign(other.privateKey);
});

afterEach(() => {
  vi.restoreAllMocks();
});

describe("verifyAccessJwt", () => {
  it("accepts a valid token", async () => {
    expect(await verifyAccessJwt(await sign({}), config, keys)).toEqual({ ok: true });
  });

  it.each([
    ["missing", () => Promise.resolve(undefined), "missing_token"],
    ["empty", () => Promise.resolve(""), "missing_token"],
    ["wrong audience", () => sign({ aud: "other-app" }), "invalid_token"],
    ["wrong issuer", () => sign({ iss: "https://evil.cloudflareaccess.com" }), "invalid_token"],
    ["expired", () => sign({ exp: Math.floor(Date.now() / 1000) - 120 }), "expired_token"],
    ["foreign signature", () => Promise.resolve(foreignToken), "invalid_token"],
    ["garbage", () => Promise.resolve("not.a.jwt"), "invalid_token"],
  ])("rejects a %s token", async (_, token, reason) => {
    expect(await verifyAccessJwt(await token(), config, keys)).toEqual({ ok: false, reason });
  });

  it("reuses one remote key set per certs URL", () => {
    expect(remoteKeySet(config.certsUrl)).toBe(remoteKeySet(config.certsUrl));
    expect(remoteKeySet("https://other.cloudflareaccess.com/cdn-cgi/access/certs")).not.toBe(remoteKeySet(config.certsUrl));
  });
});

describe("gateway with Access enabled", () => {
  const accessEnv = (binding: Fetcher) => testEnv({ ADMIN_API: binding, ACCESS_AUD: config.audience, ACCESS_TEAM_DOMAIN: TEAM.toUpperCase() });

  it("proxies a request with a valid Access token and does not forward the token", async () => {
    const up = upstream(() => new Response("ok"));
    const res = await createApp({ accessKeys: keys }).request(
      `${ORIGIN}/`,
      { headers: { "Cf-Access-Jwt-Assertion": await sign({}) } },
      accessEnv(up.binding),
    );
    expect(res.status).toBe(200);
    expect(up.requests[0]?.headers.get("Cf-Access-Jwt-Assertion")).toBeNull();
  });

  it("answers 403 without calling admin-api and logs only the reason", async () => {
    const lines: string[] = [];
    vi.spyOn(console, "log").mockImplementation((l: unknown) => lines.push(String(l)));
    const up = upstream(() => new Response("ok"));
    const token = await sign({ aud: "other-app" });
    const res = await createApp({ accessKeys: keys }).request(`${ORIGIN}/`, { headers: { "Cf-Access-Jwt-Assertion": token } }, accessEnv(up.binding));
    expect(res.status).toBe(403);
    expect(await res.text()).toContain("Brak dostępu");
    expect(up.requests).toHaveLength(0);
    expect(lines.join("\n")).toContain('"reason":"invalid_token"');
    expect(lines.join("\n")).not.toContain(token);
  });
});
