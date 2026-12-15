// Single source of the security headers. The Worker sets them on every response it
// renders; scripts/build-assets.mjs copies them into public/_headers, because static
// assets are served before the Worker runs. Keep this file free of non-erasable
// TypeScript syntax: Node.js imports it directly with type stripping.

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
