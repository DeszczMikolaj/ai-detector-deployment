import type { MiddlewareHandler } from "hono";
import type { AppEnv } from "../env.ts";

/**
 * Canonical RFC 9562 UUID: 8-4-4-4-12 lowercase hex, version 1-8, variant 10xx.
 * JavaScript's `$` (without the m flag) matches only at the very end of the input,
 * so a trailing newline cannot slip through as it would with Python's re.match.
 */
const CANONICAL_UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const UUID_LENGTH = 36;

/**
 * Accepts a client-supplied X-Request-Id only in canonical UUID form, normalised to
 * lowercase; anything else returns null and the caller generates its own UUIDv7.
 * The length check runs first so an oversized header is never scanned by the regex.
 */
export function acceptClientRequestId(raw: string | null | undefined): string | null {
  if (raw == null || raw.length !== UUID_LENGTH) return null;
  const id = raw.toLowerCase();
  return CANONICAL_UUID.test(id) ? id : null;
}

/** UUIDv7 (RFC 9562 §5.7): 48-bit Unix time in ms, then random bits. */
export function uuidv7(nowMs: number = Date.now()): string {
  const bytes = new Uint8Array(16);
  crypto.getRandomValues(bytes);
  let ts = nowMs;
  for (let i = 5; i >= 0; i--) {
    bytes[i] = ts % 256;
    ts = Math.floor(ts / 256);
  }
  bytes[6] = ((bytes[6] ?? 0) & 0x0f) | 0x70; // version 7
  bytes[8] = ((bytes[8] ?? 0) & 0x3f) | 0x80; // variant 10xx
  const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

export const requestId: MiddlewareHandler<AppEnv> = async (c, next) => {
  const id = acceptClientRequestId(c.req.header("X-Request-Id")) ?? uuidv7();
  c.set("requestId", id);
  await next();
  c.res.headers.set("X-Request-Id", id);
};
