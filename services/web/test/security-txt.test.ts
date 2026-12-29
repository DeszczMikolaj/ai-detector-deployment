import { env } from "cloudflare:workers";
import { describe, expect, it } from "vitest";
import { createApp } from "../src/app.tsx";

const DAY_MS = 24 * 60 * 60 * 1000;

describe("GET /.well-known/security.txt (RFC 9116)", () => {
  const load = async () => {
    const res = await createApp().request("/.well-known/security.txt", {}, env);
    return { res, body: await res.text() };
  };
  const field = (body: string, name: string) => body.split("\n").filter((line) => line.startsWith(`${name}: `)).map((line) => line.slice(name.length + 2));

  it("is plain text in UTF-8", async () => {
    const { res } = await load();
    expect(res.status).toBe(200);
    expect(res.headers.get("Content-Type")).toBe("text/plain; charset=utf-8");
  });

  it("has a contact, the languages and exactly one expiry date", async () => {
    const { body } = await load();
    expect(field(body, "Contact")).toEqual([expect.stringMatching(/^mailto:\S+@\S+$/)]);
    expect(field(body, "Preferred-Languages")).toEqual(["pl, en"]);
    expect(field(body, "Expires")).toHaveLength(1);
  });

  it("has not expired and expires within a year (check the contact, then move the date)", async () => {
    const { body } = await load();
    const expires = Date.parse(field(body, "Expires")[0] ?? "");
    expect(expires).toBeGreaterThan(Date.now());
    expect(expires).toBeLessThanOrEqual(Date.now() + 366 * DAY_MS);
  });
});
