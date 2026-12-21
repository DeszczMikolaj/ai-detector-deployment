import { afterEach, describe, expect, it, vi } from "vitest";
import { logRequest, routeLabel } from "../src/access-log.ts";

afterEach(() => {
  vi.restoreAllMocks();
});

describe("routeLabel", () => {
  it.each([
    ["*", "unmatched"],
    ["/*", "unmatched"],
    ["/analyze", "/analyze"],
    ["/admin/:id", "/admin/:id"],
  ])("%s -> %s", (pattern, label) => {
    expect(routeLabel(pattern)).toBe(label);
  });
});

describe("logRequest", () => {
  const entry = { requestId: "id-1", method: "GET", route: "/", status: 200, durationMs: 3 };

  it("writes one JSON line at info level for non-5xx", () => {
    const log = vi.spyOn(console, "log").mockImplementation(() => undefined);
    logRequest(entry);
    expect(log).toHaveBeenCalledOnce();
    const line = JSON.parse(String(log.mock.calls[0]?.[0])) as Record<string, unknown>;
    expect(line).toMatchObject({ event: "request", level: "info", request_id: "id-1", route: "/", status: 200, duration_ms: 3 });
    expect(typeof line.ts).toBe("string");
    expect(line).not.toHaveProperty("client_request_id");
  });

  it("adds client_request_id only when the client sent a valid one", () => {
    const log = vi.spyOn(console, "log").mockImplementation(() => undefined);
    logRequest({ ...entry, clientRequestId: "3b241101-e2bb-4255-8caf-4136c566a962" });
    logRequest({ ...entry, clientRequestId: null });
    const lines = log.mock.calls.map((c) => JSON.parse(String(c[0])) as Record<string, unknown>);
    expect(lines[0]).toMatchObject({ client_request_id: "3b241101-e2bb-4255-8caf-4136c566a962" });
    expect(lines[1]).not.toHaveProperty("client_request_id");
  });

  it("logs 5xx at error level on stderr and labels unmatched routes", () => {
    const error = vi.spyOn(console, "error").mockImplementation(() => undefined);
    logRequest({ ...entry, route: "*", status: 503 });
    const line = JSON.parse(String(error.mock.calls[0]?.[0])) as Record<string, unknown>;
    expect(line).toMatchObject({ level: "error", route: "unmatched", status: 503 });
  });
});
