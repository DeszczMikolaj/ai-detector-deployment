# Worker `admin` — brama panelu administratora (ADR-0027)

Cienka brama przed admin-api, bez logiki domenowej. Adres: `admin.plai-detektor.workers.dev`. Kod: TypeScript, Hono 4, wspólny kod w `packages/worker-shared`.

## Co robi

| Krok | Zachowanie |
| --- | --- |
| Identyfikator żądania | kanoniczny UUID klienta albo własny UUIDv7; `X-Request-Id` w odpowiedzi i w żądaniu do admin-api |
| Limit logowania | `POST /login` i warianty zapisu tej ścieżki (wielkość liter, dodatkowe ukośniki, `;…`, kodowanie `%`): 5 prób / 60 s / IP (`LOGIN_LIMITER`, klucz `CF-Connecting-IP`) → 429, `Retry-After: 60` |
| Konfiguracja | brak `GATEWAY_VERIFY_SECRET` albo połowa ustawień Access → 503 i log `config_error` (powód, nigdy wartość) |
| Cloudflare Access (opcjonalnie) | gdy ustawione są **oba** `ACCESS_AUD` i `ACCESS_TEAM_DOMAIN`: JWT `Cf-Access-Jwt-Assertion` (RS256, `iss`, `aud`, `exp`, JWKS z cache) → inaczej 403 |
| Proxy | wiązanie Workers VPC `ADMIN_API`; metoda, ścieżka, query, ciało i ciasteczka bez zmian; `redirect: "manual"`; strumieniowanie odpowiedzi |
| Limit czasu | 10 s **do nagłówków odpowiedzi** (GET, HEAD, OPTIONS), 110 s dla żądań zmieniających dane, np. importu próbek; ciało płynie bez limitu (eksport CSV, SSE) |
| Instancja zatrzymana | wyjątek albo limit czasu → 503 „Panel administratora jest wyłączony, żeby oszczędzać budżet”, link `START_URL`, `Retry-After: 120` |
| Nagłówki | własne strony (403, 429, 500, 503): pełny zestaw z `security-policy` i `no-store`; odpowiedzi admin-api: nagłówki Spring Security zostają, brama dodaje tylko brakujące |
| Zdrowie | `GET /_gateway/healthz` → `{"status":"ok"}` bez wołania admin-api; nagłówek `X-App-Version`: commit wdrożonej wersji |

Zasoby statyczne bramy (`admin.css` z hashem) są pod `/_gateway/assets/`, żeby nie przesłaniały ścieżek admin-api.

## Kontrakt nagłówków brama → admin-api (dla M08)

| Nagłówek | Wartość | Uwagi |
| --- | --- | --- |
| `X-Gateway-Verify` | sekret `GATEWAY_VERIFY_SECRET` | admin-api porównuje w stałym czasie (`MessageDigest.isEqual`); brak albo zła wartość → 403; na czas rotacji przyjmuje dwie wartości; nigdy w logach |
| `X-Forwarded-For` | `CF-Connecting-IP` klienta | wartość od klienta jest zawsze usuwana; podstawa blokady (login, IP) z U-07 |
| `X-Forwarded-Host` | host żądania (`admin.plai-detektor.workers.dev`) | `server.forward-headers-strategy=framework` |
| `X-Forwarded-Proto` | `https` | jw. |
| `X-Request-Id` | UUID | do korelacji logów |

Brama usuwa z żądania klienta: `X-Gateway-Verify`, `Cf-Access-Jwt-Assertion`, `Forwarded`, `X-Forwarded-*`, `X-Real-IP`.

## Sekrety i zmienne

- `GATEWAY_VERIFY_SECRET` — wymagany; ustawia człowiek (runbook `docs/runbooks/cloudflare.md`), nigdy w repo.
- `ACCESS_AUD`, `ACCESS_TEAM_DOMAIN` — opcjonalne, oba albo żaden (dziś żaden: brak Zero Trust).
- `START_URL` — zmienna w `wrangler.jsonc`, link do workflow `admin-start.yml` (M06).
- `vpc_services[0].service_id` — usługa Workers VPC `admin-api` (tunel `tai-admin-ec2` → `api`, tylko HTTP 8080; M06, #46). Brama wywołuje ją zawsze adresem `http://` (schemat wybiera port i TLS na odcinku tunel → admin-api); `X-Forwarded-Proto` zostaje `https`.

## Komendy

```bash
cd packages/design-system && npm ci && npm run build      # dist/admin.css
cd services/admin-gateway && npm ci && npm run check       # zasoby, typecheck, lint, testy w workerd (≥ 80 %), budżet
```

Testy nie łączą się z kontem Cloudflare (`remoteBindings: false`); wiązanie VPC zastępuje atrapa. `wrangler dev` wymaga prawdziwego `service_id` (wiązanie VPC jest zawsze zdalne), więc przed M06 bramę sprawdzają tylko testy. Nigdy `wrangler deploy` ani `wrangler secret` ręcznie — wdraża CI.
