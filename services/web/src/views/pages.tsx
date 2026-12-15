import type { ErrorMessage } from "../messages-pl.ts";
import { messages } from "../messages-pl.ts";

export function HomePage() {
  const m = messages.home;
  return (
    <>
      <h1 class="page-title">{m.title}</h1>
      <p class="prose-read">{m.lead}</p>
      <form class="panel flex flex-col gap-4" method="post" action="/analyze">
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
            aria-describedby="text-hint"
          ></textarea>
          <p class="field__hint" id="text-hint">
            {m.textHint}
          </p>
        </div>
        <button class="btn self-start" type="submit">
          {m.submit}
        </button>
      </form>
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
