# ADR-0027: Hosting paneli na darmowym planie Cloudflare Workers (`workers.dev`); wejście do panelu administratora przez Workers VPC i Cloudflare Tunnel

- **Status:** proponowana
- **Data:** 2026-12-13 (aktualizacja tego samego dnia: brak Zero Trust)
- **Dotyczy:** ADR-0006, ADR-0017, ADR-0022, ADR-0024; projekt prototypu (etap IV): rozdz. 5, podrozdz. 6.6, U-10, U-32; harmonogram (etap V): P01, P07, M06, Z01, Z02; WN-09, WN-16, WN-17
- **Zastępuje częściowo:** ADR-0022, pkt 1 i 2 — tylko hosty (`app.<domena>`, `admin.<domena>`) i wejście „proxy Cloudflare → Caddy”; ADR-0024, pkt 2 — tylko strona błędu przy zatrzymanej instancji, i pkt 5 — wejście (Origin CA, reguły 443 z adresów Cloudflare, Elastic IP). Pozostałe punkty obu ADR obowiązują bez zmian.

## Kontekst
- Zespół zdecydował (13.12.2026), że prototyp działa na **darmowym planie Cloudflare Workers, bez własnej domeny**. Cloudflare nie daje darmowych domen (Registrar sprzedaje po cenie hurtowej, `.com` ok. 11 USD/rok); darmowa jest subdomena konta `*.workers.dev`.
- ADR-0022 i ADR-0024 zakładały hosty w domenie projektu, proxy Cloudflare → Caddy z certyfikatem Origin CA, Elastic IP i stronę błędu Cloudflare przy zatrzymanym EC2. Bez strefy DNS na Cloudflare nie ma ani proxy dla `admin.<domena>`, ani „public hostname” tunelu (wymaga aktywnej strefy), a Custom Error Pages są niedostępne na planie Free.
- Elastic IP kosztuje ok. 3,6 USD/mies. także przy zatrzymanej instancji (budżet WN-16: 100 USD). M. Deszcz zaproponował w review ADR-0024 Cloudflare Tunnel zamiast Elastic IP + Origin CA.
- Workers VPC pozwala Workerowi wołać usługę w sieci prywatnej przez Cloudflare Tunnel bez publikowania hostname'u; usługa jest w becie i do GA bezpłatna.
- Aktywacja Cloudflare Zero Trust (także planu Free) wymaga podania metody płatności. Zespół nie podaje danych karty (13.12.2026), więc **Cloudflare Access nie jest dostępny**. Konto ma subdomenę `plai-detektor.workers.dev`; członkowie (M. Deszcz, R. Rubaszek) mają role przypisane per osoba.

## Decyzja
1. **Hosty:** panel klienta — Worker `web` pod `web.plai-detektor.workers.dev`; panel administratora — Worker `admin` pod `admin.plai-detektor.workers.dev`. Własna domena nie jest wymagana; jej dodanie przed prezentacją to osobna decyzja (Custom Domain Workera, bez zmian w kodzie).
2. **Wejście do admin-api:** Worker `admin` (cienka brama, bez logiki domenowej) przekazuje żądania przez wiązanie **Workers VPC** (`vpc_services`) do **Cloudflare Tunnel**. `cloudflared` działa na EC2 jako usługa Docker Compose albo systemd i utrzymuje tylko połączenia wychodzące. Grupa zabezpieczeń EC2 **nie ma reguł przychodzących**; ruch wychodzący: TCP 443 i UDP 7844. **Bez Elastic IP** — instancja dostaje publiczny IPv4 tylko na czas pracy. Token tunelu w SSM Parameter Store (`SecureString`), nigdy w repo, w Terraformie ani w logach. admin-api nasłuchuje tylko w sieci Compose / na `127.0.0.1`.
3. **Uwierzytelnienie i ochrona panelu administratora (bez Cloudflare Access):** (a) **Spring Security** w admin-api jest jedynym uwierzytelnieniem użytkownika (M08): hasła BCrypt/Argon2, blokada po nieudanych próbach dla pary (login, IP) — U-07, sesja 30 min, CSRF, ciasteczka `Secure; HttpOnly; SameSite=Strict`; (b) **brama** ogranicza `POST /login` wiązaniem Workers Rate Limiting (5 prób / 60 s / IP), ma wyłączone adresy podglądu (`preview_urls: false`) i ustawia nagłówki bezpieczeństwa; (c) **sekret bramy** `X-Gateway-Verify` dodawany przez Workera i weryfikowany przez admin-api (filtr w M08) — żądanie spoza bramy dostaje 403; (d) **Cloudflare Access opcjonalnie później:** jeśli zespół aktywuje Zero Trust, brama weryfikuje JWT z `Cf-Access-Jwt-Assertion` (wydawca, `aud`, podpis) — weryfikacja włącza się dopiero, gdy ustawione są oba sekrety `ACCESS_AUD` i `ACCESS_TEAM_DOMAIN` (sam jeden → 503, błąd konfiguracji). Brama usuwa z żądania przychodzącego `X-Gateway-Verify`, `Cf-Access-Jwt-Assertion` i wszystkie `X-Forwarded-*`, a ustawia `X-Forwarded-For` = `CF-Connecting-IP` (potrzebne do blokady (login, IP), U-07), `X-Forwarded-Host` i `X-Forwarded-Proto`; admin-api ufa im tylko na tej ścieżce (`server.forward-headers-strategy=framework`, sekret bramy).
4. **Zatrzymana instancja (zastępuje stronę błędu Cloudflare z U-32; link działa po dodaniu `admin-start.yml` w M06):** gdy wywołanie przez Workers VPC rzuca wyjątek albo przekracza limit czasu, Worker `admin` zwraca własną stronę 503 („Panel administratora jest wyłączony, żeby oszczędzać budżet”) z linkiem do workflow `admin-start.yml`, `Retry-After: 120` i `Cache-Control: no-store`.
5. **Panel klienta bez zmian merytorycznych względem ADR-0022:** limit 10 ocen / 60 s / IP przez wiązanie Workers Rate Limiting (liczniki per lokalizacja Cloudflare, więc to ochrona przed nadużyciem, a nie twardy limit globalny; globalnym pułapem pozostaje throttling API Gateway), `X-Origin-Verify` do API Gateway, `no-store`, brak tekstu w logach. Adresy podglądu (preview URLs) Workera `web` są publiczne (bez Access): nie zawierają danych ani sekretów w odpowiedziach i podlegają temu samemu limitowi ocen.
6. **CI/CD i konfiguracja:** konfiguracja Workerów w repo (`wrangler.jsonc`); wdrożenie z GitHub Actions (`cloudflare/wrangler-action`, przypięte do SHA) — podgląd dla PR z gałęzi tego repo (nie z forków), produkcja po merge'u do `main` przez Environment `production` z zatwierdzeniem. Tokeny API konta Cloudflare z uprawnieniami tylko do Workers (custom token, bez szablonu z KV/R2), z datą wygaśnięcia: `CLOUDFLARE_API_TOKEN` dla Workera `web` i osobny `CLOUDFLARE_API_TOKEN_ADMIN_GW` (z uprawnieniem do wiązania usług VPC) dla bramy, żeby można je było unieważniać niezależnie; identyfikator konta jako sekret `CLOUDFLARE_ACCOUNT_ID`. Sekrety Workerów przez `wrangler secret put`.
7. **Własność:** Worker `web` i Worker `admin` (brama, strona 503, limit logowania, opcjonalna weryfikacja JWT, CI) — frontend (P. Stangret); `cloudflared` na EC2, grupa zabezpieczeń, tunel, usługa VPC, `admin-start.yml` — M06 (M. Deszcz); filtr `X-Gateway-Verify` w admin-api — M08 (M. Deszcz); konto Cloudflare i członkowie — właściciel konta (P. Stangret). Zasoby Cloudflare poza Workerami (tunel, usługa VPC) zakłada człowiek według runbooka `docs/runbooks/cloudflare.md`; przeniesienie do Terraformu (provider `cloudflare`, osobny stack stosowany tylko przez człowieka, jak ADR-0017) — backlog.

## Uzasadnienie
- **Koszt:** Cloudflare 0 USD; brak Elastic IP (ok. 3,6 USD/mies.) i domeny (ok. 11 USD/rok). Publiczny IPv4 tylko w godzinach pracy instancji (ok. 1,2 USD/mies. przy 8 h dziennie).
- **Bezpieczeństwo:** brak publicznego originu i reguł przychodzących; żądania do admin-api tylko przez bramę (sekret bramy), limit prób logowania na krawędzi, Spring Security z blokadą; odpada utrzymanie certyfikatu Origin CA i listy zakresów IP Cloudflare.
- **Zgodność z ADR-0022:** ścieżka klienta nie zależy od EC2 (WN-09); oba panele są nadal SSR; zmienia się tylko sposób wejścia.
- **Strona „EC2 wyłączone”** działa bez funkcji płatnych planów.

## Konsekwencje / trade-offy
- **Brak Cloudflare Access (SSO/IdP, MFA na krawędzi):** jedyną barierą uwierzytelnienia jest logowanie Spring Security; dlatego obowiązkowe są limit prób na bramie, blokada (login, IP) i silne hasła kont administracyjnych. Ryzyko opisane w sekcji ryzyk etapu VI.
- **Tunel bez Zero Trust:** do sprawdzenia w pierwszym dniu M06, czy tworzenie tunelu w Workers → VPC nie wymaga aktywacji Zero Trust (metody płatności). Jeśli wymaga — plan B.
- **Workers VPC jest w becie** (API może się zmienić, zgłaszane błędy runtime). Test w pierwszym dniu M06; plan B poniżej.
- Adresy `*.workers.dev` są mniej czytelne na prezentacji; brak WAF, DNSSEC i HSTS dla własnej marki (dotyczą tylko stref).
- Limit Workers Free: 100 000 żądań/dzień na konto, 10 ms CPU na żądanie — wystarczy dla prototypu; render wyniku mierzony w CI (budżet ≤ 5 ms CPU dla największej fikstury).
- Panel admina ma dodatkowy przeskok (Worker → tunel). Dla SSR z htmx bez znaczenia; SSE wymaga sprawdzenia przy P10 (polling zostaje podstawową metodą).
- Link w stronie 503 działa tylko dla osób z prawem zapisu w repozytorium (uruchomienie workflow).
- Terraform `envs/dev`: usunięcie Elastic IP i reguły 443; zmiana punktu 5 ADR-0024 w M06.

## Plan B
Jeśli Workers VPC albo tunel nie będą dostępne bez Zero Trust: **domena z GitHub Student Developer Pack** (bezpłatna na rok; zapasowo najtańsza domena w Cloudflare Registrar, ok. 11 USD) → strefa na planie Free (bez metody płatności) → rekord `admin.<domena>` proxowany przez Cloudflare do EC2 (Caddy z certyfikatem Origin CA, ruch 443 tylko z zakresów IP Cloudflare — jak ADR-0024 pkt 5, ale bez Elastic IP: rekord aktualizowany przy starcie instancji) i Worker na route `admin.<domena>/*` z limitem logowania i stroną 503. Decyzja w osobnym ADR. Domenę warto odebrać z pakietu od razu (weryfikacja statusu studenta trwa do kilku dni), a podpiąć dopiero, gdy będzie potrzebna — panele działają na względnych adresach, więc zmiana hosta nie wymaga zmian w kodzie.

## Rozważone alternatywy
| Opcja | Powód odrzucenia |
|---|---|
| Własna domena + proxy Cloudflare → Caddy + Origin CA + Elastic IP (ADR-0024, pkt 5) | Wymaga domeny; Elastic IP płatny także przy zatrzymanej instancji; reguły przychodzące i certyfikat do utrzymania |
| Cloudflare Access przed bramą (Zero Trust Free) | Aktywacja wymaga metody płatności; do ponownej oceny, jeśli zespół ją poda |
| Quick Tunnel (`trycloudflare.com`) | Adres zmienia się przy każdym starcie, limit 200 równoległych żądań, brak SLA — tylko do testów |
| Darmowe subdomeny z delegacją NS (np. `us.kg`, `dpdns.org`) | Historia zawieszeń rejestru; ryzyko dostępności i reputacji na prezentacji |
| Dostęp do admina tylko przez SSM port forwarding | Wymaga AWS CLI i uprawnień IAM u każdego użytkownika panelu (także prowadzącego); brak strony „uruchom EC2” |
| Brama admina w Javie (admin-api bezpośrednio za tunelem z public hostname) | Public hostname wymaga strefy (domeny) |
