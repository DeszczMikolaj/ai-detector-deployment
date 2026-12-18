// Message catalogue of the client panel. Every user-facing text lives here and follows
// the anti-slop list (docs/design/frontend/system-projektowy.md): assessment of style,
// never proof of authorship; no certainty language, no anthropomorphism.

export interface ErrorMessage {
  title: string;
  body: string;
}

export const messages = {
  site: {
    name: "Ocena stylu tekstu",
    skipLink: "Przejdź do treści",
    navLabel: "Nawigacja główna",
    nav: {
      home: "Ocena",
      methodology: "Jak działa ocena",
      privacy: "Prywatność",
    },
    footer: "Wynik to ocena stylu tekstu, nie dowód autorstwa.",
    requestIdLabel: "Identyfikator zgłoszenia",
  },
  home: {
    title: "Ocena stylu tekstu",
    lead: "Wklej tekst po polsku. Model oceni, czy jego styl jest bardziej podobny do tekstów pisanych przez ludzi, czy generowanych przez AI.",
    textLabel: "Tekst do oceny",
    textHint: "Do 20 000 znaków. Tekst nie jest zapisywany ani logowany.",
    submit: "Oceń styl tekstu",
    pending: "Trwa ocena tekstu.",
    coldStart: "Model się uruchamia. Pierwsza ocena po przerwie może potrwać do 30 sekund.",
    resultRegion: "Wynik albo komunikat oceny",
    // Templates for progressive.js (placeholders in braces). The numbers come from data-*
    // attributes rendered by the Worker, never from constants in the browser code.
    estimate: {
      empty: "Wklej tekst, aby zobaczyć szacunkową liczbę tokenów.",
      short: "Około {tokens} tokenów. Brakuje około {missing} do {target} (ok. 250 słów), więc ocena nie jest jeszcze możliwa.",
      long: "Tekst ma {chars} znaków, o {over} za dużo. Skróć go do {max} znaków.",
      ready: "Około {tokens} tokenów. Tekst można ocenić.",
    },
  },
  result: {
    title: "Wynik oceny",
    categoryLabel: "Kategoria stylu",
    categories: {
      human_style: { symbol: "○", label: "Styl typowy dla tekstów pisanych przez ludzi" },
      ambiguous: { symbol: "?", label: "Styl niejednoznaczny" },
      ai_style: { symbol: "●", label: "Styl typowy dla tekstów generowanych przez AI" },
    },
    modeLabel: "Sposób oceny",
    modes: {
      whole: "Tekst oceniony w całości.",
      windows: "Długi tekst oceniony we fragmentach; wynik to średnia ocen fragmentów.",
    },
    disclaimer: "To ocena stylu tekstu, nie dowód autorstwa. Nie używaj jej jako jedynej podstawy decyzji.",
    // U-19: without calibration the number is a model score, not a probability.
    score: {
      calibratedLabel: "Prawdopodobieństwo stylu AI",
      calibratedUnit: "P(AI)",
      uncalibratedLabel: "Wynik modelu",
      uncalibratedNote:
        "Model nie jest skalibrowany, więc wynik nie jest prawdopodobieństwem. Wyższa wartość oznacza styl bliższy tekstom generowanym przez AI.",
    },
    scale: {
      title: "Wynik na skali od 0 do 1",
      caption:
        "Ryc. 1. Wynik na skali od 0 do 1 z progami modelu. Znacznik pokazuje wynik tego tekstu, strefy wyznaczają progi kategorii stylu.",
      zones: {
        human_style: { short: "ludzki", long: "Strefa stylu ludzkiego" },
        ambiguous: { short: "niejednoznaczny", long: "Strefa stylu niejednoznacznego" },
        ai_style: { short: "AI", long: "Strefa stylu AI" },
      },
      desc: (human: string, ai: string, value: string, label: string, category: string) =>
        `Skala od 0 do 1. Styl ludzki do ${human}, niejednoznaczny od ${human} do ${ai}, styl AI od ${ai}. ${label}: ${value}, kategoria: ${category}.`,
      dataSummary: "Dane skali w tabeli",
      rangeHeader: "Zakres",
      zoneHeader: "Strefa",
      resultRow: "Wynik tego tekstu",
    },
    shap: {
      title: "Cechy, które najmocniej wpłynęły na wynik",
      lead: "Pięć cech stylu o największym wpływie na ocenę tego tekstu. Percentyl porównuje wartość cechy z tekstami, na których uczono model.",
      // Percentile → level, from Confluence FE-08: ≤ 5, ≤ 25, < 75, < 95, ≥ 95.
      levels: {
        m: ["bardzo niski", "niski", "typowy", "wysoki", "bardzo wysoki"],
        f: ["bardzo niska", "niska", "typowa", "wysoka", "bardzo wysoka"],
        n: ["bardzo niskie", "niskie", "typowe", "wysokie", "bardzo wysokie"],
      },
      direction: {
        ai: "przemawia za AI",
        human: "przemawia za człowiekiem",
        none: "nie przesuwa wyniku",
      },
      strength: { strong: "silnie", moderate: "umiarkowanie", weak: "słabo" },
      valueLabel: "Wartość",
      percentile: (p: number) => `${String(p)}. percentyl tekstów treningowych`,
      unknownFeature: (name: string, level: string) => `Cecha ${name}: poziom ${level}`,
    },
    flags: {
      title: "Tekst nietypowy",
      body: (minFeatures: string) =>
        `Część cech tego tekstu wykracza poza zakres typowy dla tekstów, na których uczono model (od 1. do 99. percentyla). Model zgłasza to, gdy takich cech jest co najmniej ${minFeatures}. Wynik może być mniej pewny.`,
      above: "powyżej typowego zakresu",
      below: "poniżej typowego zakresu",
      inside: "w typowym zakresie",
      range: "typowy zakres",
    },
    // Polish noun forms for numerals: [1, 2-4 (not 12-14), other]; fractions use the genitive singular.
    nouns: {
      token: ["token", "tokeny", "tokenów"],
      char: ["znak", "znaki", "znaków"],
      sentence: ["zdanie", "zdania", "zdań"],
      feature: ["cecha", "cechy", "cech"],
    },
    charFraction: "znaku",
    details: {
      summary: "Szczegóły techniczne",
      modelVersion: "Wersja modelu",
      featureSchema: "Schemat cech",
      spacyModel: "Model językowy spaCy",
      calibration: "Kalibracja",
      calibrationMethods: {
        platt: "metoda Platta",
        isotonic: "regresja izotoniczna",
        none: "brak (wynik modelu nie jest prawdopodobieństwem)",
      },
      thresholds: "Progi kategorii",
      thresholdsValue: (human: string, ai: string) => `styl ludzki do ${human}, styl AI od ${ai}`,
      policy: "Dobór progów",
      oodRule: "Reguła „tekst nietypowy”",
      oodRuleValue: (features: string) => `co najmniej ${features} poza zakresem 1.–99. percentyla`,
      card: (testSet: string) => `Metryki na zbiorze testowym ${testSet}`,
      cardNoSet: "Metryki na zbiorze testowym",
      rocAuc: "ROC AUC",
      fpr: "odsetek fałszywych alarmów przy progu AI",
      tpr: "odsetek wykrytych tekstów AI przy progu AI",
      text: "Tekst",
      textValue: (tokens: string, chars: string, sentences: string) => `${tokens}, ${chars}, ${sentences}`,
      explanation: "Wyjaśnienie",
      explanationValue: (method: string) => `${method}, wkłady w log-szansach`,
      baseValue: "Wartość bazowa",
      restSum: "Suma wkładów pozostałych cech",
      logit: "Margines modelu (logit)",
      processing: "Czas oceny",
      processingValue: (ms: string, cold: boolean) => `${ms} ms${cold ? " (z uruchomieniem modelu)" : ""}`,
      windowsNote:
        "Długi tekst oceniono we fragmentach po 300 tokenów. Wartości cech i percentyle są średnimi fragmentów ważonymi liczbą tokenów.",
    },
  },
  methodology: {
    title: "Jak działa ocena",
    paragraphs: [
      "Model nie czyta tekstu tak jak człowiek. Liczy cechy stylu: długość zdań i słów, bogactwo słownictwa, częstość części mowy, interpunkcję i rytm tekstu.",
      "Na podstawie tych cech klasyfikator (XGBoost) zwraca prawdopodobieństwo, że styl tekstu jest typowy dla tekstów generowanych przez AI. Model uczono na tekstach po polsku pisanych przez ludzi i generowanych przez modele językowe.",
      "Wynik opisuje styl, a nie autora. Tekst napisany przez człowieka może mieć styl typowy dla AI i odwrotnie, zwłaszcza gdy jest krótki, szablonowy albo poprawiony narzędziem do redakcji.",
      "Dlatego wyniku nie należy używać jako jedynej podstawy decyzji o czyimś autorstwie.",
    ],
  },
  privacy: {
    title: "Prywatność",
    paragraphs: [
      "Tekst, który wklejasz, jest wysyłany wyłącznie do usługi oceny i nie jest zapisywany. Nie trafia do logów, adresów URL ani pamięci podręcznej.",
      "Logi zawierają tylko dane techniczne: identyfikator zgłoszenia, czas odpowiedzi, kod odpowiedzi oraz skrót i długość tekstu po stronie usługi oceny.",
      "Strona nie używa ciasteczek, localStorage ani skryptów firm trzecich.",
      "Adres IP jest używany tylko do limitu 10 ocen na minutę i nie jest zapisywany w logach.",
    ],
  },
  errors: {
    notFound: {
      title: "Nie ma takiej strony",
      body: "Sprawdź adres albo wróć na stronę główną.",
    },
    tooLarge: {
      title: "Tekst jest za długi",
      body: "Zgłoszenie przekracza dopuszczalny rozmiar. Skróć tekst do 20 000 znaków i spróbuj ponownie.",
    },
    rateLimited: {
      title: "Za dużo ocen w krótkim czasie",
      body: "Limit to 10 ocen na minutę. Odczekaj minutę i spróbuj ponownie.",
    },
    unavailable: {
      title: "Ocena jest chwilowo niedostępna",
      body: "Usługa oceny nie jest teraz skonfigurowana. Spróbuj ponownie później.",
    },
    empty: {
      title: "Brak tekstu do oceny",
      body: "Pole tekstu jest puste. Wklej tekst po polsku i spróbuj ponownie.",
    },
    textTooLong: (chars: number, max: number): ErrorMessage => ({
      title: "Tekst jest za długi",
      body: `Tekst ma ${String(chars)} znaków, a limit to ${String(max)}. Skróć go i spróbuj ponownie.`,
    }),
    textTooShort: (tokens: number, min: number): ErrorMessage => ({
      title: "Tekst jest za krótki",
      body: `Tekst ma ${String(tokens)} tokenów, a ocena wymaga co najmniej ${String(min)} (ok. 250 słów). Dopisz fragment i spróbuj ponownie.`,
    }),
    notPolish: {
      title: "Tekst nie jest po polsku",
      body: "Model ocenia tylko teksty w języku polskim. Wklej tekst po polsku.",
    },
    throttled: {
      title: "Usługa oceny jest obciążona",
      body: "Za dużo zgłoszeń w tej chwili. Spróbuj ponownie za 30 sekund.",
    },
    badGateway: {
      title: "Nie udało się ocenić tekstu",
      body: "Usługa oceny zwróciła nieoczekiwaną odpowiedź. Spróbuj ponownie. Jeśli problem wróci, podaj identyfikator zgłoszenia.",
    },
    unreachable: {
      title: "Usługa oceny jest chwilowo niedostępna",
      body: "Nie udało się połączyć z usługą oceny. Spróbuj ponownie za chwilę.",
    },
    timeout: {
      title: "Model się uruchamia",
      body: "Pierwsza ocena po przerwie trwa dłużej, bo model się uruchamia. Spróbuj ponownie za chwilę.",
    },
    internal: {
      title: "Wystąpił błąd",
      body: "Coś poszło nie tak po naszej stronie. Spróbuj ponownie za chwilę.",
    },
    backHome: "Wróć na stronę główną",
  },
} as const satisfies Record<string, unknown>;
