import { env } from "cloudflare:workers";
import type { Bindings } from "../src/env.ts";

export const SECRET = "example-gateway-secret";
export const ORIGIN = "https://admin.plai-detektor.workers.dev";

export interface RecordingUpstream {
  binding: Fetcher;
  requests: Request[];
}

/** Workers VPC binding double: records what admin-api would receive. */
export function upstream(respond: (req: Request) => Response | Promise<Response>): RecordingUpstream {
  const requests: Request[] = [];
  const binding = {
    fetch(input: Request) {
      requests.push(input);
      return Promise.resolve(respond(input));
    },
  } as unknown as Fetcher;
  return { binding, requests };
}

export function failingUpstream(error: Error): RecordingUpstream {
  return upstream(() => Promise.reject(error));
}

/** Never answers, but honours the abort signal like a real fetch. */
export function hangingUpstream(): RecordingUpstream & { aborted: () => boolean } {
  let abortedFlag = false;
  const rec = upstream(
    (req) =>
      new Promise<Response>((_, reject) => {
        req.signal.addEventListener("abort", () => {
          abortedFlag = true;
          reject(new Error("aborted"));
        });
      }),
  );
  return { ...rec, aborted: () => abortedFlag };
}

/** Overrides may set a secret to undefined to simulate it being absent. */
export type EnvOverrides = { [K in keyof Bindings]?: Bindings[K] | undefined };

export function testEnv(overrides: EnvOverrides = {}): Bindings {
  return { ...env, GATEWAY_VERIFY_SECRET: SECRET, ...overrides } as Bindings;
}

let ipCounter = 0;
/** Unique client IP per test, so LOGIN_LIMITER buckets do not leak between tests. */
export function freshIp(): string {
  ipCounter += 1;
  return `198.51.100.${String(ipCounter)}`;
}
