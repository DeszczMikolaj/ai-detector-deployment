# System projektowy — `packages/design-system/`

Wspólne tokeny i komponenty CSS dla panelu klienta (Cloudflare Worker `web`) i panelu administratora (SSR w admin-api), zgodnie z ADR-0022. Specyfikacja: `docs/design/frontend/system-projektowy.md` (zadanie P04 z harmonogramu etapu V).

Wynik to dwa pliki CSS z tego samego źródła:

| Plik | Skanowane szablony (`@source`) | Kto kopiuje |
| --- | --- | --- |
| `dist/web.css` | `services/web/src` | P07 (build Workera, `packages/worker-shared/scripts/build-assets.mjs --css web.css`) |
| `dist/admin.css` | `services/admin-api/src/main/jte`, `services/admin-gateway/src` (strony bramy: 429, 503) | P05 (build admin-api), brama admina (`build-assets.mjs --prefix /_gateway/assets`) |

Usługi nie potrzebują Node.js: kopiują katalog `dist/` (CSS + `fonts/`) jako pliki statyczne. Node jest tylko narzędziem deweloperskim tego pakietu i CI.

## Komendy

Wymagania: Node.js ≥ 24 (CI: 26, `.nvmrc`), `bash` (Git Bash na Windows), `curl`.

```bash
cd packages/design-system
npm ci                  # zależności z package-lock.json (npm 11)
npm run lint            # Stylelint: kolory i rozmiary tylko z tokenów
npm run test            # Vitest: kontrast, budżet, CSP, kontrola dist
npm run test:coverage   # to samo z pokryciem (próg 80 % dla scripts/lib)
npm run build           # dist/web.css i dist/admin.css (zminifikowane)
npm run check:budget    # gzip ≤ 25 KB na plik (OGR-06)
npm run check:dist      # brak @import, @apply, zewnętrznych URL i brakujących plików
npm run check           # wszystko powyżej po kolei (jak w CI)
```

Przegląd komponentów: po `npm run build` uruchom `python -m http.server 8000 --directory packages/design-system` (z katalogu głównego repo) i otwórz `http://localhost:8000/preview/`.

## Struktura

```
src/
  theme.css           # @theme: tokeny 1:1 ze specyfikacji (--*: initial)
  fonts.css           # @font-face dla fonts/*.woff2
  base.css            # domyślne style elementów, fokus, prefers-reduced-motion
  web.css, admin.css  # punkty wejścia: tailwindcss source(none) + theme + komponenty + @source
  components/         # @layer components: przyciski, pola, panel, tabela, odznaki, toast,
                      # dialog, postęp, skala 0–1 i wykresy, mapa tekstu, htmx
scripts/
  tailwind.sh         # pobiera Tailwind CLI v4.3.5 do .cache/ i weryfikuje SHA-256
  tailwind.sha256     # sumy z oficjalnego sha256sums.txt wydania
  build.mjs           # build obu plików + kopiowanie fontów do dist/fonts/
  subset-fonts.sh     # podzbiory fontów z oficjalnych wydań (SHA-256), tryb --check
  requirements-fonts.txt  # fonttools + brotli z hashami
  check-budget.mjs    # budżet gzip
  check-dist.mjs      # kontrola wyniku buildu
  lib/                # logika sprawdzeń (testowana): kolory, budżet, CSP, dist
fonts/                # podzbiory WOFF2, OFL.txt, SOURCES.md
test/                 # Vitest
preview/              # statyczna strona przeglądu (bez stylów inline, bez CDN)
```

## Fonty

IBM Plex Sans (400, 600), IBM Plex Mono (400, 500) i Source Serif 4 Text (400, 600) jako podzbiory WOFF2 (latin + latin-ext + symbole interfejsu), razem ok. 162 KB, `font-display: swap`. Źródła, wersje i sumy SHA-256 archiwów oraz wyników: `fonts/SOURCES.md`; licencja: `fonts/OFL.txt`. Panele dodają `<link rel="preload">` tylko dla `fonts/ibm-plex-sans-400.woff2`.

```bash
bash scripts/subset-fonts.sh           # odtworzenie fonts/ z oficjalnych wydań
bash scripts/subset-fonts.sh --check   # przebudowa w .cache/ i porównanie z fonts/ (jak w CI)
```

Skrypt tworzy venv w `.cache/venv-fonts` i instaluje fonttools z `scripts/requirements-fonts.txt` (`pip install --require-hashes`). Wymaga Pythona 3 (`py -3` w Git Bash, `python3` na Linuksie), `curl` i `unzip`. Zmiana wersji fontu: nowy URL w skrypcie, nowa suma archiwum w `SOURCES.md`, uruchomienie skryptu i przepisanie wypisanych sum wyników do `SOURCES.md`.

## Zasady

- **Tokeny tylko w `src/theme.css`.** Zmiana tokenu = najpierw PR do `docs/design/frontend/system-projektowy.md`. Stylelint odrzuca kolory (`#hex`, nazwy, `rgb()`, `oklch()`…) i rozmiary w `px`/`rem` poza `theme.css`; rozmiary przez `--spacing(n)` albo `@apply`.
- **Kontrast:** `test/contrast.test.mjs` liczy kontrast z wartości OKLCH dla par z sekcji „Pary kontrastu (test w P04)” specyfikacji i failuje, gdy którakolwiek spadnie poniżej progu (tekst 4,5:1, grafika i kontrolki 3:1).
- **CSP bez `unsafe-inline`:** komponenty nie wymagają stylów inline; wykresy SVG mają geometrię w atrybutach, kolor w klasach (`.chart__mark--*`, `.scale__*`).
- **Brak progów i logiki kategorii:** mapa tekstu dostaje gotowy przedział (`heat_bin`) z usługi oceny i mapuje go na klasę `.heat--*`.
- **Kolor nigdy jedynym nośnikiem:** odznaki mają symbol (✓ ✗ ⚠ ● ○) i słowo, mapa tekstu — styl podkreślenia, zaznaczony wiersz tabeli — pasek z lewej.
- **Klasy BEM** (`blok__element--modyfikator`), sprawdzane przez Stylelint.

## Wersje

Tailwind CLI v4.3.5 (standalone, MIT). Zmiana wersji: podmień `TAILWIND_VERSION` w `scripts/tailwind.sh` i sumy w `scripts/tailwind.sha256` (z `sha256sums.txt` nowego wydania). Zależności deweloperskie są przypięte dokładnie w `package.json` i `package-lock.json` (wygenerowany npm 11.19.1 — nie regeneruj innym npm).
