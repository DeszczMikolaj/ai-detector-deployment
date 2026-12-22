import type { EvaluateResponse } from "../../evaluation/contract.ts";
import { presentShap } from "../../evaluation/presenter.ts";
import type { Direction } from "../../evaluation/presenter.ts";
import { messages } from "../../messages-pl.ts";
import { TermLink } from "../TermLink.tsx";

// Five features by |SHAP| (WF-C-06), one sentence each per Confluence FE-08:
// "Niska zmienność długości zdań → przemawia za AI · silnie". The small diverging bar repeats
// the direction and relative size visually; the sentence carries the same information, so
// the bar is decorative for assistive technology (aria-hidden).

const BAR_W = 112;
const CENTER = BAR_W / 2;
const HALF = CENTER - 2;

const BAR_CLASS: Record<Direction, string> = {
  ai: "chart__mark--ai",
  human: "chart__mark--human",
  none: "chart__mark--neutral",
};

export function ShapList({ response }: { response: EvaluateResponse }) {
  const m = messages.result.shap;
  const rows = presentShap(response);
  return (
    <section class="flex flex-col gap-2" aria-labelledby="shap-title">
      <h3 class="font-ui text-base font-semibold" id="shap-title">
        {m.title}
      </h3>
      <p class="text-help">
        {m.lead} <TermLink to="features">{messages.result.links.features}</TermLink>
      </p>
      <ol class="flex flex-col" data-shap-list>
        {rows.map((row) => {
          const width = Math.round(row.share * HALF * 10) / 10;
          const barX = row.direction === "human" ? CENTER - width : CENTER;
          return (
            <li class="flex flex-col gap-1 border-b border-line-1 py-3" data-feature={row.name} data-direction={row.direction}>
              <div class="flex items-baseline justify-between gap-4">
                <p>
                  <strong>{row.phrase}</strong> <span>→ {row.directionText}</span>
                  <span class="text-help"> · {row.strengthText}</span>
                </p>
                <svg class="w-28 shrink-0" viewBox={`0 0 ${String(BAR_W)} 12`} aria-hidden="true" focusable="false">
                  <rect class={BAR_CLASS[row.direction]} x={String(barX)} y="2" width={String(width)} height="8" />
                  <line class="chart__axis" x1={String(CENTER)} x2={String(CENTER)} y1="0" y2="12" />
                </svg>
              </div>
              <p class="text-help">
                {m.valueLabel}: <span class="font-mono">{row.valueText}</span> · {row.percentileText}
              </p>
              {row.description ? <p class="text-help">{row.description}</p> : null}
            </li>
          );
        })}
      </ol>
    </section>
  );
}
