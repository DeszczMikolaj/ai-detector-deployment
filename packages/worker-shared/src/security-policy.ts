// Single source of the security headers of both Workers (web, admin gateway). They set
// them on every response they render; scripts/build-assets.mjs copies them into
// public/_headers, because static assets are served before a Worker runs. Keep this
// file free of non-erasable TypeScript syntax: Node.js imports it with type stripping.

/** Strict CSP: no 'unsafe-inline', no third-party origins (ADR-0022). */
export const CONTENT_SECURITY_POLICY = [
  "default-src 'none'",
  "script-src 'self'",
  "style-src 'self'",
  "img-src 'self'",
  "font-src 'self'",
  "connect-src 'self'",
  "form-action 'self'",
  "base-uri 'none'",
  "frame-ancestors 'none'",
].join("; ");

export const SECURITY_HEADERS: Readonly<Record<string, string>> = {
  "Content-Security-Policy": CONTENT_SECURITY_POLICY,
  "X-Content-Type-Options": "nosniff",
  "Referrer-Policy": "no-referrer",
  "Permissions-Policy": "camera=(), microphone=(), geolocation=(), payment=(), usb=(), browsing-topics=()",
  "Cross-Origin-Opener-Policy": "same-origin",
  "Cross-Origin-Resource-Policy": "same-origin",
  // Legacy fallback for browsers without CSP frame-ancestors.
  "X-Frame-Options": "DENY",
  // No includeSubDomains/preload: that decision belongs to the owner of a future domain.
  "Strict-Transport-Security": "max-age=31536000",
};

/**
 * Pages may carry client text and results: never stored by browsers or proxies.
 * Workers send it on everything they render themselves.
 */
export const NO_STORE = "no-store";

/**
 * "overwrite": the Worker rendered the response, so its policy wins.
 * "fill-missing": the response came from an upstream (admin-api behind the gateway)
 * whose own policy is authoritative; only headers it did not send are added.
 */
export type HeaderMode = "overwrite" | "fill-missing";

export function applySecurityHeaders(headers: Headers, mode: HeaderMode): void {
  for (const [name, value] of Object.entries(SECURITY_HEADERS)) {
    if (mode === "overwrite" || !headers.has(name)) headers.set(name, value);
  }
}
