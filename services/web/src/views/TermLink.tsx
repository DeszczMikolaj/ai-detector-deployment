import type { Child } from "hono/jsx";
import { messages } from "../messages-pl.ts";
import type { AnchorKey } from "./anchors.ts";
import { ANCHORS, methodologyHref } from "./anchors.ts";

/**
 * Link from the result to a term on /methodology. It opens a new tab: the result has no
 * URL (no hx-push-url, POST without JS), so leaving the page would lose it.
 */
export function TermLink({ to, children }: { to: AnchorKey; children: Child }) {
  return (
    <a href={methodologyHref(to)} target="_blank" rel="noopener" data-term={ANCHORS[to]}>
      {children}
      <span class="sr-only"> {messages.site.newTab}</span>
    </a>
  );
}
