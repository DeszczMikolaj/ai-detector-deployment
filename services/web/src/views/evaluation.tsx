import type { EvaluateResponse } from "../evaluation/contract.ts";
import type { ErrorMessage } from "../messages-pl.ts";
import { messages } from "../messages-pl.ts";

/**
 * Minimal result of P11: category with symbol and label, evaluation mode and the
 * disclaimer. The scale, SHAP list and flags arrive with P12. The Worker maps the
 * category computed by the service to text; it never compares probabilities itself.
 */
export function EvaluationResult({ response, requestId }: { response: EvaluateResponse; requestId: string }) {
  const m = messages.result;
  const category = m.categories[response.document.category];
  return (
    <section class="panel flex flex-col gap-3" aria-labelledby="result-title">
      <h2 class="section-title" id="result-title" tabindex={-1} data-focus>
        {m.title}
      </h2>
      <p>
        <span class="text-help">{m.categoryLabel}: </span>
        <strong data-category={response.document.category}>
          <span aria-hidden="true">{category.symbol} </span>
          {category.label}
        </strong>
      </p>
      <p>
        <span class="text-help">{m.modeLabel}: </span>
        {m.modes[response.document.mode]}
      </p>
      <p class="prose-read">{m.disclaimer}</p>
      <p class="text-help">
        {messages.site.requestIdLabel}: <code>{requestId}</code>
      </p>
    </section>
  );
}

/** Error inside the result region; the text stays in the form above it. */
export function ErrorBox({ message, requestId }: { message: ErrorMessage; requestId: string }) {
  return (
    <section class="panel flex flex-col gap-3" role="alert" aria-labelledby="error-box-title">
      <h2 class="section-title" id="error-box-title" tabindex={-1} data-focus>
        {message.title}
      </h2>
      <p class="prose-read">{message.body}</p>
      <p class="text-help">
        {messages.site.requestIdLabel}: <code>{requestId}</code>
      </p>
    </section>
  );
}
