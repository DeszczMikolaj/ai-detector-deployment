import { describe, expect, it } from "vitest";
import type { RateLimiter } from "../src/rate-limit.ts";
import { UNKNOWN_CLIENT, withinRateLimit } from "../src/rate-limit.ts";

function recordingLimiter(success: boolean): RateLimiter & { keys: string[] } {
  const keys: string[] = [];
  return {
    keys,
    limit({ key }) {
      keys.push(key);
      return Promise.resolve({ success });
    },
  };
}

describe("withinRateLimit", () => {
  it("keys the limiter on CF-Connecting-IP", async () => {
    const limiter = recordingLimiter(true);
    expect(await withinRateLimit(limiter, new Headers({ "CF-Connecting-IP": "203.0.113.7" }))).toBe(true);
    expect(limiter.keys).toEqual(["203.0.113.7"]);
  });

  it("falls back to a shared bucket and reports a denied request", async () => {
    const limiter = recordingLimiter(false);
    expect(await withinRateLimit(limiter, new Headers())).toBe(false);
    expect(limiter.keys).toEqual([UNKNOWN_CLIENT]);
  });
});
