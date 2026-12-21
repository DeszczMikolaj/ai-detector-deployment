import type { EvaluateResponse } from "../../evaluation/contract.ts";
import { countOf, formatDecimal, formatSigned, formatValue } from "../../evaluation/presenter.ts";
import { messages } from "../../messages-pl.ts";

/** Collapsed technical details (WF-C-14): model, thresholds, explanation sums, timing. */
export function TechDetails({ response }: { response: EvaluateResponse }) {
  const m = messages.result.details;
  const { model, document, explanation, timing } = response;
  const card = model.card;
  const rows: [string, string][] = [
    [m.modelVersion, model.version],
    [m.featureSchema, model.feature_schema_version],
    [m.spacyModel, model.spacy_model],
    [m.calibration, m.calibrationMethods[model.calibration.method]],
    [m.thresholds, m.thresholdsValue(formatDecimal(model.thresholds.human_max, 2), formatDecimal(model.thresholds.ai_min, 2))],
    [m.policy, model.thresholds.policy],
    [m.oodRule, m.oodRuleValue(countOf(model.ood_min_features, "feature"))],
  ];
  if (card) {
    const title = card.test_set ? m.card(card.test_set) : m.cardNoSet;
    const metrics = [
      card.roc_auc === undefined ? null : `${m.rocAuc} ${formatDecimal(card.roc_auc, 3)}`,
      card.fpr_at_ai_min === undefined ? null : `${m.fpr} ${formatValue(card.fpr_at_ai_min, { kind: "percent", digits: 1 })}`,
      card.tpr_at_ai_min === undefined ? null : `${m.tpr} ${formatValue(card.tpr_at_ai_min, { kind: "percent", digits: 1 })}`,
    ].filter((item): item is string => item !== null);
    if (metrics.length > 0) rows.push([title, metrics.join("; ")]);
  }
  rows.push(
    [m.text, m.textValue(countOf(document.token_count, "token"), countOf(document.char_count, "char"), countOf(document.sentence_count, "sentence"))],
    [m.explanation, m.explanationValue(explanation.method)],
    [m.baseValue, formatSigned(explanation.base_value)],
    [m.restSum, formatSigned(explanation.rest_shap_sum)],
    [m.logit, formatSigned(document.logit)],
    [m.processing, m.processingValue(formatDecimal(Math.round(timing.processing_ms), 0), timing.cold_start)],
  );
  return (
    <details class="border-t border-line-1 pt-3" data-tech-details>
      <summary class="font-ui text-sm text-ink-2 cursor-pointer">{m.summary}</summary>
      <dl class="mt-3 grid grid-cols-1 gap-x-6 gap-y-1 text-sm sm:grid-cols-[max-content_1fr]">
        {rows.map(([term, value]) => (
          <>
            <dt class="text-ink-2">{term}</dt>
            <dd class="mb-1 sm:mb-0">{value}</dd>
          </>
        ))}
      </dl>
      {document.mode === "windows" ? <p class="text-help mt-3">{m.windowsNote}</p> : null}
    </details>
  );
}
