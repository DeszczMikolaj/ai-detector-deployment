# `@tai-detektor/worker-shared` — wspólny kod Workerów Cloudflare

Kod używany przez oba Workery: panel klienta (`services/web`) i bramę panelu administratora (`services/admin-gateway`). Pakiet nie zależy od Hono ani od żadnej innej biblioteki w czasie działania. Middleware frameworka zostają w usługach, tutaj jest logika, którą testujemy raz.

| Moduł | Zawartość |
| --- | --- |
| `request-id` | `acceptClientRequestId` (kanoniczny UUID RFC 9562, wersja 1–8), `uuidv7`, `resolveRequestId` |
| `security-policy` | CSP bez `unsafe-inline`, `SECURITY_HEADERS`, `NO_STORE`, `applySecurityHeaders(headers, "overwrite" \| "fill-missing")` |
| `log` | `logEvent` — jedyne miejsce zapisu logów (ADR-0006: bez tekstu klienta, URL i query) |
| `access-log` | `logRequest`, `routeLabel` (wzorzec trasy zamiast URL) |
| `rate-limit` | `withinRateLimit` — klucz `CF-Connecting-IP` dla wiązania Rate Limiting |
| `scripts/build-assets.mjs` | CSS z `packages/design-system/dist` pod nazwą z hashem, `public/_headers`, `src/generated/asset-manifest.ts` (`--css`, `--prefix`) |
| `version` | `appVersion`, nagłówek `X-App-Version`: commit wdrożonej wersji (tag ustawia CI) |
| `scripts/wait-for-version.mjs` | test dymny po wdrożeniu: czeka, aż odpowiada nowa wersja |
| `scripts/check-budget.mjs` | budżet CSS i JS ≤ 25 KB gzip (OGR-06) dla katalogu `public` |

## Jak Workery go dołączają

Zależność `"@tai-detektor/worker-shared": "file:../../packages/worker-shared"`. npm tworzy dowiązanie, wrangler (esbuild) i Vitest kompilują źródła TypeScript bezpośrednio, bez kroku budowania. Importy: `@tai-detektor/worker-shared/<moduł>`.

Dlaczego bez Hono: przy dowiązaniu moduły pakietu rozwiązują się od jego prawdziwej ścieżki. Import `hono` stąd dołączyłby do paczki drugą kopię biblioteki z innymi symbolami wewnętrznymi.

`security-policy.ts` importuje też Node.js (skrypt zasobów, usuwanie typów), więc plik zawiera tylko składnię TypeScript, którą da się usunąć (`erasableSyntaxOnly`).

## Komendy

```bash
cd packages/worker-shared && npm ci && npm run check   # typecheck, lint, testy z pokryciem ≥ 80 %
```

Zmiana pakietu wymaga zielonych testów obu Workerów (workflow `web` i `admin-gateway` reagują na `packages/worker-shared/**`).
