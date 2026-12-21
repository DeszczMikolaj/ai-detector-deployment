import { logEvent } from "./log.ts";

/**
 * Route label for the access log. Only the matched pattern is logged, never the raw
 * URL: a query string could carry client text (ADR-0006). A catch-all pattern means
 * that no route exists for the path.
 */
export function routeLabel(pattern: string): string {
  return pattern === "*" || pattern === "/*" ? "unmatched" : pattern;
}

export interface RequestLogEntry {
  requestId: string;
  /** Valid UUID sent by the client (D2): logged for correlation, never used upstream. */
  clientRequestId?: string | null;
  method: string;
  /** Matched route pattern, e.g. "/analyze" (not the URL). */
  route: string;
  status: number;
  durationMs: number;
}

/** One JSON line per request; 5xx responses are logged at error level. */
export function logRequest(entry: RequestLogEntry): void {
  logEvent("request", {
    level: entry.status >= 500 ? "error" : "info",
    request_id: entry.requestId,
    ...(entry.clientRequestId ? { client_request_id: entry.clientRequestId } : {}),
    method: entry.method,
    route: routeLabel(entry.route),
    status: entry.status,
    duration_ms: entry.durationMs,
  });
}
