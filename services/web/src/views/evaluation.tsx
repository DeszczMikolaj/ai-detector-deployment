import type { EvaluateResponse } from "../evaluation/contract.ts";
import type { ErrorMessage } from "../messages-pl.ts";
import { messages } from "../messages-pl.ts";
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
        {messages.result.disclaimer}
      </p>
      <TechDetails response={response} />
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
