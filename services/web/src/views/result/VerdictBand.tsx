import type { EvaluateResponse } from "../../evaluation/contract.ts";
import { presentScore } from "../../evaluation/presenter.ts";
import { messages } from "../../messages-pl.ts";
import { TermLink } from "../TermLink.tsx";

/**
 * Verdict: category label with its symbol (never colour alone), the score with its unit
 * and the evaluation mode. The category is document.category from the service as is.
 */
export function VerdictBand({ response }: { response: EvaluateResponse }) {
  const m = messages.result;
  const category = m.categories[response.document.category];
  const score = presentScore(response);
  return (
    <div class="flex flex-col gap-2">
      <h2 class="section-title" id="result-title" tabindex={-1} data-focus>
        {m.title}
      </h2>
      <p class="text-lg">
        <span class="sr-only">{m.categoryLabel}: </span>
        <strong data-category={response.document.category}>
          <span aria-hidden="true">{category.symbol} </span>
          {category.label}
        </strong>{" "}
        <span class="text-help">
          <TermLink to="categories">{m.links.categories}</TermLink>
        </span>
      </p>
      <p data-score>
        <span class="text-help">{score.label}: </span>
        <strong class="font-mono">{score.value}</strong>
        {score.unit ? <span class="font-mono"> {score.unit}</span> : null}
      </p>
      {score.note ? (
        <p class="text-help">
          {score.note} <TermLink to="modelScore">{m.links.modelScore}</TermLink>
        </p>
      ) : null}
      <p>
        <span class="text-help">{m.modeLabel}: </span>
        {m.modes[response.document.mode]}
        {response.document.mode === "windows" ? (
          <>
            {" "}
            <TermLink to="windows">{m.links.windows}</TermLink>
          </>
        ) : null}
      </p>
    </div>
  );
}
