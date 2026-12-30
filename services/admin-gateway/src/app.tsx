import { Hono } from "hono";
import { logEvent } from "@tai-detektor/worker-shared/log";
import { APP_VERSION_HEADER, appVersion } from "@tai-detektor/worker-shared/version";
import { ACCESS_JWT_HEADER, verifyAccessJwt } from "./access-jwt.ts";
import { gatewayConfig } from "./config.ts";
import type { AppEnv } from "./env.ts";
import { messages } from "./messages-pl.ts";
import { loginRateLimit } from "./middleware/login-limit.ts";
import { observability } from "./middleware/observability.ts";
import { buildUpstreamRequest, fetchWithHeaderDeadline, relayResponse, UpstreamTimeoutError } from "./proxy.ts";
import { renderGatewayPage } from "./views/render.tsx";

/** Seconds a browser should wait before retrying while the instance boots (ADR-0027 pt 4). */
export const STOPPED_RETRY_AFTER_SECONDS = 120;
/** Deadline for admin-api's response headers; a stopped instance fails much sooner. */
export const DEFAULT_UPSTREAM_TIMEOUT_MS = 10_000;
/**
 * Deadline for requests that change data. An import of 1000 samples answers only when it is
 * done (39-52 s measured on a laptop, 29.12.2026); giving up earlier would show "the panel is
 * off" for a change that was committed. Just below 120 s, Cloudflare's usual origin timeout.
 */
export const DEFAULT_WRITE_TIMEOUT_MS = 110_000;

const READ_METHODS = new Set(["GET", "HEAD", "OPTIONS"]);

export interface GatewayOptions {
  upstreamTimeoutMs?: number;
  writeTimeoutMs?: number;
  /** Key source for the optional Access JWT check (tests pass a local key set). */
  accessKeys?: Parameters<typeof verifyAccessJwt>[2];
}

export function createApp(options: GatewayOptions = {}) {
  const readTimeoutMs = options.upstreamTimeoutMs ?? DEFAULT_UPSTREAM_TIMEOUT_MS;
  const writeTimeoutMs = options.writeTimeoutMs ?? DEFAULT_WRITE_TIMEOUT_MS;
  const app = new Hono<AppEnv>();

  app.use("*", observability);

  // Liveness of the gateway itself; never calls admin-api, so it works while EC2 is stopped.
  // X-App-Version lets the smoke test wait until the deployed version answers.
  app.get("/_gateway/healthz", (c) => {
    const version = appVersion(c.env.CF_VERSION_METADATA);
    if (version !== null) c.header(APP_VERSION_HEADER, version);
    return c.json({ status: "ok" });
  });

  // Spring Security's login processing URL (M08), in every spelling that could mean it.
  app.post("*", loginRateLimit);

  app.all("*", async (c) => {
    const config = gatewayConfig(c.env);
    if (!config.ok) {
      logEvent("config_error", { level: "error", request_id: c.get("requestId"), reason: config.reason });
      return renderGatewayPage(c, 503, messages.misconfigured);
    }

    if (config.access !== null) {
      const check = await verifyAccessJwt(c.req.header(ACCESS_JWT_HEADER), config.access, options.accessKeys);
      if (!check.ok) {
        logEvent("access_denied", { request_id: c.get("requestId"), reason: check.reason });
        return renderGatewayPage(c, 403, messages.forbidden);
      }
    }

    let upstream: Response;
    try {
      upstream = await fetchWithHeaderDeadline(
        c.env.ADMIN_API,
        (signal) => buildUpstreamRequest(c.req.raw, { verifySecret: config.verifySecret, requestId: c.get("requestId"), signal }),
        READ_METHODS.has(c.req.method) ? readTimeoutMs : writeTimeoutMs,
      );
    } catch (error) {
      logEvent("upstream_unavailable", {
        level: "error",
        request_id: c.get("requestId"),
        reason: error instanceof UpstreamTimeoutError ? "timeout" : "fetch_error",
      });
      c.header("Retry-After", String(STOPPED_RETRY_AFTER_SECONDS));
      return renderGatewayPage(c, 503, messages.stopped, { href: c.env.START_URL, label: messages.stopped.startLink });
    }
    c.set("proxied", true);
    return relayResponse(upstream);
  });

  app.onError((err, c) => {
    // Error name only: messages may echo input.
    logEvent("unhandled_error", { level: "error", request_id: c.get("requestId"), error: err.name });
    return renderGatewayPage(c, 500, messages.internal);
  });

  return app;
}
