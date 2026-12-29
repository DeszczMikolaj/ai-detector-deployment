// Anchors of /methodology that the result links to (WF-C-13). The ids are the section ids
// in messages-pl.ts; test/info.test.tsx checks that every one of them exists on the page.
export const ANCHORS = {
  categories: "kategorie",
  scale: "skala",
  modelScore: "wynik-modelu",
  features: "cechy",
  ood: "tekst-nietypowy",
  windows: "fragmenty",
  coldStart: "zimny-start",
  limits: "ograniczenia",
  nextSteps: "co-zrobic",
  glossary: "slownik-cech",
} as const;

export type AnchorKey = keyof typeof ANCHORS;

export const methodologyHref = (key: AnchorKey): string => `/methodology#${ANCHORS[key]}`;

/** Id of one feature in the glossary, e.g. "cecha-Avg_Sent_Len" (schema names are ASCII). */
export const featureAnchor = (name: string): string => `cecha-${name}`;
