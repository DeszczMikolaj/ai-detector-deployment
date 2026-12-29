import type { Child } from "hono/jsx";
import { assets } from "../generated/asset-manifest.ts";
import { messages } from "../messages-pl.ts";

export type NavKey = keyof typeof messages.site.nav;

const NAV: readonly { key: NavKey; href: string }[] = [
  { key: "home", href: "/" },
  { key: "methodology", href: "/methodology" },
  { key: "privacy", href: "/privacy" },
];

export interface ShellProps {
  title: string;
  current?: NavKey;
  children?: Child;
  /** Loads htmx and progressive.js (evaluation page only). */
  scripts?: boolean;
  /** Says in the footer that results are samples (`npm run demo` only). */
  demo?: boolean;
}

/**
 * htmx 2 settings for a strict CSP and WN-10: no injected <style>, no eval, no history
 * snapshots (they would copy the textarea into localStorage), and 4xx/5xx fragments are
 * swapped in so the error box appears where the result would.
 */
export const HTMX_CONFIG = {
  includeIndicatorStyles: false,
  allowEval: false,
  allowScriptTags: false,
  historyCacheSize: 0,
  refreshOnHistoryMiss: true,
  selfRequestsOnly: true,
  responseHandling: [
    { code: "204", swap: false },
    { code: "[2345]..", swap: true, error: false },
  ],
} as const;

/** Page frame: relative URLs only, so a later host change needs no code change. */
export function Shell({ title, current, children, scripts = false, demo = false }: ShellProps) {
  const pageTitle = title === messages.site.name ? title : `${title} · ${messages.site.name}`;
  return (
    <html lang="pl">
      <head>
        <meta charset="utf-8" />
        <meta name="viewport" content="width=device-width, initial-scale=1" />
        <meta name="robots" content="noindex" />
        <title>{pageTitle}</title>
        <link rel="stylesheet" href={assets["web.css"]} />
        {scripts && (
          <>
            <meta name="htmx-config" content={JSON.stringify(HTMX_CONFIG)} />
            <script src={assets["htmx.js"]} defer></script>
            <script src={assets["progressive.js"]} defer></script>
          </>
        )}
      </head>
      <body>
        <a class="sr-only focus:not-sr-only focus:absolute focus:left-4 focus:top-4 focus:bg-paper-0 focus:p-2" href="#main">
          {messages.site.skipLink}
        </a>
        <header class="flex flex-wrap items-baseline justify-between gap-4 border-b border-line-1 px-6 py-3">
          <a class="font-semibold no-underline" href="/">
            {messages.site.name}
          </a>
          <nav aria-label={messages.site.navLabel}>
            <ul class="m-0 flex list-none flex-wrap gap-6 p-0">
              {NAV.map(({ key, href }) => (
                <li>
                  <a href={href} aria-current={key === current ? "page" : undefined}>
                    {messages.site.nav[key]}
                  </a>
                </li>
              ))}
            </ul>
          </nav>
        </header>
        <main id="main" class="mx-auto flex max-w-240 flex-col gap-6 px-6 py-8" tabindex={-1}>
          {children}
        </main>
        <footer class="mx-auto max-w-240 border-t border-line-1 px-6 py-4">
          <p class="text-help">{messages.site.footer}</p>
          {demo && (
            <p class="font-semibold" data-demo-mode="">
              {messages.site.demoFooter}
            </p>
          )}
        </footer>
      </body>
    </html>
  );
}
