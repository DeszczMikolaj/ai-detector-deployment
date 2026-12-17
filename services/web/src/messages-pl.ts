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
