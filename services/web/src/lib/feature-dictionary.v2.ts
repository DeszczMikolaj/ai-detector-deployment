// Polish names of the 38 features of feature schema v2, from Confluence FE-08
// ("Słownik cech do wyjaśnień SHAP (schemat cech v2)", status: under review by the ML team).
// The keys must equal contracts/features/feature-schema.v2.json exactly: a CI test fails on
// a missing or extra feature (FE-D10). A new feature schema needs a new dictionary file.

/** Grammatical gender of the label, used to agree the level adjective ("niska zmienność"). */
export type Gender = "m" | "f" | "n";

/** How the raw feature value is shown to the user. */
export type ValueFormat =
  | { kind: "integer" }
  | { kind: "percent"; digits: number }
  | { kind: "number"; digits: number }
  | { kind: "chars"; digits: number };

/** Five level words ordered from the lowest to the highest percentile. */
export type LevelWords = readonly [string, string, string, string, string];

export interface FeatureEntry {
  label: string;
  gender: Gender;
  description: string;
  format: ValueFormat;
  /** Own level words replacing the gendered adjectives (FE-08 column "Własne określenia"). */
  levels?: LevelWords;
}

const integer: ValueFormat = { kind: "integer" };
const percent = (digits: number): ValueFormat => ({ kind: "percent", digits });
const num = (digits: number): ValueFormat => ({ kind: "number", digits });
const chars = (digits: number): ValueFormat => ({ kind: "chars", digits });

export const FEATURE_SCHEMA_VERSION = "2";

export const featureDictionaryV2 = {
  // Shallow stylometry (18)
  Token_Count: {
    label: "długość tekstu w tokenach",
    gender: "f",
    description:
      "Liczba tokenów: słów i znaków interpunkcyjnych. Długość wpływa na wynik, bo teksty ludzkie i AI w danych treningowych miały różne długości.",
    format: integer,
  },
  Char_Length: {
    label: "długość tekstu w znakach",
    gender: "f",
    description:
      "Liczba znaków tekstu. Długość wpływa na wynik, bo teksty ludzkie i AI w danych treningowych miały różne długości.",
    format: integer,
  },
  Comma_Ratio: {
    label: "udział przecinków",
    gender: "m",
    description: "Ile przecinków przypada na token; więcej przecinków zwykle oznacza bardziej złożone zdania.",
    format: percent(1),
  },
  Dot_Ratio: {
    label: "udział kropek",
    gender: "m",
    description: "Ile kropek przypada na token; wyższy udział oznacza krótsze zdania (liczone są też skróty i ułamki).",
    format: percent(1),
  },
  Avg_Sent_Len: {
    label: "średnia długość zdania",
    gender: "f",
    description: "Średnia liczba znaków w zdaniu.",
    format: chars(0),
  },
  Var_Sent_Len: {
    label: "zmienność długości zdań",
    gender: "f",
    description: "Jak bardzo zdania różnią się długością („rytm” tekstu); niska oznacza zdania podobnej długości.",
    format: num(0),
  },
  TTR: {
    label: "różnorodność słownictwa (TTR)",
    gender: "f",
    description: "Udział różnych form wyrazów wśród wszystkich tokenów.",
    format: percent(1),
  },
  HLR: {
    label: "udział słów użytych raz",
    gender: "m",
    description: "Odsetek form, które wystąpiły w tekście tylko raz.",
    format: percent(1),
  },
  Entropy: {
    label: "entropia słownictwa",
    gender: "f",
    description: "Nieprzewidywalność doboru słów; niska oznacza, że słowa częściej się powtarzają.",
    format: num(2),
  },
  Avg_Word_Len: {
    label: "średnia długość słowa",
    gender: "f",
    description: "Średnia liczba znaków w tokenie.",
    format: chars(1),
  },
  Var_Word_Len: {
    label: "zmienność długości słów",
    gender: "f",
    description: "Jak bardzo różnią się długością kolejne słowa.",
    format: num(1),
  },
  Yules_K: {
    label: "powtarzalność słownictwa (K Yule’a)",
    gender: "f",
    description: "Jak często wracają te same słowa; wyższa oznacza więcej powtórzeń.",
    format: num(0),
  },
  MTLD: {
    label: "różnorodność słownictwa (MTLD)",
    gender: "f",
    description: "Ile słów można przeczytać, zanim słownictwo zacznie się powtarzać.",
    format: num(0),
  },
  Noun_Ratio: {
    label: "udział rzeczowników",
    gender: "m",
    description: "Odsetek tokenów będących rzeczownikami.",
    format: percent(1),
  },
  Verb_Ratio: {
    label: "udział czasowników",
    gender: "m",
    description: "Odsetek tokenów będących czasownikami.",
    format: percent(1),
  },
  Adj_Ratio: {
    label: "udział przymiotników",
    gender: "m",
    description: "Odsetek tokenów będących przymiotnikami.",
    format: percent(1),
  },
  Avg_Dep_Depth: {
    label: "średnia głębokość składniowa",
    gender: "f",
    description: "Jak głęboko przeciętne słowo jest zagnieżdżone w budowie zdania.",
    format: num(2),
  },
  Max_Dep_Depth: {
    label: "głębokość najbardziej złożonego zdania",
    gender: "f",
    description: "Największe zagnieżdżenie składniowe w tekście.",
    format: integer,
  },

  // Macroscopic errors: Zipf's and Heaps' laws (6)
  Zipf_MAPE: {
    label: "odchylenie od prawa Zipfa",
    gender: "n",
    description:
      "Średni względny błąd między częstościami słów a idealną krzywą Zipfa (częstość odwrotnie proporcjonalna do pozycji w rankingu).",
    format: percent(1),
  },
  Zipf_Correlation: {
    label: "zgodność z prawem Zipfa",
    gender: "f",
    description: "Jak dobrze prosta w skali logarytmicznej opisuje rozkład częstości słów.",
    format: num(3),
  },
  Zipf_Slope: {
    label: "nachylenie krzywej Zipfa",
    gender: "n",
    description: "Jak szybko spada częstość kolejnych słów w rankingu; dla „kanonicznego” języka około −1.",
    format: num(2),
    // Values are negative: a low percentile means a steeper (more negative) slope.
    levels: ["bardzo strome", "strome", "typowe", "łagodne", "bardzo łagodne"],
  },
  Zipf_Residual_Var: {
    label: "nieregularność rozkładu częstości",
    gender: "f",
    description: "Jak bardzo częstości słów „skaczą” wokół krzywej Zipfa.",
    format: num(3),
  },
  Zipf_KS_Stat: {
    label: "odległość od rozkładu Zipfa",
    gender: "f",
    description: "Największa różnica między skumulowanym rozkładem częstości a dopasowanym.",
    format: num(3),
  },
  Metric_R: {
    label: "przyrost nowego słownictwa",
    gender: "m",
    description:
      "Jaka część słów z drugiej połowy tekstu nie pojawiła się w pierwszej; niski oznacza, że autor wraca do tych samych słów.",
    format: percent(1),
  },

  // Nonlinear dynamics (14), computed on the first 300 tokens of the text or window
  Taylor_b: {
    label: "skupienie słownictwa (prawo Taylora)",
    gender: "n",
    description: "Czy słowa pojawiają się „zrywami” w wybranych częściach tekstu (wysokie), czy równomiernie (niskie).",
    format: num(2),
  },
  RQA_Recurrence_Rate: {
    label: "powtarzalność przypadków gramatycznych",
    gender: "f",
    description:
      "Jak często w tekście powraca ten sam przypadek gramatyczny (lub część mowy, gdy słowo się nie odmienia).",
    format: percent(1),
  },
  RQA_Determinism: {
    label: "regularność wzorców gramatycznych",
    gender: "f",
    description: "Jaka część powtórzeń tworzy całe powtarzające się ciągi przypadków; wysoka oznacza „szablonową” składnię.",
    format: percent(1),
  },
  RQA_Entropy: {
    label: "złożoność wzorców gramatycznych",
    gender: "f",
    description: "Jak różnorodne są długości powtarzających się ciągów gramatycznych.",
    format: num(2),
  },
  RQA_Laminarity: {
    label: "trwałość stanów gramatycznych",
    gender: "f",
    description: "Skłonność do kilku słów z rzędu w tym samym przypadku.",
    format: percent(1),
  },
  CRQA_Recurrence_Rate: {
    label: "wspólna powtarzalność przypadka i długości słowa",
    gender: "f",
    description: "Jak często powtarza się jednocześnie ten sam przypadek i ta sama długość słowa.",
    format: percent(2),
  },
  CRQA_Determinism: {
    label: "wspólna regularność przypadka i długości",
    gender: "f",
    description: "Jak często takie podwójne powtórzenia układają się w ciągi.",
    format: percent(1),
  },
  CRQA_Entropy: {
    label: "wspólna złożoność wzorców przypadka i długości",
    gender: "f",
    description: "Różnorodność długości takich ciągów.",
    format: num(2),
  },
  CRQA_Laminarity: {
    label: "wspólna trwałość przypadka i długości",
    gender: "f",
    description: "Skłonność do serii słów zgodnych przypadkiem i długością.",
    format: percent(1),
  },
  NVG_Avg_Degree: {
    label: "łączność grafu widoczności składni",
    gender: "f",
    description:
      "Sekwencję głębokości składniowych kolejnych słów zamieniamy w graf; wysoka łączność oznacza gładki, mało zróżnicowany profil składni.",
    format: num(2),
  },
  NVG_Clustering: {
    label: "lokalne skupienie grafu składni",
    gender: "n",
    description: "Czy sąsiednie fragmenty profilu składni „widzą się” nawzajem (lokalna regularność).",
    format: num(3),
  },
  NVG_Avg_Path_Length: {
    label: "średnia droga w grafie składni",
    gender: "f",
    description: "Jak daleko są od siebie fragmenty profilu składni; dłuższa oznacza bardziej zróżnicowaną budowę zdań.",
    format: num(2),
  },
  NVG_Graph_Entropy: {
    label: "różnorodność grafu składni",
    gender: "f",
    description: "Jak zróżnicowane są połączenia w grafie.",
    format: num(2),
  },
  MSE_Entropy_Variance: {
    label: "zmienność lokalnej entropii słownictwa",
    gender: "f",
    description: "Czy różnorodność słów zmienia się w kolejnych odcinkach po 20 słów (wysoka), czy jest wszędzie podobna (niska).",
    format: num(3),
  },
} as const satisfies Record<string, FeatureEntry>;

export type FeatureNameV2 = keyof typeof featureDictionaryV2;
