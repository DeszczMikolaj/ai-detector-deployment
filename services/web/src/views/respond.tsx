import type { Context } from "hono";
import type { Child } from "hono/jsx";
import type { ContentfulStatusCode } from "hono/utils/http-status";
import type { AppEnv } from "../env.ts";
import type { ErrorMessage } from "../messages-pl.ts";
import { messages } from "../messages-pl.ts";
import { ErrorBox } from "./evaluation.tsx";
import { HomePage } from "./pages.tsx";
import { renderPage } from "./render.tsx";

/** htmx sends HX-Request: true; anything else is a plain form POST (works without JS). */
export function isHtmx(c: Context<AppEnv>): boolean {
  return c.req.header("HX-Request") === "true";
}

/**
 * Answer of POST /analyze: only the result region for htmx, the full page with the
 * text back in the form otherwise. Same status code in both cases (etap IV, tab. 10).
 */
export function respondEvaluation(c: Context<AppEnv>, status: ContentfulStatusCode, region: Child, text: string) {
  // The same URL returns a fragment or a page; caches must not mix them (no-store anyway).
  c.header("Vary", "HX-Request");
  if (isHtmx(c)) return c.html(<>{region}</>, status);
  return renderPage(
    c,
    { title: messages.home.title, current: "home", scripts: true, children: <HomePage text={text} region={region} /> },
    status,
  );
}

export function respondEvaluationError(c: Context<AppEnv>, status: ContentfulStatusCode, message: ErrorMessage, text: string) {
  return respondEvaluation(c, status, <ErrorBox message={message} requestId={c.get("requestId")} status={status} />, text);
}

/** The text field of the form; parseBody caches, so calling it twice is cheap. */
export async function formText(c: Context<AppEnv>): Promise<string> {
  const body = await c.req.parseBody();
  const value = body.text;
  return typeof value === "string" ? value : "";
}
