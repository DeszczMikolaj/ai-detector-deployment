import type { EvaluateResponse } from "../../evaluation/contract.ts";
import { countOf, presentOod } from "../../evaluation/presenter.ts";
import { messages } from "../../messages-pl.ts";
import { TermLink } from "../TermLink.tsx";

/**
 * "Tekst nietypowy" (WF-C-09): shown when the service sets document.out_of_distribution.
 * The rule (m features outside p1-p99, length features excluded in windows mode) is the
 * service's; the Worker only names the features it reported.
 */
export function Flags({ response }: { response: EvaluateResponse }) {
  if (!response.document.out_of_distribution) return null;
  const m = messages.result.flags;
  const rows = presentOod(response);
  return (
    <section class="flex flex-col gap-2 border-l-2 border-warn bg-paper-1 p-4" role="note" aria-labelledby="flags-title" data-flags>
      <h3 class="font-ui text-base font-semibold" id="flags-title">
        <span aria-hidden="true">⚠ </span>
        {m.title}
      </h3>
      <p class="prose-read">{m.body(countOf(response.model.ood_min_features, "feature"))}</p>
      {rows.length > 0 ? (
        <ul class="flex flex-col gap-1">
          {rows.map((row) => (
            <li data-feature={row.name}>
              <strong>{row.label}</strong>: <span class="font-mono">{row.valueText}</span>, {row.sideText} (
              {m.range} <span class="font-mono">{row.rangeText}</span>)
            </li>
          ))}
        </ul>
      ) : null}
      <p class="text-help">
        <TermLink to="ood">{messages.result.links.ood}</TermLink>
      </p>
    </section>
  );
}
