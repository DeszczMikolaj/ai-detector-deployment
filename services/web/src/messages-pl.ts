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
    newTab: "(otwiera się w nowej karcie)",
  },
  home: {
    title: "Ocena stylu tekstu",
    lead: "Wklej tekst po polsku. Model oceni, czy jego styl jest bardziej podobny do tekstów pisanych przez ludzi, czy generowanych przez AI.",
    textLabel: "Tekst do oceny",
    textHint: "Do 20 000 znaków. Tekst nie jest zapisywany ani logowany.",
    privacyLink: "Jak chronimy tekst",
    // WF-C-15 (S14): the labels name the style only, because the model may rate either text either way.
    examples: {
      label: "Przykładowe teksty",
      hint: "Napisane na potrzeby tej strony. Model może ocenić każdy z nich inaczej, niż się spodziewasz.",
      casual: "Wstaw przykład: styl swobodny",
      formal: "Wstaw przykład: styl formalny",
      confirmReplace: "Zastąpić wpisany tekst przykładem?",
    },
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
    // Links to the terms on /methodology (WF-C-13); they open a new tab, so the result stays.
    links: {
      categories: "Co znaczą kategorie",
      scale: "Jak czytać skalę i progi",
      modelScore: "Prawdopodobieństwo czy wynik modelu",
      features: "Jak czytać wpływ cech",
      ood: "Co znaczy „tekst nietypowy”",
      windows: "Jak oceniane są długie teksty",
      limits: "Ograniczenia oceny",
      nextSteps: "Co zrobić z wynikiem",
      coldStart: "Dlaczego pierwsza ocena trwa dłużej",
    },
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
  info: {
    toc: "Na tej stronie",
  },
  // Static pages (etap IV, tab. 10). Section ids are the anchors the result links to
  // (WF-C-13); they live in src/views/anchors.ts and a test checks that each one exists.
  methodology: {
    title: "Jak działa ocena",
    lead: "Ta strona wyjaśnia pojęcia, które widzisz w wyniku oceny. Wynik zawsze opisuje styl tekstu, nie jego autora.",
    sections: [
      {
        id: "co-ocenia-model",
        title: "Co ocenia model",
        paragraphs: [
          "Model nie czyta tekstu tak jak człowiek. Liczy 38 cech stylu: między innymi długość zdań i słów, bogactwo słownictwa, częstość części mowy, interpunkcję i rytm tekstu.",
          "Na podstawie tych cech klasyfikator (XGBoost) zwraca liczbę od 0 do 1. Im jest wyższa, tym styl tekstu jest bliższy tekstom generowanym przez AI. Model uczono na tekstach po polsku pisanych przez ludzi i generowanych przez modele językowe.",
        ],
      },
      {
        id: "kategorie",
        title: "Kategorie stylu",
        paragraphs: [
          "○ Styl typowy dla tekstów pisanych przez ludzi. ? Styl niejednoznaczny: wynik leży między progami i model nie wskazuje żadnej strony. ● Styl typowy dla tekstów generowanych przez AI.",
          "Kategorię wyznacza usługa oceny na podstawie progów danej wersji modelu. Strona tylko ją pokazuje, symbolem i tekstem, nie samym kolorem.",
        ],
      },
      {
        id: "skala",
        title: "Skala i progi",
        paragraphs: [
          "Wynik leży na skali od 0 do 1. Dwa progi dzielą skalę na trzy strefy: styl ludzki, niejednoznaczny i styl AI. Znacznik na skali pokazuje wynik ocenianego tekstu.",
          "Progi dobiera zespół przy trenowaniu każdej wersji modelu, dlatego mogą się różnić między wersjami. Wartości progów i zasadę ich doboru podaje sekcja „Szczegóły techniczne” wyniku.",
        ],
      },
      {
        id: "wynik-modelu",
        title: "Prawdopodobieństwo czy wynik modelu",
        paragraphs: [
          "Gdy model jest skalibrowany, liczba jest prawdopodobieństwem stylu AI (P(AI)): wśród tekstów z wynikiem 0,8 około 80 % ma styl typowy dla AI.",
          "Gdy model nie jest skalibrowany, strona pisze „wynik modelu”. Taka liczba porządkuje teksty od stylu ludzkiego do stylu AI, ale nie jest prawdopodobieństwem. Wartości bardzo bliskie 0 i 1 strona pokazuje jako „< 0,01” i „> 0,99”.",
        ],
      },
      {
        id: "cechy",
        title: "Cechy, które najmocniej wpłynęły na wynik",
        paragraphs: [
          "Wynik pokazuje pięć cech o największym wkładzie w ocenę tego tekstu. Wkład liczy metoda SHAP: o ile dana cecha przesunęła wynik w stronę stylu AI albo stylu ludzkiego.",
          "Siła wpływu („słabo”, „umiarkowanie”, „silnie”) opisuje wielkość wkładu. Percentyl porównuje wartość cechy z tekstami, na których uczono model: 90. percentyl znaczy, że 90 % tych tekstów miało niższą wartość.",
          "Cecha nie jest „dobra” ani „zła”. Ta sama wartość może przemawiać za AI w jednym tekście i za człowiekiem w innym, bo model łączy cechy ze sobą.",
        ],
      },
      {
        id: "tekst-nietypowy",
        title: "Tekst nietypowy",
        paragraphs: [
          "Model zna typowe zakresy cech z tekstów treningowych (od 1. do 99. percentyla). Gdy kilka cech tekstu wykracza poza te zakresy, usługa oznacza tekst jako nietypowy, a strona wymienia te cechy.",
          "Taki wynik może być mniej pewny: model ocenia tekst inny niż te, na których się uczył, na przykład wiersz, listę, kod albo tekst z wieloma liczbami.",
        ],
      },
      {
        id: "fragmenty",
        title: "Długie teksty",
        paragraphs: [
          // S10 (21.12.2026): first use of "token" on this page.
          "Token to słowo albo znak interpunkcyjny. Długi tekst usługa dzieli na fragmenty po 300 tokenów i ocenia każdy z nich. Wynik całego tekstu to średnia ocen fragmentów, a wartości cech i percentyle są średnimi ważonymi liczbą tokenów.",
        ],
      },
      {
        id: "zimny-start",
        title: "Dlaczego pierwsza ocena trwa dłużej",
        paragraphs: [
          "Po dłuższej przerwie model jest uśpiony, żeby nie generować kosztów. Pierwsza ocena musi go uruchomić i może potrwać do 30 sekund; kolejne trwają zwykle poniżej sekundy, a dłuższe teksty: kilka sekund.",
          "Jeśli odpowiedź nie przyjdzie w 28 sekund, strona przerywa oczekiwanie i proponuje ponowienie. Tekst zostaje w formularzu.",
        ],
      },
      {
        id: "ograniczenia",
        title: "Ograniczenia",
        paragraphs: [
          "Model ocenia tylko teksty po polsku, od około 300 tokenów (ok. 250 słów) do 20 000 znaków.",
          "Wynik opisuje styl, a nie autora. Tekst napisany przez człowieka może mieć styl typowy dla AI i odwrotnie, zwłaszcza gdy jest krótki, szablonowy albo poprawiony narzędziem do redakcji.",
          "Dlatego wyniku nie należy używać jako jedynej podstawy decyzji o czyimś autorstwie.",
          // Research on other detectors, mostly for English: Liang et al. 2023 (non-native
          // writers), Weber-Wulff et al. 2023 (translated texts). Not measured for this model.
          "Badania nad innymi detektorami, głównie dla języka angielskiego, pokazują więcej błędnych ocen tekstów przetłumaczonych i tekstów osób, które dopiero uczą się języka. Dla tego modelu i języka polskiego nie zmierzyliśmy tego ryzyka, więc przy takich tekstach zachowaj szczególną ostrożność.",
        ],
      },
      {
        id: "co-zrobic",
        title: "Co zrobić z wynikiem",
        paragraphs: [
          "Potraktuj wynik jako powód do rozmowy, a nie jako odpowiedź. Zapytaj autora, jak powstał tekst i z jakich narzędzi korzystał.",
          "Poproś o szkice, notatki i historię wersji dokumentu. Pokazują, jak tekst powstawał, a tego ocena stylu nie widzi.",
          "Wynik nie może być jedyną podstawą decyzji, która kogoś dotyczy. Narzędzie nie jest przeznaczone do oceniania prac zaliczeniowych i egzaminów.",
        ],
      },
    ],
    glossary: {
      title: "Słownik cech",
      lead: "Wszystkie cechy stylu, których używa model (schemat cech w wersji 2). Nazwa techniczna jest podana w nawiasie.",
    },
  },
  privacy: {
    title: "Prywatność",
    lead: "Informacja o przetwarzaniu danych osobowych zgodnie z art. 13 RODO. Panel nie zapisuje tekstu, który oceniasz.",
    sections: [
      {
        id: "administrator",
        title: "Administrator danych",
        paragraphs: [
          "Administratorem danych jest zespół projektu TAI-DETEKTOR, studenckiego projektu wdrożeniowego systemu oceny stylu tekstów.",
          "Kontakt z administratorem: 273169@student.pwr.edu.pl.",
          // S9 (21.12.2026): no source for this statement yet; the team fills it in before Z07,
          // scripts/check-placeholders.mjs warns in CI.
          "Inspektor ochrony danych: [DO UZUPEŁNIENIA PRZEZ ZESPÓŁ].",
        ],
      },
      {
        id: "dane",
        title: "Jakie dane przetwarzamy",
        paragraphs: [
          "Tekst, który wklejasz do oceny. Jeśli zawiera dane osobowe, przetwarzamy je tylko na czas oceny.",
          "Adres IP: tylko do limitu 10 ocen na minutę. Nie zapisujemy go w logach.",
          "Dane techniczne zgłoszenia: identyfikator zgłoszenia, czas i kod odpowiedzi, długość tekstu. Usługa oceny zapisuje też skrót tekstu (SHA-256), wartości cech i wynik, bez treści tekstu.",
        ],
      },
      {
        id: "cele",
        title: "Cele i podstawa prawna",
        paragraphs: [
          "Ocena tekstu, o którą prosisz, ochrona usługi przed nadużyciami (limit ocen) oraz monitorowanie jakości modelu na danych technicznych, bez treści tekstu.",
          "Podstawą jest prawnie uzasadniony interes administratora (art. 6 ust. 1 lit. f RODO): udostępnienie usługi, jej bezpieczeństwo i jakość.",
        ],
      },
      {
        id: "odbiorcy",
        title: "Odbiorcy danych",
        paragraphs: [
          "Cloudflare, Inc.: hosting panelu i limit ocen. Cloudflare jako dostawca może przetwarzać adres IP zgodnie ze swoimi zasadami.",
          "Amazon Web Services: usługa oceny w regionie Unii Europejskiej (Sztokholm, eu-north-1).",
          // Transfer mechanisms Cloudflare declares: https://www.cloudflare.com/trust-hub/gdpr/
          "Cloudflare działa w sieci globalnej, także poza Europejskim Obszarem Gospodarczym. Podstawą przekazania danych do Cloudflare w USA jest decyzja Komisji Europejskiej o ramach ochrony danych UE–USA (Data Privacy Framework), a w pozostałych przypadkach standardowe klauzule umowne.",
        ],
      },
      {
        id: "okres",
        title: "Jak długo przechowujemy dane",
        paragraphs: [
          "Tekst: tylko w pamięci, na czas oceny (zwykle poniżej sekundy, dłuższe teksty: kilka sekund, najwyżej 28 sekund). Nie trafia do logów, adresów URL, pamięci podręcznej, ciasteczek ani localStorage.",
          "Adres IP: tylko w liczniku limitu, przez 60 sekund.",
          "Logi panelu (bez tekstu i bez adresu IP): do 7 dni. Logi usługi oceny: 14 dni. Dane techniczne do monitorowania modelu (skrót, cechy, wynik): ok. 4 miesięcy, a w kopiach zapasowych bazy do ok. 4 miesięcy dłużej.",
        ],
      },
      {
        id: "prawa",
        title: "Twoje prawa",
        paragraphs: [
          "Masz prawo dostępu do danych, ich sprostowania, usunięcia i ograniczenia przetwarzania oraz prawo sprzeciwu wobec przetwarzania (art. 15–18 i 21 RODO). Ponieważ nie zapisujemy tekstu ani adresu IP, zwykle nie będziemy mogli wskazać Twoich danych (art. 11 RODO); pomoże identyfikator zgłoszenia.",
          "Masz prawo wnieść skargę do Prezesa Urzędu Ochrony Danych Osobowych (ul. Stawki 2, 00-193 Warszawa).",
        ],
      },
      {
        id: "dobrowolnosc",
        title: "Dobrowolność i decyzje automatyczne",
        paragraphs: [
          "Podanie tekstu jest dobrowolne, ale bez niego ocena nie jest możliwa.",
          "Ocena jest automatyczna, ale nie jest decyzją wywołującą wobec Ciebie skutki prawne (art. 22 RODO) i nie służy profilowaniu osób.",
        ],
      },
      {
        id: "ciasteczka",
        title: "Ciasteczka i skrypty",
        paragraphs: ["Strona nie używa ciasteczek, localStorage ani skryptów firm trzecich."],
      },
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
    // UC-K4: what the user can do next, by status (src/views/error-action.ts).
    actions: {
      retry: "Spróbuj ponownie",
      edit: "Popraw tekst",
    },
  },
} as const satisfies Record<string, unknown>;
