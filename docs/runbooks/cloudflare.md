# Runbook: Cloudflare (plan Free, `workers.dev`) — konfiguracja konta, CI i dostępu

- **Decyzja:** ADR-0027 (hosting na darmowym planie Workers, bez własnej domeny; admin przez Workers VPC + Cloudflare Tunnel + Access).
- **Właściciel konta:** P. Stangret. **Współpraca:** M. Deszcz (tunel, EC2, sekrety po stronie AWS).
- **Koszt:** 0 USD. Niczego nie kupujemy i nie włączamy planów płatnych bez decyzji zespołu.
- Nazwy pozycji w panelu Cloudflare zmieniają się co kilka miesięcy. Jeśli czegoś nie widać pod podaną ścieżką, użyj wyszukiwarki panelu (Ctrl+K) z nazwą funkcji.

## 0. Zasady

1. **Sekrety nigdy w czacie, issue, PR, README ani w repo.** Tokeny wklejamy tylko w: formularz Cloudflare, prompt `gh secret set` (bez wartości w linii poleceń), prompt `wrangler secret put`, AWS SSM Parameter Store (`SecureString`).
2. Każdy token ma: właściciela, minimalny zakres, datę wygaśnięcia i wpis w tabeli „Rejestr sekretów” na końcu tego pliku (sama nazwa i przeznaczenie).
3. Jedno konto zespołu. Rola Super Administrator tylko dla właściciela i jednej osoby zapasowej.
4. Konfiguracja Workerów żyje w `wrangler.jsonc` w repo. Zmiana w panelu bez zmiany w pliku zostanie nadpisana przy następnym wdrożeniu.

## 1. Konto i 2FA (właściciel, ~10 min)

1. Wejdź na `https://dash.cloudflare.com/sign-up`, załóż konto na trwały adres e-mail i potwierdź e-mail (bez potwierdzenia nie zaprosisz członków).
2. Prawy górny róg → ikona profilu → **My Profile** → **Authentication** → **Two-Factor Authentication**:
   - dodaj **klucz bezpieczeństwa / passkey** (metoda główna),
   - dodaj **aplikację TOTP** (metoda zapasowa),
   - zapisz **kody odzyskiwania** w menedżerze haseł (nie w repo, nie w chmurze notatek).
3. Nie dodawaj metody płatności, chyba że wymaga jej kreator Zero Trust (krok 5) — wtedy wybierz wyłącznie plan **Free (0 USD)**.

## 2. Subdomena `workers.dev` i identyfikator konta

1. Lewe menu → **Compute (Workers)** albo **Workers & Pages**.
2. Przy pierwszym wejściu panel poprosi o subdomenę konta. Wpisz: **`tai-detektor`** (jeśli zajęta: `tai-detektor-pl`). Adresy będą miały postać `web.tai-detektor.workers.dev` i `admin.tai-detektor.workers.dev`.
   - Zmiana później: Workers & Pages → panel po prawej **Subdomain** → **Change** (zmienia adresy wszystkich Workerów — nie zmieniaj po starcie projektu).
3. **Account ID:** Workers & Pages → prawy panel **Account details** → **Account ID** → kopiuj. To identyfikator, nie sekret, ale trzymamy go jako sekret CI razem z tokenem.
4. Wpisz subdomenę do tabeli „Adresy” na końcu pliku i do opisu PR z tym runbookiem.

## 3. Zaproszenie członków (właściciel)

1. **Manage Account** → **Members** → **Invite members**.
2. E-mail: Mikołaj (i Robert, jeśli ma oglądać logi).
3. **Permission policies** (najmniejsze uprawnienia; nazwy ról mogą się nieco różnić):
   - **Mikołaj:** zakres konto → **Workers Platform Admin** (Workers) oraz rola do tuneli i usług VPC (**Connectivity Directory Admin** albo, jeśli jej nie ma, **Cloudflare Zero Trust** / **Cloudflare One** z uprawnieniem do tuneli);
   - **Robert (opcjonalnie):** zakres konto → rola tylko do odczytu (np. **Workers Platform (Read-only)** / **Analytics**).
4. **Invite**. Po przyjęciu zaproszenia poproś o włączenie 2FA (krok 1.2).
5. Nikt nie dostaje Super Administrator poza właścicielem i jedną osobą zapasową (bus factor) — zespół wybiera tę osobę.

## 4. Token API dla GitHub Actions (właściciel)

1. **Manage Account** → **Account API Tokens** → **Create Token** → **Create Custom Token** (token konta nie znika, gdy członek odchodzi). Nie używaj szablonu „Edit Cloudflare Workers” — dodaje KV, R2, Tail i uprawnienia użytkownika, których nie potrzebujemy.
2. Ustaw:
   - **Token name:** `gha-workers-deploy`
   - **Permissions:**
     - Account → **Workers Scripts** → **Edit**
     - Account → **Account Settings** → **Read**
   - **Account Resources:** Include → *tylko konto projektu*
   - **Client IP Address Filtering:** puste (runnery GitHub mają zmienne adresy)
   - **TTL:** od dziś do **2027-03-31**
3. **Continue to summary** → **Create Token** → skopiuj token **raz** (do schowka, bez notatek).
4. Od razu zapisz go w GitHubie (krok 6) i wyczyść schowek.
5. Uprawnienie do wiązania usług VPC (dla Workera `admin`) dodamy **osobnym tokenem** przy wdrożeniu bramy (krok 9), żeby token Workera `web` nie miał więcej, niż potrzebuje.

## 5. Zero Trust i Access (właściciel)

1. Lewe menu → **Zero Trust** (otwiera Cloudflare One).
2. Kreator organizacji:
   - **Team name:** `tai-detektor` → adres logowania `https://tai-detektor.cloudflareaccess.com`,
   - plan **Free** (do 50 użytkowników).
3. **Settings** → **Authentication** → **Login methods**: zostaw **One-time PIN** (kod na e-mail). Opcjonalnie dodaj **GitHub** (OAuth App w GitHubie; *client secret* wklejasz tylko w formularz Cloudflare).
4. **Access** → **Policies** → **Add a policy** (polityka wielokrotnego użytku):
   - **Name:** `zespol-tai-detektor`, **Action:** Allow,
   - **Include → Emails:** adresy Piotra, Mikołaja, Roberta i prowadzącego,
   - **Session duration:** 24 h.
5. Polityka dla adresów podglądu (preview URLs) wszystkich Workerów: **Access** → **Applications** → aplikacja **Cloudflare Workers Preview URLs** (tworzy się po włączeniu ochrony podglądów w kroku 8) → przypisz politykę `zespol-tai-detektor`.

## 6. GitHub: środowiska i sekrety (Mikołaj — admin repozytorium; Piotr wkleja wartości)

1. **Środowiska** (Settings → Environments → New environment):
   - `preview` — bez zatwierdzania, **Deployment branches:** wszystkie gałęzie tego repo;
   - `production` — **Required reviewers:** Piotr i Mikołaj (wystarczy jeden), **Deployment branches:** tylko `main`.

   To samo z terminala (wymaga uprawnień admina):
   ```bash
   gh api -X PUT repos/DeszczMikolaj/ai-detector-deployment/environments/preview
   gh api -X PUT repos/DeszczMikolaj/ai-detector-deployment/environments/production
   ```
   Recenzentów i ograniczenie do `main` ustaw w przeglądarce (Settings → Environments → `production`).
2. **Sekrety** (wartość wpisujesz w prompt; nie podawaj jej w poleceniu):
   ```bash
   gh secret set CLOUDFLARE_API_TOKEN  --env preview    --repo DeszczMikolaj/ai-detector-deployment
   gh secret set CLOUDFLARE_API_TOKEN  --env production --repo DeszczMikolaj/ai-detector-deployment
   gh secret set CLOUDFLARE_ACCOUNT_ID --env preview    --repo DeszczMikolaj/ai-detector-deployment
   gh secret set CLOUDFLARE_ACCOUNT_ID --env production --repo DeszczMikolaj/ai-detector-deployment
   ```
   Jeśli nie masz praw admina, poproś Mikołaja o uruchomienie poleceń u siebie; token przekazujesz osobiście albo przez menedżer haseł z udostępnianiem, nigdy przez czat.
3. Sprawdzenie: `gh secret list --env production --repo DeszczMikolaj/ai-detector-deployment` (pokazuje tylko nazwy).

## 7. Sekrety Workera `web` (po pierwszym wdrożeniu P07; Piotr + Mikołaj)

1. Mikołaj generuje wspólny sekret i zapisuje go w SSM po stronie Lambdy (M07):
   ```bash
   openssl rand -base64 32 | aws ssm put-parameter --name /tai/inference/origin-verify --type SecureString --value file:///dev/stdin
   ```
2. Ten sam sekret i adres bramy (`EVALUATE_URL`) trafiają do Workera — wartość w prompt:
   ```bash
   cd services/web
   npx wrangler secret put ORIGIN_VERIFY_SECRET
   npx wrangler secret put EVALUATE_URL
   ```
3. Rotacja: Lambda akceptuje dwie wartości na czas zmiany (ADR-0022): nowa wartość w SSM jako druga → `wrangler secret put` → usunięcie starej.

## 8. Ochrona podglądów i Workera `admin` przez Access (po pierwszym wdrożeniu Workerów)

1. Workers & Pages → Worker **`web`** → **Settings** → **Domains & Routes**:
   - `workers.dev` — **włączony** (publiczny panel klienta),
   - **Preview URLs** — włączone i **chronione Access** (przełącznik *Enable Cloudflare Access* przy podglądach).
2. Worker **`admin`** → **Settings** → **Domains & Routes** → **workers.dev** → **Enable Cloudflare Access** (albo „Protect this Worker behind Access”, jeśli panel tak to nazywa) → **Manage Cloudflare Access** → przypisz politykę `zespol-tai-detektor`.
3. Skopiuj **Application Audience (AUD) Tag** aplikacji Access Workera `admin` (Zero Trust → Access → Applications → aplikacja → Overview) i zapisz jako sekret Workera:
   ```bash
   cd services/admin-gateway
   npx wrangler secret put ACCESS_AUD
   ```
4. Test: okno prywatne → `https://admin.<subdomena>.workers.dev` → ekran logowania Access → kod z e-maila → strona 503 („panel wyłączony”) albo panel, jeśli EC2 działa.

## 9. Tunel i usługa Workers VPC (M06 — Mikołaj)

1. Workers & Pages → **VPC** → **Tunnels** → **Create** → nazwa `tai-admin-ec2` → **Save** → skopiuj **token instalacji**.
2. Token od razu do SSM (wartość ze schowka przez stdin, poza historią powłoki):
   ```bash
   aws ssm put-parameter --name /tai/cloudflared/token --type SecureString --value file:///dev/stdin
   ```
3. EC2: `cloudflared` (wersja ≥ 2025.7.0) jako usługa Compose albo systemd; token pobierany z SSM przy starcie; rola instancji: `ssm:GetParameter` tylko na ten parametr (+ `kms:Decrypt`). Grupa zabezpieczeń: **zero reguł przychodzących**, wychodzące TCP 443 i UDP 7844. Elastic IP usunięty (ADR-0027).
4. Workers & Pages → **VPC** → **VPC Services** → **Create**:
   - **Name:** `admin-api`, **Tunnel:** `tai-admin-ec2`,
   - **Host:** nazwa usługi w Compose (np. `api`) albo `localhost`, **HTTP port:** `8080`,
   - **DNS resolver:** tunel → **Create** → skopiuj **Service ID** do `services/admin-gateway/wrangler.jsonc` (`vpc_services[].service_id` — to identyfikator, nie sekret).
5. Drugi token CI dla bramy: jak w kroku 4, nazwa `gha-admin-gateway-deploy`, uprawnienia jak `gha-workers-deploy` **plus** uprawnienie do wiązania usług VPC (w liście uprawnień konta: *Connectivity Directory* → *Bind*, jeśli brak — *Read*). Zapisz jako `CLOUDFLARE_API_TOKEN_ADMIN_GW` w obu środowiskach (krok 6).
6. Test: EC2 uruchomione → `https://admin.<subdomena>.workers.dev/actuator/health` po zalogowaniu Access zwraca `UP`; EC2 zatrzymane → strona 503 z linkiem do `admin-start.yml`.

## 10. Kontrola końcowa

- [ ] 2FA kluczem i TOTP u wszystkich członków konta
- [ ] Subdomena `workers.dev` ustalona i wpisana poniżej
- [ ] Token `gha-workers-deploy` z datą wygaśnięcia, tylko Workers Scripts:Edit + Account Settings:Read
- [ ] Środowiska `preview` i `production` w GitHubie, `production` z zatwierdzaniem i tylko z `main`
- [ ] Sekrety w środowiskach (sprawdzone `gh secret list --env …`)
- [ ] Zero Trust: organizacja, one-time PIN, polityka `zespol-tai-detektor`
- [ ] Po P07: `web` działa na `workers.dev`, podglądy za Access, sekrety Workera ustawione
- [ ] Po M06 i bramie: `admin` za Access, tunel działa, strona 503 przy zatrzymanym EC2
- [ ] Brak sekretów w repo (gitleaks w CI / ręczny przegląd)

## Adresy

| Co | Adres |
| --- | --- |
| Subdomena konta | `<do uzupełnienia>.workers.dev` |
| Panel klienta | `https://web.<subdomena>.workers.dev` |
| Panel administratora | `https://admin.<subdomena>.workers.dev` |
| Logowanie Access | `https://tai-detektor.cloudflareaccess.com` |

## Rejestr sekretów (tylko nazwy — bez wartości)

| Nazwa | Gdzie | Przeznaczenie | Właściciel | Wygasa / rotacja |
| --- | --- | --- | --- | --- |
| `CLOUDFLARE_API_TOKEN` | GitHub Environments `preview`, `production` | wdrożenie Workera `web` | P. Stangret | 2027-03-31 |
| `CLOUDFLARE_ACCOUNT_ID` | GitHub Environments `preview`, `production` | identyfikator konta dla wrangler | P. Stangret | — |
| `CLOUDFLARE_API_TOKEN_ADMIN_GW` | GitHub Environments `preview`, `production` | wdrożenie Workera `admin` (wiązanie VPC) | P. Stangret | 2027-03-31 |
| `ORIGIN_VERIFY_SECRET` | sekret Workera `web`; SSM `/tai/inference/origin-verify` | nagłówek `X-Origin-Verify` do usługi oceny | M. Deszcz | przy podejrzeniu wycieku; dwie wartości na czas zmiany |
| `EVALUATE_URL` | sekret Workera `web` | adres `POST /evaluate` bramy API | M. Deszcz | przy zmianie bramy |
| `ACCESS_AUD` | sekret Workera `admin` | weryfikacja JWT Cloudflare Access | P. Stangret | przy odtworzeniu aplikacji Access |
| token tunelu | SSM `/tai/cloudflared/token` | `cloudflared` na EC2 | M. Deszcz | przy odtworzeniu tunelu |
