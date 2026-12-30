# Runbook: Cloudflare (plan Free, `workers.dev`) — konfiguracja konta, CI i dostępu

- **Decyzja:** ADR-0027 (hosting na darmowym planie Workers, bez własnej domeny; admin przez Workera-bramę + Workers VPC + Cloudflare Tunnel; bez Cloudflare Access, bo Zero Trust wymaga metody płatności).
- **Stan 13.12.2026:** konto założone, subdomena `plai-detektor.workers.dev`, członkowie zaproszeni z rolami per osoba, `CLOUDFLARE_ACCOUNT_ID` i `CLOUDFLARE_API_TOKEN` ustawione jako sekrety repozytorium. Zero Trust nieaktywny.
- **Właściciel konta:** P. Stangret. **Współpraca:** M. Deszcz (tunel, EC2, sekrety po stronie AWS).
- **Koszt:** 0 USD. Niczego nie kupujemy i nie włączamy planów płatnych bez decyzji zespołu.
- Nazwy pozycji w panelu Cloudflare zmieniają się co kilka miesięcy. Jeśli czegoś nie widać pod podaną ścieżką, użyj wyszukiwarki panelu (Ctrl+K) z nazwą funkcji.

## 0. Zasady

**Powłoka:** polecenia `aws …` z `--value file:///dev/stdin` zakładają bash — AWS CloudShell (zalecane, bez lokalnych poświadczeń) albo Git Bash/WSL. W PowerShellu nie działają w tej postaci. Parametry SSM trzymamy w przestrzeni projektu `/ai-text-detector/…` (rola instancji ma dostęp do `parameter/ai-text-detector/admin/*`).

1. **Sekrety nigdy w czacie, issue, PR, README ani w repo.** Tokeny wklejamy tylko w: formularz Cloudflare, prompt `gh secret set` (bez wartości w linii poleceń), pole sekretu Workera w panelu Cloudflare (§ 7), AWS SSM Parameter Store (`SecureString`).
2. Każdy token ma: właściciela, minimalny zakres, datę wygaśnięcia i wpis w tabeli „Rejestr sekretów” na końcu tego pliku (sama nazwa i przeznaczenie).
3. Jedno konto zespołu. Rola Super Administrator tylko dla właściciela i jednej osoby zapasowej.
4. Konfiguracja Workerów żyje w `wrangler.jsonc` w repo. Zmiana w panelu bez zmiany w pliku zostanie nadpisana przy następnym wdrożeniu.

## 1. Konto i 2FA (właściciel) — zrobione, z wyjątkiem 2FA do sprawdzenia

1. Wejdź na `https://dash.cloudflare.com/sign-up`, załóż konto na trwały adres e-mail i potwierdź e-mail (bez potwierdzenia nie zaprosisz członków).
2. Prawy górny róg → ikona profilu → **My Profile** → **Authentication** → **Two-Factor Authentication**:
   - dodaj **klucz bezpieczeństwa / passkey** (metoda główna),
   - dodaj **aplikację TOTP** (metoda zapasowa),
   - zapisz **kody odzyskiwania** w menedżerze haseł (nie w repo, nie w chmurze notatek).
3. Nie dodawaj metody płatności (decyzja zespołu z 13.12.2026).

## 2. Subdomena `workers.dev` i identyfikator konta

1. Lewe menu → **Compute (Workers)** albo **Workers & Pages**.
2. Subdomena konta: **`plai-detektor`** (ustawiona). Adresy: `web.plai-detektor.workers.dev` i `admin.plai-detektor.workers.dev`.
   - Zmiana później: Workers & Pages → panel po prawej **Subdomain** → **Change** (zmienia adresy wszystkich Workerów — nie zmieniaj po starcie projektu).
3. **Account ID:** Workers & Pages → prawy panel **Account details** → **Account ID** → kopiuj. To identyfikator, nie sekret, ale trzymamy go jako sekret CI razem z tokenem.

## 3. Zaproszenie członków (właściciel)

1. **Manage Account** → **Members** → **Invite members**.
2. E-mail: Mikołaj (i Robert, jeśli ma oglądać logi).
3. **Permission policies** (najmniejsze uprawnienia; nazwy ról mogą się nieco różnić):
   - **Mikołaj:** zakres konto → **Workers Platform Admin** (Workers) oraz rola do tuneli i usług VPC (**Connectivity Directory Admin** albo, jeśli jej nie ma, **Cloudflare Zero Trust** / **Cloudflare One** z uprawnieniem do tuneli);
   - **Robert (opcjonalnie):** zakres konto → rola tylko do odczytu (np. **Workers Platform (Read-only)** / **Analytics**).
4. **Invite**. Po przyjęciu zaproszenia poproś o włączenie 2FA (krok 1.2).
5. Nikt nie dostaje Super Administrator poza właścicielem i jedną osobą zapasową (bus factor) — zespół wybiera tę osobę.

## 4. Token API dla GitHub Actions (właściciel)

1. **Manage Account** → **Account API Tokens** → **Create Token** → **Create Custom Token** (token konta nie znika, gdy członek odchodzi). Nie używaj szablonów z szerokim odczytem („Read all resources”, „Edit Cloudflare Workers”).
2. Ustaw **dokładnie**:
   - **Token name:** `gha-workers-deploy`
   - **Permissions:** Account → **Workers Scripts** → **Edit**; Account → **Account Settings** → **Read**. Nic więcej — w szczególności bez odczytu Billing, API Tokens, Access, DNS, R2.
   - **Account Resources:** Include → *tylko konto projektu*
   - **Client IP Address Filtering:** puste (runnery GitHub mają zmienne adresy)
   - **TTL:** do **2027-03-31** (po prezentacji), nie rok.
3. **Create Token** → skopiuj token **raz** i od razu wklej do GitHuba (krok 6), potem wyczyść schowek.
4. Panel pokazuje też *S3-compatible credentials* (Access Key ID, Secret Access Key) wyliczone z tokenu. Nie zapisuj ich nigdzie — nie są potrzebne; tracą ważność razem z tokenem.
5. **Jeśli token powstał z szerszymi uprawnieniami:** **Account API Tokens** → token → **Roll** (nowa wartość) albo **Delete** → utwórz nowy według pkt 2 → zaktualizuj sekret w GitHubie. Uprawnienia odczytu „całego konta” to zbędne ryzyko przy wycieku tokenu z CI.
6. Uprawnienie do wiązania usług VPC (dla Workera `admin`) dodamy **osobnym tokenem** przy wdrożeniu bramy (krok 9).

## 5. Zero Trust i Access — nieużywane (opcjonalnie w przyszłości)

Aktywacja Zero Trust, także planu Free (0 USD, do 50 użytkowników), wymaga podania metody płatności. Zespół jej nie podaje, więc Cloudflare Access nie chroni Workerów (ADR-0027 pkt 3). Ochrona panelu administratora: Spring Security (M08) + limit prób logowania na bramie + sekret bramy `X-Gateway-Verify`.

Jeśli zespół później zmieni decyzję: **Zero Trust** → nazwa zespołu → plan Free → **Settings → Authentication → One-time PIN** → **Access → Policies → Add a policy** (`zespol-tai-detektor`, Allow, e-maile zespołu i prowadzącego) → Worker `admin` → **Settings → Domains & Routes → Enable Cloudflare Access** → AUD aplikacji jako sekret `ACCESS_AUD` Workera `admin` (brama sama włączy weryfikację JWT).

**Uwaga:** role członków konta (**Manage Account → Members**) określają, kto może zarządzać Cloudflare. Nie chronią paneli przed użytkownikami internetu — to robią logowanie admin-api i brama.

## 6. GitHub: sekrety i środowiska

**Stan:** `CLOUDFLARE_API_TOKEN` i `CLOUDFLARE_ACCOUNT_ID` są sekretami repozytorium (Settings → Secrets and variables → Actions). Workflowy wdrożeniowe ich używają.

**Zalecane (SOTA, 5 minut, wymaga roli admin w repo):**
1. **Settings → Environments → New environment** → `production` → **Required reviewers:** Piotr i Mikołaj → **Deployment branches and tags:** *Selected branches* → `main` → **Save protection rules**.
2. **New environment** → `preview` (bez zatwierdzania).
3. W obu środowiskach **Add environment secret**: `CLOUDFLARE_API_TOKEN` i `CLOUDFLARE_ACCOUNT_ID` (te same wartości), potem usuń sekrety repozytorium o tych nazwach. Dzięki temu token produkcyjny dostaje tylko job z `main` po zatwierdzeniu.

Z terminala (wartość wpisujesz w prompt, nie w poleceniu):
```bash
gh secret set CLOUDFLARE_API_TOKEN  --env production --repo DeszczMikolaj/ai-detector-deployment
gh secret set CLOUDFLARE_ACCOUNT_ID --env production --repo DeszczMikolaj/ai-detector-deployment
gh secret set CLOUDFLARE_API_TOKEN  --env preview    --repo DeszczMikolaj/ai-detector-deployment
gh secret set CLOUDFLARE_ACCOUNT_ID --env preview    --repo DeszczMikolaj/ai-detector-deployment
gh secret list --env production --repo DeszczMikolaj/ai-detector-deployment   # pokazuje tylko nazwy
```
Workflowy działają w obu wariantach: job z `environment:` widzi sekrety środowiska, a gdy ich nie ma — sekrety repozytorium.

**Kolejność:** środowiska `preview` i `production` zakładamy **przed** merge'em workflowu `.github/workflows/web.yml` (P07). Jeśli workflow odwoła się do nieistniejącego środowiska, GitHub założy je sam i **bez ochrony**: bez zatwierdzania i bez ograniczenia do `main`.

### Kompromis: token Cloudflare w podglądach PR (P07)

Job `preview` w `web.yml` uruchamia `wrangler versions upload --preview-alias pr-<nr>` na kodzie gałęzi PR, z tokenem Cloudflare (sekret środowiska `preview` albo repozytorium). Każdy PR z gałęzi tego repozytorium może więc użyć tokenu, np. w skrypcie npm albo teście. Taki PR może utworzyć tylko osoba z prawem zapisu.

Uprawnienie „Workers Scripts: Edit” w Cloudflare obejmuje całe konto. Nie da się go zawęzić do jednego Workera.

Co ogranicza ryzyko:
- wyzwalacz `pull_request`, nigdy `pull_request_target`: PR z forków nie dostają sekretów, a job podglądu dodatkowo je pomija;
- prawo zapisu do repozytorium ma tylko zespół, a akcje są przypięte do SHA;
- `versions upload` nie przełącza ruchu produkcyjnego. Produkcję wdraża wyłącznie job z `main` przez środowisko `production` z zatwierdzaniem;
- **uwaga:** wersja podglądu należy do tego samego Workera `web`, więc dziedziczy jego sekrety (`ORIGIN_VERIFY_SECRET`, `EVALUATE_URL`) — po ich ustawieniu w M07 podgląd może wywołać usługę oceny (chroni ją ten sam `EVAL_LIMITER` i throttling API Gateway), a kod gałęzi PR mógłby sekret odczytać. Dlatego zmiany w `services/web/**` przechodzą review przed wypchnięciem podglądu do recenzji zewnętrznej, a przy podejrzeniu wycieku rotujemy `ORIGIN_VERIFY_SECRET` (krok 7, dwie wartości na czas zmiany).

Decyzja: akceptujemy ten kompromis na czas prototypu.

Wzmocnienie (zalecane):
- osobny token dla środowiska `preview`, który można unieważnić niezależnie od produkcyjnego;
- przegląd Cloudflare Audit Logs po nietypowych PR;
- rotacja tokenów po zakończeniu prototypu.

### Wersja na produkcji i wycofanie wdrożenia

Każde wdrożenie z CI dostaje tag: pierwsze 12 znaków SHA commita. Worker zwraca go w nagłówku `X-App-Version`:
```bash
curl -sI https://web.plai-detektor.workers.dev/healthz | grep -i x-app-version
curl -sI https://admin.plai-detektor.workers.dev/_gateway/healthz | grep -i x-app-version
```
Brak nagłówka oznacza wersję utworzoną poza CI, np. przez zmianę sekretu w panelu.

Po wdrożeniu CI czeka najwyżej 60 s, aż trzy odpowiedzi z rzędu podadzą nową wersję, i dopiero wtedy sprawdza stronę. Czerwony krok „Czekanie na wdrożoną wersję” oznacza, że produkcja nadal odpowiada inną wersją.

**Wycofanie uruchamia człowiek**, nigdy CI ani agent (`web` albo `admin`):
```bash
cd services/web && npx wrangler rollback --name web
```
Bez identyfikatora polecenie wraca do poprzedniego **wdrożenia**. Zmiana sekretu też jest wdrożeniem, więc jeśli nastąpiła po błędnej wersji, poprzednie wdrożenie ma ten sam błędny kod. Wtedy wybierz wersję z listy i podaj jej identyfikator:
```bash
npx wrangler deployments list --name web
npx wrangler rollback <identyfikator wersji> --name web
```
Potem sprawdź `X-App-Version` i cofnij zmianę w `main` (`git revert` przez PR), bo następne wdrożenie z CI przywróciłoby błędną wersję.

Wycofanie też zmienia hashe plików CSS i JS. Strona otwarta w wersji wycofanej poprosi o plik, którego poprzednia wersja nie zna. Trasa `/assets/<nazwa>.<hash>` w Workerze `web` odsyła wtedy do bieżącego pliku (302, `no-store`) i zapisuje w logu `asset_skew`. Kilka takich wpisów tuż po wdrożeniu jest normalne; stały napływ oznacza błąd.

## 7. Sekrety Workera `web` (po pierwszym wdrożeniu P07; Piotr + Mikołaj)

Sekrety Workerów ustawia człowiek **w panelu Cloudflare**, nie przez `wrangler secret` z własnego komputera (`AGENTS.md`, README Workerów; ADR-0027 pkt 6 wymienia `wrangler secret put` — sprzeczność odnotowana w #49): Workers & Pages → Worker → **Settings** → **Variables and Secrets** → **Add** → typ **Secret**. Zapis tworzy nowe wdrożenie Workera; kolejne wdrożenia z CI sekrety zachowują. Wartości nie zapisuj do pliku — tylko schowek.

1. Sekret po stronie Lambdy tworzy Terraform (#41): parametr SSM `/ai-text-detector/inference/origin-verify` z losową wartością *write-only* (bez śladu w stanie). Mikołaj kopiuje go do schowka (PowerShell):
   ```powershell
   aws ssm get-parameter --name /ai-text-detector/inference/origin-verify --with-decryption --query Parameter.Value --output text --region eu-north-1 | Set-Clipboard
   ```
   W Workerze **`web`** dodaj sekret `ORIGIN_VERIFY_SECRET` z tą wartością.
2. Adres bramy — dopisz `/evaluate` do wyniku i dodaj jako sekret `EVALUATE_URL` (np. `https://<id>.execute-api.eu-north-1.amazonaws.com/evaluate`, bez ukośnika na końcu):
   ```powershell
   aws apigatewayv2 get-apis --region eu-north-1 --query "Items[?Name=='ai-text-detector-public-api'].ApiEndpoint" --output text
   ```
3. Test: `https://web.plai-detektor.workers.dev` → tekst z `contracts/inference/smoke-text.txt` → wynik z listą cech. 503 = Worker nie widzi sekretów; 502 = zły `ORIGIN_VERIFY_SECRET`. W logu Lambdy (`/aws/lambda/ai-text-detector-inference`) linia `evaluate` ma `request_id` z Workera (UUIDv7), inny niż `lambda_request_id`.
4. Rotacja: Lambda akceptuje dwie wartości na czas zmiany (ADR-0022) — w parametrze SSM w osobnych liniach: `aws ssm put-parameter --overwrite` z wartością „stara⏎nowa” → wydanie nowej wersji Lambdy (sekret jest czytany przy init, ciepłe środowiska znają tylko starą) → w panelu nowa wartość `ORIGIN_VERIFY_SECRET` → parametr tylko z nową → kolejne wydanie. Terraform nie nadpisze ręcznej zmiany (wartość *write-only*).

## 8. Ochrona Workera `admin` (bez Access; po pierwszym wdrożeniu bramy)

1. Sekret bramy — wspólny dla Workera `admin` i admin-api (filtr `GatewayVerifyFilter`, #46). Wartość tworzy Terraform (parametr SSM `/ai-text-detector/admin/gateway-verify`, *write-only*); admin-api czyta ją przy starcie (`prepare.sh`). Do Workera trafia ta sama wartość — Mikołaj kopiuje ją do schowka i w panelu (jak w § 7) dodaje w Workerze **`admin`** sekret `GATEWAY_VERIFY_SECRET`:
   ```powershell
   aws ssm get-parameter --name /ai-text-detector/admin/gateway-verify --with-decryption --query Parameter.Value --output text --region eu-north-1 | Set-Clipboard
   ```
   Do czasu ustawienia sekretu w Workerze panel odpowiada 403 na każde żądanie poza `/actuator/health` — także przez przekierowanie portu SSM. Rotacja: w parametrze dwie wartości w osobnych liniach (stara, nowa) → przeładowanie panelu → w panelu Cloudflare nowa wartość sekretu → parametr tylko z nową → przeładowanie.
2. Workers & Pages → **`admin`** → **Settings** → **Domains & Routes**: `workers.dev` włączony, **Preview URLs wyłączone** (zgodnie z `wrangler.jsonc`: `preview_urls: false`).
3. Limit logowania jest w `wrangler.jsonc` (wiązanie `LOGIN_LIMITER`, 5 / 60 s / IP) — nic nie klikasz.
4. Test: okno prywatne → `https://admin.plai-detektor.workers.dev` → przy zatrzymanym EC2 strona 503 z linkiem do `admin-start.yml`; przy działającym — logowanie Spring Security. Szóste nieudane logowanie w minucie z jednego IP → 429.

## 9. Tunel i usługa Workers VPC (M06 — Mikołaj)

1. Workers & Pages → **VPC** → **Tunnels** → **Create** → nazwa `tai-admin-ec2` → **Save** → skopiuj **token instalacji**.
2. Token od razu do SSM (wartość ze schowka przez stdin, poza historią powłoki):
   ```bash
   aws ssm put-parameter --name /ai-text-detector/admin/cloudflared-token --type SecureString --value file:///dev/stdin
   ```
3. EC2 (#46, robi deploy): usługa Compose `cloudflared` (`cloudflare/cloudflared:2026.11.0`, `tunnel --no-autoupdate run`); token z SSM zapisuje `prepare.sh` przy każdym starcie (rola instancji czyta `/ai-text-detector/admin/*`). Grupa zabezpieczeń: **zero reguł przychodzących**, wychodzące TCP 443 i TCP/UDP 7844. Elastic IP usunięty (ADR-0027). Po starcie: `docker compose logs cloudflared` → `Registered tunnel connection`, a tunel w Workers → VPC → Tunnels ma status *Healthy*.
4. Workers & Pages → **VPC** → **VPC Services** → **Create**:
   - **Name:** `admin-api`, **Tunnel:** `tai-admin-ec2`,
   - **Service type:** HTTP, **Host:** `api` (nazwa usługi w Compose — `cloudflared` jest w tej samej sieci), **Ports:** *Provide port values* → **HTTP port** `8080`, **HTTPS port pusty** (wymusza HTTP między tunelem a admin-api; odcinek Worker → tunel jest szyfrowany zawsze; brama wywołuje usługę adresem `http://`),
   - **DNS resolver:** tunel → **Create** → skopiuj **Service ID** do `services/admin-gateway/wrangler.jsonc` (`vpc_services[].service_id` — to identyfikator, nie sekret).
5. Drugi token CI dla bramy: jak w kroku 4, nazwa `gha-admin-gateway-deploy`, uprawnienia jak `gha-workers-deploy` **plus** uprawnienie do wiązania usług VPC (w liście uprawnień konta: *Connectivity Directory* → *Bind*, jeśli brak — *Read*). Zapisz jako `CLOUDFLARE_API_TOKEN_ADMIN_GW` (krok 6).
6. **Najpierw sprawdź**, czy **Tunnels** i **VPC Services** w Workers → VPC dają się utworzyć bez aktywacji Zero Trust (metody płatności). Jeśli nie — zatrzymaj się i uruchom plan B z ADR-0027 (domena z GitHub Student Developer Pack).
7. Test: EC2 uruchomione → `https://admin.plai-detektor.workers.dev/actuator/health` zwraca `UP` (albo 403 bez sekretu bramy przy wywołaniu z pominięciem bramy); EC2 zatrzymane → strona 503 z linkiem do `admin-start.yml`.

## 10. Logi Workerów bez adresu IP (S12)

Oba Workery zapisują tylko własne logi JSON (`request`, `evaluation`, błędy). Automatyczny log wywołania jest wyłączony w `wrangler.jsonc` (`observability.logs.invocation_logs: false`), bo zawiera nagłówki żądania i może zachować adres IP klienta (`cf-connecting-ip`). Test w `packages/worker-shared/test/wrangler-logs.test.ts` nie przepuszcza innej wartości. Nie włączaj logów wywołań ani śladów (*Traces*) w panelu Cloudflare.

**Sprawdzenie po wdrożeniu** (osobno dla `web` i `admin`):
1. Otwórz stronę Workera, żeby powstał nowy wpis.
2. Workers & Pages → Worker → **Observability** → zakres „ostatnie 15 minut” → otwórz dowolne zdarzenie.
3. Zdarzenie ma pola `event`, `request_id`, `route`, `status`. Nie ma pola `cf-connecting-ip` ani bloku z nagłówkami żądania.
4. Wyszukaj `cf-connecting-ip` w tym samym zakresie: 0 wyników.

Wpisy sprzed wdrożenia mogą zawierać adres IP. Cloudflare usuwa je sam, najpóźniej po 7 dniach.

## 11. Kontrola końcowa

- [x] Konto, subdomena `plai-detektor.workers.dev`, członkowie z rolami per osoba
- [ ] 2FA (klucz + TOTP) u wszystkich członków konta
- [ ] Token `gha-workers-deploy`: tylko Workers Scripts:Edit + Account Settings:Read, wygasa 2027-03-31 (zastąp token z szerokim odczytem)
- [x] Sekrety `CLOUDFLARE_API_TOKEN` i `CLOUDFLARE_ACCOUNT_ID` w GitHubie (repozytorium)
- [ ] Zalecane: środowiska `preview` i `production` (z zatwierdzaniem, tylko `main`) i sekrety przeniesione do środowisk
- [ ] Po P07: `web` działa na `https://web.plai-detektor.workers.dev`, sekrety Workera ustawione
- [ ] Po bramie i M06: `admin` działa, sekret bramy w obu miejscach, tunel działa, strona 503 przy zatrzymanym EC2
- [ ] Logi obu Workerów bez `cf-connecting-ip` (krok 10)
- [ ] Brak sekretów w repo (gitleaks / ręczny przegląd)

## 12. Własna domena z GitHub Student Developer Pack (opcjonalnie; plan B ADR-0027)

Kiedy: przed prezentacją (czytelny adres) albo od razu, jeśli tunel / Workers VPC nie zadziała bez Zero Trust. Kod się nie zmienia — zmienia się tylko konfiguracja tras Workerów.

**Etap A — odbiór domeny (Piotr, zrób już teraz, bo weryfikacja trwa do kilku dni):**
1. `https://education.github.com/pack` → zaloguj się kontem GitHub → jeśli nie masz pakietu: **Get student benefits** → adres uczelniany `@student.pwr.edu.pl` + dowód statusu (legitymacja) → czekaj na akceptację (e-mail).
2. W pakiecie znajdź oferty domen (obecnie m.in. Namecheap `.me`, `.TECH`, Name.com) → wybierz jedną z **rocznym bezpłatnym okresem** i **możliwością zmiany nameserverów** (wszystkie trzy to umożliwiają).
3. Rejestracja u rejestratora: nazwa np. `tai-detektor.me`; **wyłącz automatyczne odnowienie**; włącz ochronę WHOIS (zwykle w cenie); nie kupuj dodatków (hosting, poczta, SSL — Cloudflare da certyfikat za darmo). Jeśli rejestrator wymaga karty mimo 0 USD — zatrzymaj się i zdecydujcie w zespole (alternatywa: najtańsza domena w Cloudflare Registrar, ok. 11 USD/rok).
4. U rejestratora: **wyłącz DNSSEC** (włączymy go w Cloudflare).

**Etap B — strefa w Cloudflare (Free, bez metody płatności):**
1. **Account home → Domains → Onboard a domain** (albo **Add a domain**) → wpisz domenę → **Quick scan** → plan **Free**.
2. Przejrzyj zaimportowane rekordy DNS: usuń rekordy parkingowe rejestratora (A/CNAME na jego serwery).
3. Skopiuj **dwa nameservery** Cloudflare (`*.ns.cloudflare.com`) → u rejestratora: **Nameservers → Custom DNS** → wklej oba → zapisz.
4. W Cloudflare **Check nameservers now** → czekaj na status **Active** (minuty, do 24 h).
5. **DNS → Settings → Enable DNSSEC** → skopiuj rekord **DS** → u rejestratora: sekcja DNSSEC → dodaj DS.

**Etap C — ustawienia bezpieczeństwa strefy:**
1. **SSL/TLS → Overview → Full (strict)**.
2. **SSL/TLS → Edge Certificates:** *Always Use HTTPS* = On, *Minimum TLS Version* = 1.2, *TLS 1.3* = On, *Automatic HTTPS Rewrites* = On. **HSTS:** dopiero gdy wszystko działa po HTTPS; najpierw `max-age` 1 dzień, bez *preload* (domena może wygasnąć po roku).
3. **Security → WAF → Managed rules:** Free Managed Ruleset aktywny. **Security → Bots:** Bot Fight Mode wyłączony do czasu testu z htmx.

**Etap D — podpięcie Workerów (PR w repo, nie klikanie):**
1. W `services/web/wrangler.jsonc`: `"routes": [{ "pattern": "app.<domena>", "custom_domain": true }]`; w `services/admin-gateway/wrangler.jsonc`: `admin.<domena>`. Cloudflare sam utworzy rekordy DNS i certyfikaty przy wdrożeniu.
2. Token CI potrzebuje wtedy dodatkowo: Zone → **Workers Routes: Edit** (i ewentualnie **DNS: Edit**) **tylko dla tej strefy** — roll tokenu według kroku 4.
3. `workers_dev` zostaw `true` do czasu sprawdzenia nowych adresów, potem rozważ `false`, żeby nie mieć dwóch publicznych wejść.
4. Zaktualizuj tabelę „Adresy” i nowy ADR (zmiana hostów).

## Adresy

| Co | Adres |
| --- | --- |
| Subdomena konta | `plai-detektor.workers.dev` |
| Panel klienta | `https://web.plai-detektor.workers.dev` |
| Panel administratora | `https://admin.plai-detektor.workers.dev` |

## Rejestr sekretów (tylko nazwy — bez wartości)

| Nazwa | Gdzie | Przeznaczenie | Właściciel | Wygasa / rotacja |
| --- | --- | --- | --- | --- |
| `CLOUDFLARE_API_TOKEN` | GitHub: sekret repozytorium (docelowo środowiska `preview`, `production`) | wdrożenie Workera `web` | P. Stangret | 2027-03-31 |
| `CLOUDFLARE_ACCOUNT_ID` | GitHub: sekret repozytorium (docelowo środowiska) | identyfikator konta dla wrangler | P. Stangret | — |
| `CLOUDFLARE_API_TOKEN_ADMIN_GW` | GitHub (repozytorium albo środowiska) | wdrożenie Workera `admin` (wiązanie VPC) | P. Stangret | 2027-03-31 |
| `ORIGIN_VERIFY_SECRET` | sekret Workera `web`; SSM `/ai-text-detector/inference/origin-verify` | nagłówek `X-Origin-Verify` do usługi oceny | M. Deszcz | przy podejrzeniu wycieku; dwie wartości na czas zmiany |
| `EVALUATE_URL` | sekret Workera `web` | adres `POST /evaluate` bramy API | M. Deszcz | przy zmianie bramy |
| `GATEWAY_VERIFY_SECRET` | sekret Workera `admin`; SSM `/ai-text-detector/admin/gateway-verify` (tworzy Terraform) | nagłówek `X-Gateway-Verify` bramy → admin-api | M. Deszcz | przy podejrzeniu wycieku; dwie wartości na czas zmiany |
| `ACCESS_AUD` (opcjonalnie) | sekret Workera `admin` | weryfikacja JWT, tylko jeśli zespół aktywuje Access | P. Stangret | — |
| token tunelu | SSM `/ai-text-detector/admin/cloudflared-token` | `cloudflared` na EC2 | M. Deszcz | przy odtworzeniu tunelu |
