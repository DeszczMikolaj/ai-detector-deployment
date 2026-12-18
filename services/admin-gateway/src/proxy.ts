/**
 * Request and response handling for the hop gateway -> admin-api (Workers VPC).
 * Pure functions over Fetch API objects, so they are tested without a network.
 */

export const GATEWAY_VERIFY_HEADER = "X-Gateway-Verify";

/**
 * Removed from every incoming request: a client must not be able to supply the gateway
 * secret, forge forwarding headers (U-07 locks out per login + IP) or pass an Access
 * token that admin-api might trust. The gateway sets its own values below.
 */
export const STRIPPED_REQUEST_HEADERS = [
  "x-gateway-verify",
  "cf-access-jwt-assertion",
  "forwarded",
  "x-forwarded-for",
  "x-forwarded-host",
  "x-forwarded-proto",
  "x-forwarded-port",
  "x-forwarded-prefix",
  "x-real-ip",
] as const;

export interface UpstreamContext {
  verifySecret: string;
  requestId: string;
  signal: AbortSignal;
}

/** The request admin-api receives: same method, path, query, body and cookies. */
export function buildUpstreamRequest(incoming: Request, ctx: UpstreamContext): Request {
  const url = new URL(incoming.url);
  const headers = new Headers(incoming.headers);
  for (const name of STRIPPED_REQUEST_HEADERS) headers.delete(name);

  headers.set(GATEWAY_VERIFY_HEADER, ctx.verifySecret);
  headers.set("X-Forwarded-Host", url.host);
  headers.set("X-Forwarded-Proto", url.protocol.slice(0, -1));
  const clientIp = incoming.headers.get("CF-Connecting-IP");
  if (clientIp) headers.set("X-Forwarded-For", clientIp);
  headers.set("X-Request-Id", ctx.requestId);

  // The scheme of the URL passed to a Workers VPC binding picks the port and TLS on the hop from the
  // tunnel to admin-api. The VPC service exposes only http_port 8080 (plain HTTP inside the EC2
  // instance), so the upstream URL is always http:; the Worker-to-tunnel hop stays encrypted, and
  // X-Forwarded-Proto above still tells Spring the browser used HTTPS.
  url.protocol = "http:";

  return new Request(url, {
    method: incoming.method,
    headers,
    body: incoming.body,
    // Spring's redirects (login, logout, PRG) must reach the browser with their
    // Set-Cookie headers instead of being followed inside the Worker.
    redirect: "manual",
    signal: ctx.signal,
  });
}

export class UpstreamTimeoutError extends Error {
  override readonly name = "UpstreamTimeoutError";
}

/**
 * Calls admin-api with a deadline for the response headers only. The body then streams
 * without a deadline (CSV exports, SSE in P10): a stopped instance fails fast anyway.
 */
export async function fetchWithHeaderDeadline(
  fetcher: Pick<Fetcher, "fetch">,
  build: (signal: AbortSignal) => Request,
  timeoutMs: number,
): Promise<Response> {
  const controller = new AbortController();
  let timer: ReturnType<typeof setTimeout> | undefined;
  const deadline = new Promise<never>((_, reject) => {
    timer = setTimeout(() => {
      const error = new UpstreamTimeoutError(`no response headers within ${String(timeoutMs)} ms`);
      // Reject first so the race settles as a timeout, then cancel the pending call.
      reject(error);
      controller.abort(error);
    }, timeoutMs);
  });
  try {
    return await Promise.race([fetcher.fetch(build(controller.signal)), deadline]);
  } finally {
    clearTimeout(timer);
  }
}

/** Mutable copy of the upstream response: status, body stream and every Set-Cookie kept as is. */
export function relayResponse(upstream: Response): Response {
  return new Response(upstream.body, upstream);
}
