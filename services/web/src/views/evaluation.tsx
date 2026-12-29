import type { EvaluateResponse } from "../evaluation/contract.ts";
import type { ErrorMessage } from "../messages-pl.ts";
import { messages } from "../messages-pl.ts";
import { errorAction } from "./error-action.ts";
import { TermLink } from "./TermLink.tsx";
import { Flags } from "./result/Flags.tsx";
import { ProbabilityScale } from "./result/ProbabilityScale.tsx";
import { ShapList } from "./result/ShapList.tsx";
import { TechDetails } from "./result/TechDetails.tsx";
import { VerdictBand } from "./result/VerdictBand.tsx";

/**
 * Result of an evaluation (P12): verdict, scale with the thresholds of the response, the
 * "tekst nietypowy" flag, five features by |SHAP|, the fixed disclaimer and collapsed
 * technical details. The Worker maps what the service computed to text and graphics;
 * it never compares the score with thresholds itself.
 */
export function EvaluationResult({ response, requestId }: { response: EvaluateResponse; requestId: string }) {
  return (
    <section class="panel flex flex-col gap-5" aria-labelledby="result-title">
      <VerdictBand response={response} />
      <ProbabilityScale response={response} />
      <Flags response={response} />
      <ShapList response={response} />
      <p class="prose-read" data-disclaimer>
        {messages.result.disclaimer} <TermLink to="nextSteps">{messages.result.links.nextSteps}</TermLink>{" "}
        <TermLink to="limits">{messages.result.links.limits}</TermLink>
      </p>
      <TechDetails response={response} />
      <p class="text-help">
        {messages.site.requestIdLabel}: <code>{requestId}</code>
      </p>
    </section>
  );
}

export interface ErrorBoxProps {
  message: ErrorMessage;
  requestId: string;
  /** HTTP status of the answer; decides the next step offered (UC-K4). */
  status: number;
}

/**
 * Error inside the result region; the text stays in the form above it. The retry button
 * sits outside the form and submits it through the form attribute: a plain POST without
 * JavaScript, the same hx-post with htmx.
 */
export function ErrorBox({ message, requestId, status }: ErrorBoxProps) {
  const action = errorAction(status);
  const a = messages.errors.actions;
  return (
    <section class="panel flex flex-col gap-3" role="alert" aria-labelledby="error-box-title" data-error-status={String(status)}>
      <h2 class="section-title" id="error-box-title" tabindex={-1} data-focus>
        {message.title}
      </h2>
      <p class="prose-read">{message.body}</p>
      {status === 504 && (
        <p class="text-help">
          <TermLink to="coldStart">{messages.result.links.coldStart}</TermLink>
        </p>
      )}
      {action === "retry" && (
        <p>
          <button class="btn btn--secondary" type="submit" form="evaluate-form" data-retry="">
            {a.retry}
          </button>
        </p>
      )}
      {action === "edit" && (
        <p>
          <a href="#text" data-edit-text="">
            {a.edit}
          </a>
        </p>
      )}
      <p class="text-help">
        {messages.site.requestIdLabel}: <code>{requestId}</code>
      </p>
    </section>
  );
}
