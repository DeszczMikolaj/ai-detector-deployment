# services/web — panel klienta (Cloudflare Worker)

Worker `web` renderuje panel klienta po stronie serwera: Hono 4 i JSX (ADR-0022). Hosting: darmowy plan Cloudflare Workers pod `https://web.plai-detektor.workers.dev`, bez własnej domeny i bez Cloudflare Access (ADR-0027).

Kod używa wyłącznie adresów względnych. Przejście na własną domenę nie wymaga zmian w kodzie, tylko w konfiguracji tras.

## Trasy (etap IV, tab. 10)

| Trasa | Odpowiedź |
| --- | --- |
| `GET /` | formularz oceny |
| `GET /methodology` | „Jak działa ocena” |
| `GET /privacy` | „Prywatność” |
| `GET /healthz` | `{"status":"ok"}`; nie woła usługi oceny |
| `POST /analyze` | limit ciała 256 KiB → 413, limit 10 ocen / 60 s / IP → 429; bez sekretów → 503 z `request_id`. Wywołanie `POST /evaluate` (kontrakt C1) dodaje P11; do tego czasu skonfigurowany Worker odpowiada 501 |
| `GET /assets/*` | CSS z hashem w nazwie, `Cache-Control: public, max-age=31536000, immutable` |
| inne | 404 z `request_id` |

Każda odpowiedź Workera ma:
- nagłówki bezpieczeństwa z `packages/worker-shared/src/security-policy.ts` (wspólne z bramą panelu administratora) (CSP bez `unsafe-inline`, `nosniff`, `Referrer-Policy: no-referrer`, `frame-ancestors 'none'`, …);
- `Cache-Control: no-store`;
- `X-Request-Id`.

Klient może podać własny `X-Request-Id` w formacie kanonicznym RFC 9562 (dowolna wersja 1–8). Inną wartość Worker zastępuje własnym UUIDv7.

Statyczne pliki obsługuje Cloudflare, zanim uruchomi się Worker. Dlatego te same nagłówki trafiają też do `public/_headers`, które generuje `packages/worker-shared/scripts/build-assets.mjs` (`npm run assets`).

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
