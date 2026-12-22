// Local stand-in for POST /evaluate (contract C1) used by Z04: no network, no secrets.
// It answers with the fixtures of contracts/inference/fixtures, chosen by control words
// in the submitted text (the E2E texts are synthetic; client texts never reach it):
//   E2E-FIXTURE:<name>   answer with fixtures/<name>.json (ok-* with 200, problem-* with its status)
//   E2E-FAIL-ONCE:<key>  first call for <key> answers a plain 500, later calls fall through
//                        (the key is remembered for the whole run: use a fresh key per test run)
//   E2E-DROP             close the connection without an answer (the Worker maps it to 503)
//   E2E-THROTTLE         429 without problem+json, as API Gateway throttling (Worker: 429)
//   E2E-DELAY:<ms>       answer after <ms> milliseconds (cold-start hint after 3 s)
//   E2E-HANG             never answer (the Worker gives up after 28 s: 504)
//   PRZYPADEK-<1..5>     the cases of the interpretation test (P14). Neutral words on purpose:
//                        the participant sees the text and must not read the answer in it
// Default: ok-whole-ai. The service echoes X-Request-Id in request_id, as the real one
// is expected to (question to M. Deszcz in P11).
import { readFileSync } from "node:fs";
import { createServer } from "node:http";
import { fileURLToPath } from "node:url";

const FIXTURES = fileURLToPath(new URL("../../../contracts/inference/fixtures/", import.meta.url));

/** Order is not the order of the scale, so the number gives nothing away. */
export const DEMO_CASES = {
  1: "ok-whole-ambiguous",
  2: "ok-whole-human",
  3: "problem-text-too-short",
  4: "ok-whole-ai",
  5: "ok-windows-ai-ood",
};

function fixture(name) {
  if (!/^(ok|problem)-[a-z0-9-]+$/.test(name)) throw new Error(`bad fixture name ${name}`);
  return JSON.parse(readFileSync(`${FIXTURES}${name}.json`, "utf8"));
}

/**
 * @param {{ port: number, secret: string }} options
 * @returns {Promise<{ close: () => Promise<void>, calls: () => number }>}
 */
export function startMockEvaluate({ port, secret }) {
  const failedOnce = new Set();
  let calls = 0;
  const server = createServer((req, res) => {
    const chunks = [];
    req.on("data", (c) => chunks.push(c));
    req.on("end", () => {
      calls += 1;
      const send = (status, body, type = "application/json") => {
        res.writeHead(status, { "Content-Type": type });
        res.end(typeof body === "string" ? body : JSON.stringify(body));
      };
      if (req.method !== "POST" || req.url !== "/evaluate") return send(404, "not found", "text/plain");
      if (req.headers["x-origin-verify"] !== secret) return send(403, fixture("problem-origin-not-allowed"), "application/problem+json");

      let text;
      try {
        text = String(JSON.parse(Buffer.concat(chunks).toString("utf8")).text ?? "");
      } catch {
        return send(400, fixture("problem-invalid-body"), "application/problem+json");
      }
      if (text.includes("E2E-DROP")) {
        req.socket.destroy();
        return;
      }
      if (text.includes("E2E-HANG")) return;
      if (text.includes("E2E-THROTTLE")) return send(429, { message: "Too Many Requests" });
      const failKey = /E2E-FAIL-ONCE:([\w-]+)/.exec(text)?.[1];
      if (failKey && !failedOnce.has(failKey)) {
        failedOnce.add(failKey);
        return send(500, "Internal Server Error", "text/plain");
      }
      const demoCase = DEMO_CASES[/PRZYPADEK-([1-5])\b/.exec(text)?.[1]];
      const name = /E2E-FIXTURE:([a-z0-9-]+)/.exec(text)?.[1] ?? demoCase ?? "ok-whole-ai";
      const delay = Number(/E2E-DELAY:(\d+)/.exec(text)?.[1] ?? 0);
      const body = fixture(name);
      const answer = () => {
        if (name.startsWith("problem-")) return send(body.status, body, "application/problem+json");
        body.request_id = String(req.headers["x-request-id"] ?? body.request_id);
        return send(200, body);
      };
      if (delay > 0) setTimeout(answer, delay);
      else answer();
    });
  });
  return new Promise((resolve, reject) => {
    server.once("error", reject);
    server.listen(port, "127.0.0.1", () =>
      resolve({
        calls: () => calls,
        close: () => new Promise((done) => server.close(() => done())),
      }),
    );
  });
}
