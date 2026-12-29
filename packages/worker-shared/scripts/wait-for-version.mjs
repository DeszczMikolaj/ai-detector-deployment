// Smoke test after a deployment: waits until <url> answers with X-App-Version = <tag>.
// Cloudflare switches its locations one after another, so for a short time a request may
// still reach the previous version; checking the page earlier gives a false alarm.
//
//   node wait-for-version.mjs <healthz url> <tag> <worker name>
import { setTimeout as delay } from "node:timers/promises";
import { pathToFileURL } from "node:url";

/** Every 2 s until the deadline (60 s by default); three matches in a row, because one may come from a single location. */
export async function waitForVersion(url, expected, options = {}) {
  const {
    fetch = globalThis.fetch,
    sleep = (ms) => delay(ms),
    now = Date.now,
    deadlineMs = 60_000,
    intervalMs = 2000,
    consecutive = 3,
  } = options;
  const deadline = now() + deadlineMs;
  let attempt = 0;
  let matches = 0;
  let last = "none";
  do {
    attempt += 1;
    try {
      const res = await fetch(url, { cache: "no-store", signal: AbortSignal.timeout(intervalMs * 2) });
      last = res.ok ? (res.headers.get("X-App-Version") ?? "none") : `HTTP ${String(res.status)}`;
    } catch (error) {
      last = error instanceof Error ? error.name : "error";
    }
    matches = last === expected ? matches + 1 : 0;
    if (matches >= consecutive) return { ok: true, attempts: attempt, last };
    await sleep(intervalMs);
  } while (now() < deadline);
  return { ok: false, attempts: attempt, last };
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const [url, expected, worker] = process.argv.slice(2);
  if (!url || !/^[0-9a-f]{12}$/.test(expected ?? "") || !worker) {
    console.error("usage: wait-for-version.mjs <healthz url> <12 characters of the commit> <worker name>");
    process.exit(2);
  }
  const result = await waitForVersion(url, expected);
  if (!result.ok) {
    console.error(
      `::error::${worker}: expected version ${expected}, still answering: ${result.last}. ` +
        `If the panel is broken, a human rolls back with: npx wrangler rollback --name ${worker} (docs/runbooks/cloudflare.md)`,
    );
    process.exit(1);
  }
  console.log(`${worker}: version ${expected} is live after ${String(result.attempts)} checks`);
}
