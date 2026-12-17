import type { Context } from "hono";
import { raw } from "hono/html";
import type { ContentfulStatusCode } from "hono/utils/http-status";
import { isDemoMode } from "../config.ts";
import type { AppEnv } from "../env.ts";
import type { ErrorMessage } from "../messages-pl.ts";
import type { ShellProps } from "./Shell.tsx";
import { Shell } from "./Shell.tsx";
import { ErrorPage } from "./pages.tsx";

export function renderPage(c: Context<AppEnv>, props: Omit<ShellProps, "demo">, status: ContentfulStatusCode = 200) {
  return c.html(
    <>
      {raw("<!DOCTYPE html>")}
      <Shell {...props} demo={isDemoMode(c.env)} />
    </>,
    status,
  );
}

/** Error page with the request id, so a user can quote it when reporting a problem. */
export function renderError(c: Context<AppEnv>, status: ContentfulStatusCode, message: ErrorMessage) {
  return renderPage(c, { title: message.title, children: <ErrorPage message={message} requestId={c.get("requestId")} /> }, status);
}
