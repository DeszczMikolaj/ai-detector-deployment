import type { Category, EvaluateResponse } from "../../evaluation/contract.ts";
import { formatDecimal, formatProbability, presentScore } from "../../evaluation/presenter.ts";
import { messages } from "../../messages-pl.ts";
import { TermLink } from "../TermLink.tsx";

// Server-rendered SVG scale 0-1 (system-projektowy.md, „Wizualizacje danych”): geometry in
// attributes, colour only through .scale__* classes (CSP without 'unsafe-inline'), role="img"
// with <title> and a data-generated <desc>, and the same data as a table in <details>.
// The zones come from model.thresholds of the response; the marker is ink-1 with a number.

// A narrow viewBox keeps SVG text legible on phones: text scales with the drawing, and
// inline styles are not allowed by the CSP. max-w-112 (448 px) caps the growth on wide screens.
const VIEW_WIDTH = 320;
const PAD = 12;
const PLOT = VIEW_WIDTH - 2 * PAD;
const ZONE_Y = 34;
const ZONE_H = 22;
/** Approximate width of one uppercase xs character, to drop zone labels that would not fit. */
const LABEL_CHAR_PX = 7.5;
/** Tick labels closer than this are skipped (the tick line stays). */
const MIN_LABEL_GAP = 30;

const ZONE_CLASS: Record<Category, string> = {
  human_style: "scale__zone--human",
  ambiguous: "scale__zone--neutral",
  ai_style: "scale__zone--ai",
};

/** Scale bounds as "0" and "1"; thresholds with two decimals. */
const bound = (t: number) => formatDecimal(t, t === 0 || t === 1 ? 0 : 2);

const x = (p: number) => Math.round((PAD + p * PLOT) * 10) / 10;

interface Zone {
  category: Category;
  from: number;
  to: number;
}

export function ProbabilityScale({ response }: { response: EvaluateResponse }) {
  const m = messages.result.scale;
  const { human_max: humanMax, ai_min: aiMin } = response.model.thresholds;
  const score = presentScore(response);
  const zones: Zone[] = [
    { category: "human_style", from: 0, to: humanMax },
    { category: "ambiguous", from: humanMax, to: aiMin },
    { category: "ai_style", from: aiMin, to: 1 },
  ];
  const ticks = [0, humanMax, aiMin, 1];
  let lastLabelX = -Infinity;
  const tickLabels = ticks.map((t) => {
    const at = x(t);
    const show = at - lastLabelX >= MIN_LABEL_GAP;
    if (show) lastLabelX = at;
    return { t, at, show };
  });
  const markerX = x(response.document.ai_probability);
  const anchor = markerX < PAD + 20 ? "start" : markerX > VIEW_WIDTH - PAD - 20 ? "end" : "middle";
  const human = formatDecimal(humanMax, 2);
  const ai = formatDecimal(aiMin, 2);
  const categoryLabel = messages.result.categories[response.document.category].label;

  return (
    <figure class="flex flex-col gap-2">
      <svg
        class="scale max-w-112"
        viewBox={`0 0 ${String(VIEW_WIDTH)} 88`}
        role="img"
        aria-labelledby="scale-title scale-desc"
        data-human-max={String(humanMax)}
        data-ai-min={String(aiMin)}
      >
        <title id="scale-title">{m.title}</title>
        <desc id="scale-desc">{m.desc(human, ai, score.value, score.label, categoryLabel)}</desc>
        {zones.map((zone) => {
          const width = x(zone.to) - x(zone.from);
          const label = m.zones[zone.category].short;
          return (
            <g>
              <rect
                class={ZONE_CLASS[zone.category]}
                x={String(x(zone.from))}
                y={String(ZONE_Y)}
                width={String(Math.max(0, width))}
                height={String(ZONE_H)}
              />
              {width >= label.length * LABEL_CHAR_PX + 8 ? (
                <text
                  class="scale__zone-label"
                  x={String(x(zone.from) + width / 2)}
                  y={String(ZONE_Y + 15)}
                  text-anchor="middle"
                >
                  {label}
                </text>
              ) : null}
            </g>
          );
        })}
        <line class="scale__axis" x1={String(PAD)} x2={String(VIEW_WIDTH - PAD)} y1={String(ZONE_Y + ZONE_H)} y2={String(ZONE_Y + ZONE_H)} />
        {tickLabels.map(({ t, at, show }) => (
          <g>
            <line class="scale__tick" x1={String(at)} x2={String(at)} y1={String(ZONE_Y + ZONE_H)} y2={String(ZONE_Y + ZONE_H + 6)} />
            {show ? (
              <text class="scale__tick-label" x={String(at)} y="80" text-anchor="middle">
                {bound(t)}
              </text>
            ) : null}
          </g>
        ))}
        <rect class="scale__marker" x={String(markerX - 1.5)} y={String(ZONE_Y - 8)} width="3" height={String(ZONE_H + 12)} />
        <text class="scale__value" x={String(markerX)} y="20" text-anchor={anchor}>
          {score.value}
        </text>
      </svg>
      <figcaption class="text-help">
        {m.caption} <TermLink to="scale">{messages.result.links.scale}</TermLink>
      </figcaption>
      <details class="chart__data">
        <summary>{m.dataSummary}</summary>
        <table class="table mt-2">
          <thead>
            <tr>
              <th scope="col">{m.zoneHeader}</th>
              <th scope="col">{m.rangeHeader}</th>
            </tr>
          </thead>
          <tbody>
            {zones.map((zone) => (
              <tr>
                <td>{m.zones[zone.category].long}</td>
                <td>
                  {bound(zone.from)}–{bound(zone.to)}
                </td>
              </tr>
            ))}
            <tr>
              <td>{m.resultRow}</td>
              <td>{formatProbability(response.document.ai_probability)}</td>
            </tr>
          </tbody>
        </table>
      </details>
    </figure>
  );
}
