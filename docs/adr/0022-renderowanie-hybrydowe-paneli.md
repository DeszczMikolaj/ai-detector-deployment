# ADR-0022: Renderowanie hybrydowe — panel klienta w Cloudflare Workers, panel administratora jako SSR w admin-api

- **Status:** przyjęta
- **Data:** 2026-11-24
- **Dotyczy:** ADR-0004, ADR-0005, ADR-0006, ADR-0011, ADR-0013; diagram kontenerów (`docs/architecture/README.md`); projekt prototypu (etap IV): rozdz. 5, tab. 9, U-10, U-11, U-32; OGR-02, OGR-06, WN-09, WN-17
- **Źródło:** FE-02, Confluence (TAI-DETEKTOR → Frontend)

## Kontekst
- Diagram kontenerów umieszczał frontend w Cloudflare Pages, ale nie określał, kto renderuje HTML. Etap II zakładał UI w FastAPI + Jinja2, a ADR-0011 ograniczył Pythona do części ML.
- Specyfikacja wymaga renderowania po stronie serwera z progresywnym ulepszaniem, htmx i JavaScriptu ≤ 25 KB gzip na panel (OGR-06).
- Ścieżka klienta ma działać przy niedostępnym EC2 (WN-09). Panel administratora potrzebuje sesji i CSRF ze Spring Security.
- Backlog zawierał punkt „limit zapytań per IP dla anonimowego endpointu oceny: Cloudflare vs AWS WAF”.

## Decyzja
1. **Panel klienta** to Cloudflare Worker `web` (TypeScript strict, Hono 4, JSX renderowany wyłącznie na serwerze) ze static assets, host `app.<domena>`. Worker renderuje strony i fragmenty htmx na podstawie odpowiedzi JSON z `POST /evaluate` (API Gateway → Lambda, alias `champion`). **Przeglądarka nie łączy się z API Gateway.**
2. **Panel administratora** to SSR w admin-api (Spring Boot, szablony JTE, htmx-spring-boot), host `admin.<domena>` za proxy Cloudflare → Caddy. Ta sama sesja i CSRF Spring Security, bez CORS. Warstwa UI zależy tylko od portów aplikacyjnych (rekordy widoków), nie od encji JPA ani klientów AWS.
3. **Wspólny system projektowy** `packages/design-system/` (tokeny, komponenty CSS, Tailwind CSS 4 przez standalone CLI — bez Node.js w buildzie Javy). Oba panele kompilują CSS z tego samego źródła.
4. **htmx 2.0.x** z własnego hosta, przypięta wersja, utwardzona konfiguracja (`selfRequestsOnly`, jawne `hx-target` / `hx-swap`). Migracja do htmx 4 osobną decyzją.
5. **Bez frameworków SPA i bundlerów w przeglądarce.** Własny JS ograniczony do szacunku tokenów, okien dialogowych i nagłówka CSRF.
6. **Ochrona usługi oceny:** Worker dodaje nagłówek `X-Origin-Verify` (sekret Workera; po stronie Lambdy w SSM), Lambda go weryfikuje (403); CORS w API Gateway wyłączony; limit **10 ocen / 60 s / IP** w Workerze (Workers Rate Limiting, U-10); throttling bramy (5 żądań/s, burst 10) jako globalny pułap. Zamyka punkt backlogu „Cloudflare vs AWS WAF” na korzyść Cloudflare.
7. **Brak utrwalania tekstu klienta:** brak URL wyniku, `Cache-Control: no-store`, brak ciasteczek i `localStorage` na ścieżce klienta, tekst nie trafia do logów Workera (ADR-0006, RB-1, WN-10, WN-15).

## Uzasadnienie
- **Izolacja awarii:** ocena tekstu działa przy zatrzymanym EC2 (ADR-0024); panel administratora i tak potrzebuje admin-api.
- **Bezpieczeństwo:** jedno źródło pochodzenia na panel, więc ścisłe CSP (`connect-src 'self'`); adres API Gateway ukryty; sesja administratora nie opuszcza admin-api.
- **Zgodność z ADR-0011:** brak nowego serwisu w Pythonie poza ML.
- **Koszt:** plan Workers Free wystarcza (100 000 żądań dziennie, 10 ms CPU na wywołanie bez czasu oczekiwania na sieć); static assets bez opłat.
- **UX i dostępność:** pełne SSR z progresywnym ulepszaniem; formularz oceny działa bez JavaScriptu.

## Konsekwencje / trade-offy
- **Trzeci język w monorepo** (TypeScript) — tylko w `services/web/`, osobny job CI.
- **Dwie technologie szablonów** (JSX i JTE); wygląd w klasach CSS systemu projektowego, znaczniki cienkie i strukturalnie identyczne.
- **Wydania panelu administratora sprzężone z admin-api**; katalogi `src/main/jte/` i `src/main/resources/static/assets/` mają właściciela frontendu (CODEOWNERS).
- **Limit 10 ms CPU** na wywołanie Workera — benchmark renderu w CI; plan Paid jako rezerwa.
- Lambda musi weryfikować `X-Origin-Verify`; sekret w SSM i w sekretach Workera; rotacja z okresem akceptowania dwóch wartości.
- Potrzebne konto Cloudflare z domeną projektu i token API z uprawnieniami tylko do Workers projektu (sekrety GitHub Actions).
- Diagram kontenerów zaktualizowany w tym samym PR (U-11).

## Rozważone alternatywy
| Opcja | Powód odrzucenia |
|---|---|
| SPA (React, Vue) | Wykluczone przez OGR-06 |
| Oba panele jako SSR w admin-api | Ocena tekstu zależna od EC2 (WN-09) |
| Statyczne strony + fetch do API z przeglądarki | Logika wyniku w przeglądarce, CORS, brak limitu per IP przed bramą, sekret niemożliwy do ukrycia |
| FastAPI + Jinja2 na EC2 (etap II) | Łamie ADR-0011; EC2 na ścieżce klienta |
| Oba panele w Workerze, admin-api jako JSON API | Proxy sesji i CSRF przez Worker, dodatkowy przeskok przy każdym kliknięciu administratora |
| Lambda zwraca HTML | Każda zmiana tekstu UI wymaga nowego obrazu (ok. 1,3 GB) i zimnego startu |
| Thymeleaf zamiast JTE | Wykonalne; JTE wybrane za kompilacyjne sprawdzanie typów parametrów. Wariant zapasowy |
| Cloudflare Pages Functions | Ten sam kod; Cloudflare kieruje nowe projekty na Workers ze static assets |
