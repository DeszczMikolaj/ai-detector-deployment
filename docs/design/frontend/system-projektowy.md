# System projektowy i tokeny

- **Źródło:** Confluence FE-09 (stan na 7.11.2026).
- **Zadanie:** P04 (harmonogram etapu V). Implementacja: `packages/design-system/` (Tailwind CSS 4, konfiguracja w CSS przez `@theme`).

Interfejs ma wyglądać jak dobrze składany artykuł naukowy albo zeszyt laboratoryjny: siatka, cienkie linie, liczby z jednostkami, ryciny z podpisami. Nowoczesność bierze się z precyzji i typografii, nie z ozdobników.

## Zasady

1. **Kolor = dane.** Barwy niosą wyłącznie znaczenie: oś człowiek ↔ AI (niebieski ↔ pomarańczowy) i statusy w panelu admina. Interfejs (przyciski, linki, ramki) jest w odcieniach atramentu i papieru.
2. **Nigdy tylko kolor.** Każda informacja barwna ma drugi nośnik: tekst, symbol (✓ ✗ ? ● ○ ⚠), styl linii, wzór.
3. **Liczba zawsze z kontekstem:** jednostka, zakres albo punkt odniesienia („0,87 P(AI)”, „12. percentyl tekstów treningowych”, „64 / 100”).
4. **Hierarchia z typografii i siatki**, nie z cieni, gradientów ani zaokrągleń.
5. **Ryciny jak w publikacji:** numerowane podpisy („Ryc. 1.”), osie z etykietami, tabela danych jako alternatywa.
6. **Uczciwy ruch:** brak fałszywego postępu, animowanych liczników i efektów „myślenia”. Ruch tylko tam, gdzie coś się naprawdę dzieje.

## Lista anti-slop

| Zakazane | Zamiast tego |
| --- | --- |
| Gradienty, glassmorphism, rozmyte tła, świecące obramowania | Jednolite tło `paper-0`, linie 1 px `line-1` |
| Cienie i „podniesione” karty | Panel = ramka 1 px + mikro-etykieta w nagłówku |
| Fiolet/indygo jako kolor marki, neonowe akcenty | Atrament (`ink-1`) dla interakcji; barwa tylko dla danych |
| Ikony-iskierki (✨), roboty, mózgi, emoji, ilustracje stockowe | Symbole typograficzne i nieliczne ikony SVG 16 px, obrys 1,5 px, z jednego zestawu |
| Zaokrąglenia 12–24 px, „pigułki” wszędzie | Promień 0 dla paneli, 2 px dla pól formularzy |
| Sekcja „hero” z hasłem marketingowym | Tytuł + jedno zdanie, od razu formularz |
| Fałszywe paski postępu i etapy „Analizuję składnię…” | Nieokreślona linia oczekiwania i prawdziwa informacja o zimnym starcie |
| Kołowe wykresy, 3D, wskaźniki-zegary | Oś liniowa 0–1 ze strefami, paski, histogramy |
| Język pewności i oskarżenia: „wykryto AI”, „tekst napisała sztuczna inteligencja”, „oszustwo”, „plagiat”, „100%” | „Styl typowy dla AI”, „styl bardziej podobny do…”, „ocena stylu, nie dowód autorstwa” |
| Antropomorfizacja: „model myśli”, „nasza AI uważa” | „Model ocenia”, „wynik modelu” |
| Teksty-wypełniacze i lorem ipsum w wydaniu | Każdy tekst z katalogu komunikatów, przejrzany |
| Fonty z zewnętrznych CDN, skrypty analityczne | Fonty WOFF2 z własnego hosta; brak analityki stron trzecich |

## Kolory

Wartości w OKLCH (źródło) z odpowiednikiem sRGB. Kontrasty wg WCAG 2.x względem `paper-0`, chyba że podano inaczej.

| Token | OKLCH | sRGB | Użycie | Kontrast |
| --- | --- | --- | --- | --- |
| `paper-0` | 0.985 0.004 85 | #FBFAF7 | Tło strony | — |
| `paper-1` | 0.962 0.006 85 | #F4F2EE | Tło pól, wiersze naprzemienne, pasek boczny | — |
| `paper-2` | 0.935 0.008 85 | #ECE9E4 | Strefa „niejednoznaczny” na skali, zaznaczenie wiersza | — |
| `line-1` | 0.880 0.008 85 | #DAD7D2 | Linie dekoracyjne, podziały tabel | nie dla elementów interaktywnych |
| `line-3` | 0.620 0.010 85 | #89867F | Obramowanie pól formularzy i kontrolek | 3,49:1 (≥ 3:1, WCAG 1.4.11) |
| `ink-3` | 0.520 0.010 85 | #6B6963 | Tekst pomocniczy, podpisy osi | 5,28:1 |
| `ink-2` | 0.400 0.010 85 | #4A4742 | Tekst drugorzędny | 8,82:1 |
| `ink-1` | 0.215 0.010 85 | #1C1914 | Tekst główny, przyciski, linki, obrys fokusu | 16,78:1 |
| `focus` | 0.860 0.170 95 | #F4CE23 | Poświata fokusu (zawsze razem z obrysem `ink-1`) | obrys `ink-1` 16,8:1 |
| `human-mark` | 0.500 0.130 248 | #0B67A9 | Znaczniki i paski „człowiek”, tekst w tej barwie | 5,73:1 |
| `ai-mark` | 0.640 0.150 55 | #CF6F19 | Znaczniki i paski „AI” (tylko grafika) | 3,38:1 (grafika ≥ 3:1) |
| `ai-text` | 0.500 0.130 50 | #9B4805 | Tekst w barwie „AI” | 6,05:1 |
| `human-3` / `human-1` | 0.845 0.060 245 / 0.950 0.020 245 | #ACD1F1 / #E4F0FB | Tło zdań „styl ludzki” / „raczej ludzki”; strefa ludzka skali | `ink-1` na tle: 10,98 / 15,18 |
| `ai-3` / `ai-1` | 0.855 0.078 57 / 0.955 0.024 62 | #F7C39E / #FDEDE0 | Tło zdań „styl AI” / „raczej AI”; strefa AI skali | `ink-1` na tle: 11,07 / 15,31 |
| `ok` | 0.480 0.110 150 | #246E3A | Status: zaliczone, SUCCEEDED (admin) | 5,95:1 |
| `warn` / `warn-text` | 0.760 0.140 80 / 0.480 0.100 75 | #DFA635 / #7E5403 | Ostrzeżenia (tło etykiety / tekst), etykieta środowiska DEV | tekst 6,38:1 |
| `danger` | 0.500 0.170 27 | #B02B27 | Błędy, FAILED, przycisk akcji niebezpiecznej | 6,27:1 |

Skala niebieski ↔ pomarańczowy pozostaje rozróżnialna przy deuteranopii i protanopii. Zielony i czerwony nie występują na osi człowiek ↔ AI.

## Mapa tekstu: przedziały i kodowanie

Przedziały przychodzą z usługi oceny (`heat_bin`, `model.thresholds.heat_edges`); frontend mapuje je tylko na klasy CSS.

| Klasa | Przedział P(AI) zdania | Etykieta legendy | Tło | Podkreślenie (nośnik niezależny od koloru) |
| --- | --- | --- | --- | --- |
| `.heat--h2` | ≤ `human_max` | styl ludzki | `human-3` | kreskowane 3 px `human-mark` |
| `.heat--h1` | (`human_max`, 0,45) | raczej ludzki | `human-1` | kreskowane 1 px |
| `.heat--n` | [0,45; 0,55] | brak przewagi | brak | brak |
| `.heat--a1` | (0,55, `ai_min`) | raczej AI | `ai-1` | ciągłe 1 px `ai-text` |
| `.heat--a2` | ≥ `ai_min` | styl AI | `ai-3` | ciągłe 3 px `ai-text` |

## Pary kontrastu (test w P04)

Pary, które występują w interfejsie. Test liczy kontrast z wartości OKLCH (to samo źródło co `theme.css`); progi: tekst ≥ 4,5:1, grafika, obramowania kontrolek i nośniki informacji ≥ 3:1 (WCAG 1.4.3, 1.4.11). Wartości orientacyjne z sRGB.

| Pierwszy plan | Tło | Rola | Próg | Kontrast |
| --- | --- | --- | --- | --- |
| `ink-1` | `paper-0`, `paper-1`, `paper-2` | tekst główny | 4,5 | 16,8 / 15,7 / 14,5 |
| `ink-2` | `paper-0`, `paper-1` | tekst drugorzędny | 4,5 | 8,9 / 8,3 |
| `ink-3` | `paper-0`, `paper-1` | tekst pomocniczy, podpisy osi, pasek boczny | 4,5 | 5,3 / 4,9 |
| `paper-0` | `ink-1`, `danger` | tekst przycisków | 4,5 | 16,8 / 6,3 |
| `human-mark`, `ai-text`, `ok`, `warn-text`, `danger` | `paper-0` | tekst w barwie | 4,5 | 5,7 / 6,1 / 6,0 / 6,4 / 6,3 |
| `ok`, `danger` | `paper-1` | statusy w tabelach admina | 4,5 | 5,6 / 5,8 |
| `ink-1` | `human-3`, `human-1`, `ai-3`, `ai-1` | tekst na mapie tekstu | 4,5 | 11,0 / 15,2 / 11,1 / 15,3 |
| `ink-1` | `warn` | odznaka środowiska DEV | 4,5 | 8,0 |
| `line-3` | `paper-0`, `paper-1` | obramowanie pól i kontrolek | 3 | 3,5 / 3,3 |
| `human-mark`, `ai-mark` | `paper-0` | znaczniki i paski na osi | 3 | 5,7 / 3,4 |
| `human-mark` | `human-3`, `human-1` | podkreślenie mapy tekstu (strona ludzka) | 3 | 3,7 / 5,2 |
| `ai-text` | `ai-3`, `ai-1` | podkreślenie mapy tekstu (strona AI) | 3 | 4,0 / 5,5 |
| `ink-1` | `focus` | obrys fokusu na poświacie | 3 | 11,4 |

Ustalenia z weryfikacji 1.12.2026:

- `warn-text` na `warn` ma 3,1:1 — za mało dla tekstu; odznaka DEV używa `ink-1` na `warn`.
- `ai-mark` na `ai-3` ma 2,2:1 — podkreślenia `.heat--a1` i `.heat--a2` są w `ai-text`.
- `ai-mark` na `paper-2` ma 2,9:1 — znacznik wyniku na skali prawdopodobieństwa jest rysowany w `ink-1` (z etykietą liczby); barwy `human-mark` i `ai-mark` mają tylko strefy i paski na tle `paper-0`.
- Wyłączony przycisk (`ink-3` na `paper-2`, 4,5:1) nie podlega progom WCAG, ale je spełnia.

## Typografia

| Rola | Krój | Użycie |
| --- | --- | --- |
| Interfejs | IBM Plex Sans (400, 600) | Nawigacja, etykiety, przyciski, tabele |
| Tekst do czytania | Source Serif 4 (400, 600; oś optyczna) | Pole tekstu, mapa tekstu, strona „Jak to działa” |
| Liczby i kod | IBM Plex Mono (400, 500), `font-variant-numeric: tabular-nums` | P(AI), metryki, identyfikatory, kolumny liczbowe |

Wszystkie trzy kroje mają licencję OFL-1.1 i pełne polskie znaki. Fonty serwujemy z własnego hosta jako WOFF2 (podzbiór latin + latin-ext), `font-display: swap`, z `preload` tylko dla Plex Sans 400.

| Token | Rozmiar / interlinia | Użycie |
| --- | --- | --- |
| `text-xs` | 12 / 16 px, wersaliki, odstęp liter 0,06 em | Mikro-etykiety paneli („RYC. 2 · MAPA TEKSTU”) |
| `text-sm` | 14 / 20 px | Tabele admina, tekst pomocniczy |
| `text-base` | 16 / 24 px | Tekst interfejsu |
| `text-read` | 18 / 30 px (1,65), maks. 68 znaków w wierszu | Mapa tekstu, pole tekstu |
| `text-lg` | 23 / 30 px | Nagłówki sekcji |
| `text-xl` | 28 / 34 px | Tytuł strony |
| `text-2xl` | 33 / 40 px | Kategoria werdyktu |
| `text-num-xl` | 40 / 44 px, Plex Mono | Liczba P(AI) |

## Przestrzeń, siatka, kształt, ruch

| Kategoria | Wartości |
| --- | --- |
| Odstępy | Baza 4 px: 4, 8, 12, 16, 24, 32, 48, 64 |
| Siatka | 12 kolumn, odstęp 24 px, maks. 1280 px; pasek boczny admina 232 px |
| Punkty przerwania | 640, 768, 1024, 1280 px |
| Promienie | 0 (panele, przyciski), 2 px (pola formularzy) |
| Linie | 1 px `line-1` (podziały), 1 px `line-3` (kontrolki), 2 px `ink-1` (wyróżnienie, aktywna pozycja) |
| Fokus | Obrys 2 px `ink-1` z odstępem 2 px + poświata 3 px `focus` widoczna na zewnątrz obrysu (`box-shadow: 0 0 0 7px`, bo cień liczy się od krawędzi elementu: 2 px odstępu + 2 px obrysu + 3 px poświaty); tylko `:focus-visible` |
| Ruch | 120 ms, ease-out, tylko przezroczystość przy podmianie fragmentów i linia oczekiwania; `prefers-reduced-motion: reduce` wyłącza wszystko poza zmianą stanu |
| Cele dotykowe | ≥ 44 × 44 px na ekranach dotykowych (WCAG 2.5.5) |

## Wizualizacje danych

- Wyłącznie SVG renderowane na serwerze; każdy wykres ma `role="img"`, `<title>`, `<desc>` generowany z danych i tabelę danych w `<details>`.
- Kolory przez klasy (`.chart__mark--human`, `--ai`, `--neutral`), geometria przez atrybuty (`x`, `width`) — zgodne z CSP bez `unsafe-inline`.
- Osie od zera tam, gdzie porównujemy wielkości; jednostka na osi; maks. 5 podziałek.
- Podpisy rycin: „Ryc. N. Co pokazuje. Jak czytać.” — numeracja w obrębie widoku.

## Pisanie interfejsu

- Polszczyzna rzeczowa, w trybie bezosobowym lub w 2. osobie przy poleceniach („Wklej tekst”).
- Przecinek dziesiętny, spacja niełamliwa jako separator tysięcy („20 000”), „%” po spacji niełamliwej.
- Niepewność nazywamy wprost („wynik mniej pewny”, „bywa błędny”). Wartości skrajne P(AI) jako „< 0,01” i „> 0,99”, nigdy „0,00” ani „1,00”.
- Komunikat błędu = co się stało + co zrobić. Bez kodów technicznych w głównym zdaniu.

## Implementacja: tokeny w Tailwind CSS 4

```css
/* packages/design-system/src/theme.css */
@import "tailwindcss";
@source "../../../services/web/src";
@source "../../../services/admin-api/src/main/jte";

@theme {
  --*: initial;                         /* bez domyślnych tokenów Tailwind: tylko tokeny projektu */
  --color-paper-0: oklch(0.985 0.004 85);
  --color-paper-1: oklch(0.962 0.006 85);
  --color-paper-2: oklch(0.935 0.008 85);
  --color-line-1:  oklch(0.880 0.008 85);
  --color-line-3:  oklch(0.620 0.010 85);
  --color-ink-3:   oklch(0.520 0.010 85);
  --color-ink-2:   oklch(0.400 0.010 85);
  --color-ink-1:   oklch(0.215 0.010 85);
  --color-focus:   oklch(0.860 0.170 95);
  --color-human-mark: oklch(0.500 0.130 248);
  --color-human-3: oklch(0.845 0.060 245);
  --color-human-1: oklch(0.950 0.020 245);
  --color-ai-mark: oklch(0.640 0.150 55);
  --color-ai-text: oklch(0.500 0.130 50);
  --color-ai-3:    oklch(0.855 0.078 57);
  --color-ai-1:    oklch(0.955 0.024 62);
  --color-ok:      oklch(0.480 0.110 150);
  --color-warn:    oklch(0.760 0.140 80);
  --color-warn-text: oklch(0.480 0.100 75);
  --color-danger:  oklch(0.500 0.170 27);

  --font-ui:   "IBM Plex Sans", system-ui, sans-serif;
  --font-text: "Source Serif 4", Georgia, serif;
  --font-mono: "IBM Plex Mono", ui-monospace, monospace;
  --font-weight-normal: 400;            /* --*: initial usuwa też domyślne grubości */
  --font-weight-medium: 500;
  --font-weight-semibold: 600;

  --text-xs: 0.75rem;   --text-xs--line-height: 1rem;
  --text-sm: 0.875rem;  --text-sm--line-height: 1.25rem;
  --text-base: 1rem;    --text-base--line-height: 1.5rem;
  --text-read: 1.125rem; --text-read--line-height: 1.65;
  --text-lg: 1.4375rem; --text-lg--line-height: 1.875rem;
  --text-xl: 1.75rem;   --text-xl--line-height: 2.125rem;
  --text-2xl: 2.0625rem; --text-2xl--line-height: 2.5rem;
  --text-num-xl: 2.5rem; --text-num-xl--line-height: 2.75rem;
  --tracking-label: 0.06em;

  --spacing: 0.25rem;
  --radius-field: 2px;
  --breakpoint-sm: 40rem; --breakpoint-md: 48rem; --breakpoint-lg: 64rem; --breakpoint-xl: 80rem;
}

@layer components {
  .btn { @apply inline-flex items-center gap-2 px-4 py-2 font-ui text-sm font-semibold bg-ink-1 text-paper-0; }
  .btn--secondary { @apply bg-paper-0 text-ink-1 border border-ink-1; }
  .btn--danger { @apply bg-danger text-paper-0; }
  .btn[aria-disabled="true"] { @apply bg-paper-2 text-ink-3 cursor-not-allowed; }
  :focus-visible { outline: 2px solid var(--color-ink-1); outline-offset: 2px; box-shadow: 0 0 0 7px var(--color-focus); }
  .panel { @apply border border-line-1 bg-paper-0 p-6; }
  .panel__label { @apply font-ui text-xs uppercase tracking-label text-ink-3; }
  .heat--h2 { background: var(--color-human-3); text-decoration: underline dashed 3px var(--color-human-mark); }
  .heat--h1 { background: var(--color-human-1); text-decoration: underline dashed 1px var(--color-human-mark); }
  .heat--a1 { background: var(--color-ai-1);    text-decoration: underline solid 1px var(--color-ai-text); }
  .heat--a2 { background: var(--color-ai-3);    text-decoration: underline solid 3px var(--color-ai-text); }
  .htmx-indicator { display: none; }
  .htmx-request .htmx-indicator, .htmx-request.htmx-indicator { display: block; }
}
```

Build: Tailwind standalone CLI (bez Node.js w buildzie admin-api) generuje dwa pliki CSS z tego samego źródła, kopiowane do `services/web/public/assets/` i `services/admin-api/src/main/resources/static/assets/`. Stylelint z regułą zakazującą wartości kolorów i rozmiarów spoza tokenów. Budżety: CSS ≤ 25 KB gzip na panel, JS ≤ 25 KB gzip na panel (OGR-06).
