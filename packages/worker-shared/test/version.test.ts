import { describe, expect, it, vi } from "vitest";
import { waitForVersion } from "../scripts/wait-for-version.mjs";
import { appVersion } from "../src/version.ts";

const TAG = "0123456789ab";

describe("appVersion", () => {
  it("returns the commit tag set by CI", () => {
    expect(appVersion({ tag: TAG })).toBe(TAG);
  });

  it.each([undefined, {}, { tag: "" }, { tag: "v1" }, { tag: `${TAG}cdef` }, { tag: "0123456789AB" }])("returns null for %j", (metadata) => {
    expect(appVersion(metadata)).toBeNull();
  });
});

describe("waitForVersion (smoke test after a deployment)", () => {
  /** Answers with the given versions in turn; the last one repeats. */
  function fetchSequence(...answers: (string | null | Error)[]) {
    let i = 0;
    return vi.fn(() => {
      const answer = answers[Math.min(i++, answers.length - 1)];
      if (answer instanceof Error) return Promise.reject(answer);
      return Promise.resolve(new Response("{}", { headers: answer ? { "X-App-Version": answer } : {} }));
    });
  }
  /** Fake clock: only sleeping moves time, so 60 s pass at once. */
  function clock() {
    let time = 0;
    return { now: () => time, sleep: (ms: number) => Promise.resolve((time += ms)) };
  }
  const url = "https://web.example/healthz";

  it("waits until the new version answers several times in a row", async () => {
    const fetch = fetchSequence("aaaaaaaaaaaa", new Error("network"), TAG, "aaaaaaaaaaaa", TAG);
    await expect(waitForVersion(url, TAG, { fetch, ...clock() })).resolves.toEqual({ ok: true, attempts: 7, last: TAG });
  });

  it("counts slow answers against the deadline", async () => {
    const { now, sleep } = clock();
    const slow = async () => {
      await sleep(4000);
      throw new Error("timeout");
    };
    await expect(waitForVersion(url, TAG, { fetch: slow, now, sleep })).resolves.toMatchObject({ ok: false, attempts: 10 });
  });

  it("gives up after the limit and reports the version that still answers", async () => {
    const fetch = fetchSequence("aaaaaaaaaaaa");
    await expect(waitForVersion(url, TAG, { fetch, ...clock() })).resolves.toEqual({ ok: false, attempts: 30, last: "aaaaaaaaaaaa" });
    expect(fetch).toHaveBeenCalledTimes(30);
  });

  it("does not accept a response without the header or with an error status", async () => {
    await expect(waitForVersion(url, TAG, { fetch: fetchSequence(null), ...clock() })).resolves.toMatchObject({ ok: false, last: "none" });
    const failing = () => Promise.resolve(new Response("", { status: 500, headers: { "X-App-Version": TAG } }));
    await expect(waitForVersion(url, TAG, { fetch: failing, ...clock() })).resolves.toMatchObject({ ok: false, last: "HTTP 500" });
  });
});
