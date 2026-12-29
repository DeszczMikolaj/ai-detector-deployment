# services/web — panel klienta (Cloudflare Worker)

Worker `web` renderuje panel klienta po stronie serwera: Hono 4 i JSX (ADR-0022). Hosting: darmowy plan Cloudflare Workers pod `https://web.plai-detektor.workers.dev`, bez własnej domeny i bez Cloudflare Access (ADR-0027).

Kod używa wyłącznie adresów względnych. Przejście na własną domenę nie wymaga zmian w kodzie, tylko w konfiguracji tras.

## Trasy (etap IV, tab. 10)

| Trasa | Odpowiedź |
| --- | --- |
| `GET /` | formularz oceny |
| `GET /methodology` | „Jak działa ocena”: sekcje z kotwicami pojęć z wyniku i słownik 38 cech (P13) |
| `GET /privacy` | „Prywatność”: informacja z art. 13 RODO (P13) |
| `GET /healthz` | `{"status":"ok"}`; nie woła usługi oceny |
| `POST /analyze` | ocena tekstu (P11): limit ciała 256 KiB → 413, limit 10 ocen / 60 s / IP → 429, pusty tekst → 422, ponad 20 000 punktów kodowych → 413, potem `POST /evaluate` (kontrakt C1). Z htmx (`HX-Request: true`) zwraca fragment wyniku albo `ErrorBox`, bez JS pełną stronę z tekstem w polu; status zgodny z tabelą niżej |
| `GET /assets/*` | CSS z hashem w nazwie, `Cache-Control: public, max-age=31536000, immutable` |
| inne | 404 z `request_id` |

Każda odpowiedź Workera ma:
- nagłówki bezpieczeństwa z `packages/worker-shared/src/security-policy.ts` (wspólne z bramą panelu administratora) (CSP bez `unsafe-inline`, `nosniff`, `Referrer-Policy: no-referrer`, `frame-ancestors 'none'`, …);
- `Cache-Control: no-store`;
- `X-Request-Id`.

Worker zawsze nadaje własny UUIDv7 (decyzja D2, 14.12.2026): wysyła go do `POST /evaluate` i zwraca w `X-Request-Id`. Poprawny UUID od klienta (format kanoniczny RFC 9562, wersja 1–8) trafia tylko do logu jako `client_request_id`.

## Ocena tekstu (P11)

| Sytuacja | Worker |
| --- | --- |
| wynik zgodny z `evaluate-response.v1` | 200, wynik (kategoria, tryb, zastrzeżenie; skala i SHAP w P12) |
| `413 TEXT_TOO_LONG` | 413 |
| `422 TEXT_TOO_SHORT` / `TEXT_NOT_POLISH` | 422 |
| 429 API Gateway (bez problem+json) | 429, `Retry-After: 30` |
| 403 / 400 / 500, inne 5xx, odpowiedź niezgodna z kontraktem | 502 (log `level: error`) |
| brak połączenia | 503 |
| brak odpowiedzi w 28 s | 504 |

Schematy C1/C2 są importowane z `contracts/inference/` (walidator `@cfworker/json-schema`). Niezgodny `request_id` w odpowiedzi usługi: log `request_id_mismatch`, wynik jest pokazywany.

Przeglądarka: htmx 2.0.11 i `progressive.js` (źródło `src/client/`, bundel esbuild) tylko na stronie oceny. Konfiguracja htmx w `<meta name="htmx-config">`: bez wstrzykiwanych stylów i `eval`, `historyCacheSize: 0` (bez kopii tekstu w `localStorage`), fragmenty 4xx/5xx są wstawiane. `progressive.js` szacuje tokeny (przycisk aktywny od 270, maks. 20 000 znaków; wartości z atrybutów `data-*`), po 3 s pokazuje komunikat o zimnym starcie i przenosi fokus na wynik.

Statyczne pliki obsługuje Cloudflare, zanim uruchomi się Worker. Dlatego te same nagłówki trafiają też do `public/_headers`, które generuje `packages/worker-shared/scripts/build-assets.mjs` (`npm run assets`).

## Wynik i wyjaśnienie (P12)

Widok wyniku (`src/views/result/`) składa się z części z tab. 13 etapu IV:

- `VerdictBand`: kategoria z symbolem, wynik i tryb oceny. Przy `calibrated = false` widok pisze „wynik modelu” bez jednostki P(AI) (U-19). Skrajne wartości są pokazywane jako „< 0,01” / „> 0,99”.
- `ProbabilityScale`: SVG renderowane na serwerze, strefy wyznaczone progami z odpowiedzi, znacznik w `ink-1`, `<title>`/`<desc>` z danych i tabela danych w `<details>`.
- `Flags`: „tekst nietypowy” z nazwami cech poza zakresem p1–p99, tylko gdy usługa ustawi `out_of_distribution`.
- `ShapList`: 5 cech w kolejności z usługi (I7), zdania według Confluence FE-08.
- `TechDetails`: zwinięte szczegóły modelu, progów, sum SHAP i czasu oceny.

Kategorię zawsze bierzemy z `document.category`. Worker nie porównuje wyniku z progami; pilnuje tego test w `test/result.test.tsx`. Formatowanie liczb i zdania wyjaśnienia są w `src/evaluation/presenter.ts`, a słownik 38 cech w `src/lib/feature-dictionary.v2.ts`. Test sprawdza, że jego klucze są dokładnie takie jak lista w `contracts/features/feature-schema.v2.json`. Nowy schemat cech wymaga nowego pliku słownika.

Budżet CPU: walidacja i render największej fikstury zajmują ≤ 5 ms (darmowy plan Workers ma limit 10 ms CPU na żądanie). Test w `result.test.tsx` mierzy najszybszą z 5 serii po 40 powtórzeń: zegar workerd ma rozdzielczość 1 ms, a inne procesy mogą tylko wydłużyć pomiar. Formatery `Intl.NumberFormat` są tworzone raz na moduł; `Number#toLocaleString` przy każdej liczbie wydłużał render z 0,6 do 7 ms.

## Błędy i strony informacyjne (P13)

- `ErrorBox` (`src/views/evaluation.tsx`) pokazuje komunikat, identyfikator zgłoszenia i następny krok (UC-K4, `src/views/error-action.ts`):
  - 413 i 422: link „Popraw tekst” do pola tekstu;
  - 429 (limit Workera i bramy API), 502, 503, 504: przycisk „Spróbuj ponownie”. Stoi poza formularzem i wysyła go przez atrybut `form="evaluate-form"`, więc działa bez JS (zwykły POST) i z htmx (to samo `hx-post`);
  - 504: dodatkowo link do wyjaśnienia zimnego startu.
- Wynik linkuje do pojęć na `/methodology` (WF-C-13). Linki otwierają nową kartę, bo wynik nie ma adresu URL i po przejściu na inną stronę by zniknął. Kotwice są w `src/views/anchors.ts`; `test/info.test.tsx` sprawdza, że każda istnieje na stronie i że identyfikatory są unikalne.
- Informacja o inspektorze ochrony danych na `/privacy` ma znacznik `[DO UZUPEŁNIENIA PRZEZ ZESPÓŁ]` (decyzja S9). `npm run check:placeholders` zgłasza go w CI jako `::warning::`, bez blokowania wdrożenia; dane trzeba wpisać w `messages-pl.ts` przed Z07.
- Teksty obu stron są w `messages-pl.ts` (sekcje z `id`), wspólny widok to `InfoPage` (`src/views/info.tsx`).
- Przykładowe teksty (WF-C-15, Could) są na liście cięć i jeszcze ich nie ma.

## Tryb demonstracyjny (P14)

`npm ci && npm run demo` (w Windows PowerShell 5.1: `npm ci; npm run demo`) uruchamia panel na `http://127.0.0.1:8793` z tą samą atrapą `/evaluate` co testy E2E. Brakujący albo nieaktualny CSS systemu projektowego buduje przy tym `scripts/ensure-design-system.mjs`. Wynik zależy od słowa `PRZYPADEK-1` … `PRZYPADEK-5` w tekście; gotowe teksty są w `demo/`, a scenariusz badania w `docs/research/p14-test-interpretacji.md`.

Stopka „Tryb demonstracyjny — wyniki przykładowe” wymaga dwóch rzeczy naraz: zmiennej `DEMO_MODE=true`, którą ustawia tylko ten skrypt, i usługi oceny na pętli zwrotnej (`isDemoMode` w `src/config.ts`). Wdrożony Worker nie spełni drugiego warunku. `test/demo.test.ts` pilnuje też, żeby zmiennej nie było w `wrangler.jsonc` ani w workflow.

## Testy E2E (Z04)

`npm run test:e2e` uruchamia Playwright (tylko Chromium) na `wrangler dev` w trybie lokalnym. `e2e/global-setup.ts` startuje lokalny stos (`e2e/local-stack.ts`):
- atrapę `POST /evaluate` na `127.0.0.1:8792` (`e2e/mock-evaluate.mjs`). Zwraca fikstury z `contracts/inference/fixtures`, a wybiera je po słowach sterujących w tekście: `E2E-FIXTURE:<nazwa>`, `E2E-FAIL-ONCE:<klucz>`, `E2E-DROP`, `E2E-THROTTLE`, `E2E-DELAY:<ms>`, `E2E-HANG`;
- `wrangler dev` na `127.0.0.1:8791` z `--var EVALUATE_URL:http://127.0.0.1:8792/evaluate` i atrapą sekretu `example-…`. Cały wynik wranglera, w tym logi JSON Workera, trafia do `.e2e/worker.log`.

Bez sieci (poza 127.0.0.1) i bez sekretów. `EVALUATE_URL` przez `http:` jest przyjmowany tylko dla hosta pętli zwrotnej (`src/config.ts`). Wdrożony Worker nie ma dostępu do pętli zwrotnej, więc produkcji to nie osłabia.

| Plik | Co sprawdza |
| --- | --- |
| `evaluate.spec.ts` | UC-K1 z htmx i bez JS, fokus na wyniku, brak wyniku w URL, podpowiedź o zimnym starcie po 3 s, obsługa klawiaturą |
| `errors.spec.ts` | UC-K4: 413/422 → „Popraw tekst”; 429 (Worker i brama), 502, 503, 504 → „Spróbuj ponownie” z JS i bez JS; limit 10 ocen / 60 s z `Retry-After`; 504 po 28 s |
| `a11y.spec.ts` | axe-core (WCAG 2.2 AA) 0 naruszeń: strony, 404, wynik dla 5 fikstur (także z otwartymi szczegółami), błąd, strona wyniku bez JS |
| `privacy.spec.ts` | **test znacznika WN-10**: unikalny znacznik nie trafia do URL, nagłówków, ciasteczek, `localStorage`/`sessionStorage`, Cache Storage ani do logów Workera; HTML z `no-store`; nagłówki bezpieczeństwa |

Każdy test dostaje własny `CF-Connecting-IP` (`wrangler dev` go przepuszcza), więc limit ocen nie wpływa na inne testy. Fixture `cspViolations` oblewa każdy test, w którym przeglądarka zgłosi naruszenie CSP.

Lokalnie bez pobierania przeglądarki: `E2E_CHANNEL=chrome npm run test:e2e` (zainstalowany Chrome). W CI job `e2e` w `.github/workflows/web.yml` instaluje Chromium (`npx playwright install --with-deps chromium`). Wdrożenie produkcyjne czeka na zielone `build` i `e2e`.

## Testy wdrożonego Workera (Z02)

```bash
E2E_BASE_URL=https://web.plai-detektor.workers.dev npm run test:remote
```

`e2e-remote/smoke.spec.ts` niczego nie uruchamia i nie potrzebuje sekretów. Sprawdza `/healthz`, strony, nagłówki i CSP, zasoby z fontami, 404, odrzucenie pustego tekstu i brak trybu demonstracyjnego. Dalej zależy od `E2E_REMOTE_EVAL`:
- bez zmiennej usługa oceny nie jest wywoływana;
- `E2E_REMOTE_EVAL=1` wykonuje dokładnie jedną ocenę tekstu kontrolnego (`contracts/inference/smoke-text.txt`) ze znacznikiem WN-10, bez ponowień, i wypisuje znacznik oraz `request_id` do wyszukania w logach.

W CI robi to `.github/workflows/web-smoke.yml`: po każdym udanym przebiegu `web` na `main` i co 6 godzin (monitoring dostępności) bez oceny, a z oceną tylko przy ręcznym uruchomieniu. Procedura integracji: `docs/runbooks/z02-integracja.md`. Rozmiary i czasy: `docs/design/frontend/budzety.md`.

## Prywatność i logi

- Logi to jedna linia JSON na żądanie: `request_id`, metoda, **wzorzec trasy**, kod odpowiedzi i czas. Nigdy URL, query string, treść ciała ani adres IP (ADR-0006).
- Logi zapisuje wyłącznie `logEvent` z `@tai-detektor/worker-shared/log`; ESLint blokuje `console.*` w pozostałych plikach `src/`.
- Brak ciasteczek, `localStorage` i skryptów firm trzecich.

## Komendy (Node ≥ 24)

```bash
# 1. CSS z systemu projektowego (Tailwind standalone CLI, weryfikacja SHA-256)
cd packages/design-system && npm ci && npm run build
# 2. Worker
cd ../../services/web && npm ci
npm run check      # assets → typecheck → lint → testy z pokryciem → budżet
npm run dev        # wrangler dev na http://localhost:8787
npm run demo       # P14: panel z przykładowymi wynikami, bez sieci i sekretów (niżej)
npm run test:remote # Z02: testy wdrożonego Workera, wymaga E2E_BASE_URL (niżej)
npm run test:e2e   # Z04: Playwright + axe-core na wrangler dev z atrapą /evaluate (niżej)
```

| Skrypt | Działanie |
| --- | --- |
| `assets` | kopiuje `dist/web.css` jako `public/assets/web.<sha256>.css`, generuje `public/_headers` i `src/generated/asset-manifest.ts` (oba poza gitem) |
| `test:coverage` | Vitest w prawdziwym workerd (`@cloudflare/vitest-plugin`); pokrycie istanbul, próg 80 % |
| `check:budget` | JS i CSS z `public/assets` ≤ 25 KB gzip każdy (OGR-06) |

Wrangler wysyła anonimową telemetrię. Wyłącz ją lokalnie przez `WRANGLER_SEND_METRICS=false`; w CI jest wyłączona.

## Konfiguracja i sekrety

`wrangler.jsonc` zawiera wyłącznie konfigurację jawną: nazwę `web`, `workers_dev`, `preview_urls`, `observability`, `assets` i wiązanie `EVAL_LIMITER` (10 / 60 s).

| Sekret Workera | Znaczenie |
| --- | --- |
| `ORIGIN_VERIFY_SECRET` | wartość nagłówka `X-Origin-Verify` dla usługi oceny |
| `EVALUATE_URL` | adres HTTPS `POST /evaluate` |

Sekrety ustawia człowiek po pierwszym wdrożeniu (`docs/runbooks/cloudflare.md`, § 7). Bez nich ocena odpowiada kontrolowanym 503. Lokalnie można je podać w `.dev.vars` (plik jest w `.gitignore`), np. `EVALUATE_URL=https://example-api.invalid/evaluate`.

Wdraża wyłącznie CI (`.github/workflows/web.yml`). Ręczne `wrangler deploy` i `wrangler secret` są zabronione (`CLAUDE.md`, ADR-0027).
