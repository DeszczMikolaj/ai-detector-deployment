import { describe, expect, it } from "vitest";
import { acceptClientRequestId, resolveRequestId, uuidv7 } from "../src/request-id.ts";

const V4 = "3b241101-e2bb-4255-8caf-4136c566a962";
const V7 = "0193b6a4-7f2e-7c3a-9b1d-5e8f2a4c6d10";

describe("acceptClientRequestId", () => {
  it("accepts a canonical UUIDv4", () => {
    expect(acceptClientRequestId(V4)).toBe(V4);
  });

  it("accepts a canonical UUIDv7", () => {
    expect(acceptClientRequestId(V7)).toBe(V7);
  });

  it("normalises uppercase hex to lowercase", () => {
    expect(acceptClientRequestId(V4.toUpperCase())).toBe(V4);
  });

  it.each([
    ["too long", `${V4}0`],
    ["trailing newline", `${V4}\n`],
    ["header injection", `${V4.slice(0, 34)}\r\nX`],
    ["empty", ""],
    ["missing hyphens", V4.replaceAll("-", "").padEnd(36, "0")],
    ["version 0", "3b241101-e2bb-0255-8caf-4136c566a962"],
    ["version 9", "3b241101-e2bb-9255-8caf-4136c566a962"],
    ["variant 11xx", "3b241101-e2bb-4255-ccaf-4136c566a962"],
    ["non-hex", "3b241101-e2bb-4255-8caf-4136c566a96g"],
    ["braces", `{${V4.slice(1, 35)}}`],
  ])("rejects %s", (_, raw) => {
    expect(acceptClientRequestId(raw)).toBeNull();
  });

  it("rejects a missing header", () => {
    expect(acceptClientRequestId(null)).toBeNull();
    expect(acceptClientRequestId(undefined)).toBeNull();
  });
});

describe("uuidv7", () => {
  it("produces a canonical version-7 UUID", () => {
    const id = uuidv7();
    expect(acceptClientRequestId(id)).toBe(id);
    expect(id[14]).toBe("7");
    expect("89ab").toContain(id[19]);
  });

  it("encodes the timestamp in the first 48 bits", () => {
    const now = 1_765_000_000_123;
    const id = uuidv7(now);
    expect(Number.parseInt(id.slice(0, 8) + id.slice(9, 13), 16)).toBe(now);
  });

  it("is unique for the same millisecond", () => {
    const ids = new Set(Array.from({ length: 100 }, () => uuidv7(0)));
    expect(ids.size).toBe(100);
  });
});

describe("resolveRequestId", () => {
  it("keeps a valid client id, lowercased", () => {
    expect(resolveRequestId(V4.toUpperCase())).toBe(V4);
  });

  it("generates a UUIDv7 for an invalid or missing header", () => {
    for (const raw of [undefined, null, "", "not-a-uuid"]) {
      const id = resolveRequestId(raw);
      expect(acceptClientRequestId(id)).toBe(id);
      expect(id[14]).toBe("7");
    }
  });
});
