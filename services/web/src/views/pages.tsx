import type { Child } from "hono/jsx";
import { MAX_TEXT_CHARS, MIN_ESTIMATED_TOKENS, TARGET_TOKENS } from "../evaluation/limits.ts";
import type { ErrorMessage } from "../messages-pl.ts";
import { messages } from "../messages-pl.ts";

export interface HomePageProps {
  /** Text sent by the client; rendered back so it is never lost (etap IV, tab. 11). */
  text?: string;
  /** Result or error shown below the form. */
  region?: Child;
}

/**
 * Evaluation form. Without JavaScript it is a plain POST that returns the full page.
 * With htmx only #result is replaced: no hx-push-url, so a result never gets a URL.
 */
export function HomePage({ text = "", region }: HomePageProps) {
  const m = messages.home;
  return (
    <>
      <h1 class="page-title">{m.title}</h1>
      <p class="prose-read">{m.lead}</p>
      <form
        class="panel flex flex-col gap-4"
        method="post"
        action="/analyze"
        hx-post="/analyze"
        hx-target="#result"
        hx-swap="innerHTML"
        hx-sync="this:replace"
        hx-indicator="#evaluate-indicator"
        hx-disabled-elt="find button[type=submit]"
        data-evaluate=""
        data-min-tokens={String(MIN_ESTIMATED_TOKENS)}
        data-target-tokens={String(TARGET_TOKENS)}
        data-max-chars={String(MAX_TEXT_CHARS)}
        data-msg-empty={m.estimate.empty}
        data-msg-short={m.estimate.short}
        data-msg-long={m.estimate.long}
        data-msg-ready={m.estimate.ready}
        data-msg-pending={m.pending}
        data-msg-cold-start={m.coldStart}
      >
        <div class="field">
          <label class="field__label" for="text">
            {m.textLabel}
          </label>
          <textarea
            class="field__input field__input--read"
            id="text"
            name="text"
            rows={12}
            required
            aria-describedby="text-hint text-estimate"
          >
            {/* Browsers drop one leading newline after <textarea>; this keeps the text intact. */}
            {`\n${text}`}
          </textarea>
          <p class="field__hint" id="text-hint">
            {m.textHint}
          </p>
          <p class="field__counter" id="text-estimate" aria-live="polite"></p>
        </div>
        <button class="btn self-start" type="submit">
          {m.submit}
        </button>
        {/* .htmx-indicator toggles display, so layout utilities live on an inner element:
            a "flex" class here would override display: none and show the indicator. */}
        <div class="htmx-indicator" id="evaluate-indicator">
          <div class="flex flex-col gap-2">
            <div class="wait-line" aria-hidden="true"></div>
            <p class="text-help">{m.pending}</p>
            <p class="text-help" data-cold-start hidden>
              {m.coldStart}
            </p>
          </div>
        </div>
        {/* The indicator is display: none until a request starts, and screen readers do not
            announce text that merely becomes visible. progressive.js writes the waiting state
            into this live region, which is always in the document. */}
        <p class="sr-only" id="evaluate-status" role="status" aria-live="polite" data-evaluate-status=""></p>
      </form>
      <div id="result" role="region" aria-label={m.resultRegion}>
        {region}
      </div>
    </>
  );
}

export function ArticlePage({ title, paragraphs }: { title: string; paragraphs: readonly string[] }) {
  return (
    <article class="flex flex-col gap-4">
      <h1 class="page-title">{title}</h1>
      {paragraphs.map((p) => (
        <p class="prose-read">{p}</p>
      ))}
    </article>
  );
}

export function ErrorPage({ message, requestId }: { message: ErrorMessage; requestId: string }) {
  return (
    <section class="flex flex-col gap-4" aria-labelledby="error-title">
      <h1 class="page-title" id="error-title">
        {message.title}
      </h1>
      <p class="prose-read">{message.body}</p>
      <p class="text-help">
        {messages.site.requestIdLabel}: <code>{requestId}</code>
      </p>
      <p>
        <a href="/">{messages.errors.backHome}</a>
      </p>
    </section>
  );
}
