import type { Child } from "hono/jsx";
import { featureDictionaryV2 } from "../lib/feature-dictionary.v2.ts";
import { messages } from "../messages-pl.ts";
import { ANCHORS, featureAnchor } from "./anchors.ts";

export interface InfoSection {
  id: string;
  title: string;
  paragraphs: readonly string[];
}

export interface InfoPageProps {
  title: string;
  lead: string;
  sections: readonly InfoSection[];
  /** Extra content after the sections (the feature glossary on /methodology). */
  children?: Child;
  /** Table-of-contents entries for that extra content. */
  extraToc?: readonly { id: string; title: string }[];
}

/**
 * Static information page (/methodology, /privacy): a table of contents and sections with
 * stable ids, so the result and other pages can link straight to a term (WF-C-13).
 */
export function InfoPage({ title, lead, sections, children, extraToc = [] }: InfoPageProps) {
  return (
    <article class="flex flex-col gap-6">
      <h1 class="page-title">{title}</h1>
      <p class="prose-read">{lead}</p>
      <nav aria-labelledby="toc-title">
        <h2 class="section-title" id="toc-title">
          {messages.info.toc}
        </h2>
        <ul class="flex flex-col gap-1">
          {[...sections, ...extraToc].map((s) => (
            <li>
              <a href={`#${s.id}`}>{s.title}</a>
            </li>
          ))}
        </ul>
      </nav>
      {sections.map((s) => (
        <section class="flex flex-col gap-3" id={s.id} aria-labelledby={`${s.id}-title`}>
          <h2 class="section-title" id={`${s.id}-title`}>
            {s.title}
          </h2>
          {s.paragraphs.map((p) => (
            <p class="prose-read">{p}</p>
          ))}
        </section>
      ))}
      {children}
    </article>
  );
}

const capitalize = (s: string) => s.charAt(0).toLocaleUpperCase("pl-PL") + s.slice(1);

/** All 38 features of schema v2 with their Polish names and descriptions (FE-08). */
export function FeatureGlossary() {
  const g = messages.methodology.glossary;
  return (
    <section class="flex flex-col gap-3" id={ANCHORS.glossary} aria-labelledby={`${ANCHORS.glossary}-title`}>
      <h2 class="section-title" id={`${ANCHORS.glossary}-title`}>
        {g.title}
      </h2>
      <p class="prose-read">{g.lead}</p>
      <dl class="flex flex-col gap-3">
        {Object.entries(featureDictionaryV2).map(([name, entry]) => (
          <div id={featureAnchor(name)}>
            <dt class="font-semibold">
              {capitalize(entry.label)} <span class="text-help">({name})</span>
            </dt>
            <dd class="prose-read">{entry.description}</dd>
          </div>
        ))}
      </dl>
    </section>
  );
}

export function MethodologyPage() {
  const m = messages.methodology;
  return (
    <InfoPage title={m.title} lead={m.lead} sections={m.sections} extraToc={[{ id: ANCHORS.glossary, title: m.glossary.title }]}>
      <FeatureGlossary />
    </InfoPage>
  );
}
