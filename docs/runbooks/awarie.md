# Runbook: awarie paneli

Najpierw przywróć działanie, potem szukaj przyczyny. Kroki, które zmieniają produkcję, wykonuje **człowiek**. Sekretów nie wklejaj do czatu, issue ani PR.

**Od czego zacząć**

| Objaw | Sekcja |
| --- | --- |
| Błąd zaczął się po wdrożeniu; strona bez stylów; 500 | [1. Złe wdrożenie](#1-złe-wdrożenie) |
| Strona działa, ale ocena kończy się błędem 502, 503 albo 504 | [2. Usługa oceny](#2-usługa-oceny-502-503-504) |
| Wyciek sekretu albo planowa zmiana | [3. Rotacja sekretów](#3-rotacja-sekretów-bez-przerwy) |
| Panel administratora: 503 „panel jest wyłączony” | [4. Tunel albo EC2](#4-tunel-albo-ec2-niedostępne) |
| Nagły wzrost ruchu albo kosztów | [5. Nadużycie i koszty](#5-nadużycie-i-koszty) |
| Strona Cloudflare „Error 1027” | [6. Limit planu Free](#6-wyczerpany-limit-workers-free) |

Zanim coś zmienisz, zapisz godzinę i identyfikator zgłoszenia (`X-Request-Id`, widoczny też na stronie błędu). Po nim znajdziesz wpisy w Workers & Pages → Worker → **Observability**.

## 1. Złe wdrożenie

**Sprawdź.** Actions → `web` albo `admin-gateway` → ostatni przebieg na `main`. Czy błąd zaczął się po nim? Pojedyncze wpisy `asset_skew` tuż po wdrożeniu są normalne.

**Przywróć** (Piotr albo Mikołaj, katalog `services/web` albo `services/admin-gateway`):
```bash
npx wrangler rollback --name web
```
Dla bramy: `--name admin`. Wycofanie działa od razu i cofa kod, zasoby i konfigurację Workera. Jeśli po błędnej wersji ktoś zmienił sekret, polecenie bez identyfikatora wróci do tego samego kodu: weź identyfikator starszej wersji z `npx wrangler deployments list --name web` i podaj go po słowie `rollback`.

**Sprawdź skutek.** Strona się otwiera, ma style, a `X-App-Version` z `/healthz` pokazuje starszy commit.

**Potem.** Cofnij zmianę w `main` przez PR (`git revert -m 1 <merge commit>`). Bez tego następne wdrożenie przywróci błąd. Wersja Workera obejmuje też sekrety, więc jeśli były niedawno zmieniane, sprawdź, czy nie wróciła stara wartość (sekcja 3).

## 2. Usługa oceny: 502, 503, 504

Panel działa, a tekst zostaje w formularzu. Sprawdź `outcome` we wpisie `evaluation`:

| Kod | `outcome` | Najczęstsza przyczyna | Co zrobić |
| --- | --- | --- | --- |
| 504 | `timeout` | zimny start dłuższy niż 28 s | pojedynczy: nic. Seria: logi Lambdy, sekcja „wydanie” niżej |
| 503 | `not_configured` | brak `EVALUATE_URL` albo `ORIGIN_VERIFY_SECRET` | dodaj sekret w panelu (`cloudflare.md`, krok 7) |
| 503 | `unreachable` | zły adres albo awaria bramy API | porównaj `EVALUATE_URL` z adresem bramy |
| 502 | `origin_not_allowed` | różne wartości sekretu w Workerze i Lambdzie | sekcja 3 |
| 502 | `internal` | błąd w Lambdzie | logi `/aws/lambda/ai-text-detector-inference`, szukaj po `request_id` |
| 502 | `contract_violation` | odpowiedź niezgodna z kontraktem C1 | wycofaj wydanie usługi |
| 429 | `throttled` | więcej niż 5 żądań na sekundę | sekcja 5 |

**Wycofanie wydania usługi** (Mikołaj): panel administratora → **Wydania** → poprzednia wersja. Gdy panel nie działa: awaryjny skrypt według `infra/terraform/envs/dev/README.md` (ADR-0029).

**Sprawdź skutek.** Oceń raz `contracts/inference/smoke-text.txt`. Druga próba powinna trwać około sekundy.

## 3. Rotacja sekretów bez przerwy

Zasada dla obu sekretów: strona, która **sprawdza**, przyjmuje przez chwilę dwie wartości.

1. W parametrze SSM zapisz starą i nową wartość, każdą w osobnej linii.
2. Przeładuj stronę, która sprawdza: nowe wydanie Lambdy albo restart admin-api.
3. W panelu Cloudflare ustaw nową wartość w Workerze.
4. Sprawdź działanie: jedna ocena albo logowanie do panelu.
5. Zostaw w SSM tylko nową wartość i jeszcze raz przeładuj.

| Sekret | Worker | Parametr SSM | Szczegóły |
| --- | --- | --- | --- |
| `ORIGIN_VERIFY_SECRET` | `web` | `/ai-text-detector/inference/origin-verify` | `cloudflare.md`, krok 7.4 |
| `GATEWAY_VERIFY_SECRET` | `admin` | `/ai-text-detector/admin/gateway-verify` | `cloudflare.md`, krok 8.1 |

**Przy wycieku** pomiń krok 1 ze starą wartością. Ustaw tylko nową po obu stronach i zaakceptuj kilka minut błędów. Token Cloudflare: **Account API Tokens** → token → **Roll**, potem nowa wartość w sekretach GitHuba. Jeśli sekret trafił do repozytorium, najpierw go unieważnij; usunięcie z historii nie wystarczy.

## 4. Tunel albo EC2 niedostępne

Panel klienta działa dalej, bo nie zależy od EC2 (WN-09).

1. **Instancja zatrzymana** to stan normalny poza godzinami pracy. Uruchom: Actions → **Admin start** → Run workflow (gałąź `main`). Panel odpowie po 2–3 minutach.
2. **Instancja działa, a strona 503 zostaje.** Workers & Pages → VPC → **Tunnels** → `tai-admin-ec2`. Status inny niż *Healthy* oznacza problem z `cloudflared`.
3. W sesji SSM na instancji, katalog `/opt/admin`:
   ```bash
   docker compose ps
   docker compose logs --tail 50 cloudflared api
   docker compose restart cloudflared
   ```
   W logu ma być `Registered tunnel connection`.
4. **403 na każdej stronie:** różne wartości `GATEWAY_VERIFY_SECRET`, sekcja 3.
5. **Tunel zdrowy, a brama nadal zwraca 503:** możliwa awaria Workers VPC (beta). Sprawdź cloudflarestatus.com i plan B w `cloudflare.md`, krok 9.

Na prezentację: uruchom instancję 15 minut wcześniej i miej otwarty panel na atrapach (profil `fake,demo`).

## 5. Nadużycie i koszty

**Co chroni dziś:** 10 ocen na minutę na adres IP (liczone osobno w każdej lokalizacji Cloudflare), 5 żądań na sekundę w bramie API dla wszystkich razem, limit 20 000 znaków.

**Sprawdź.** Observability → `event = request`, `route = /analyze`, liczba na godzinę. Adresów IP nie zapisujemy, więc nie zobaczysz, kto wysyła żądania.

**Zatrzymaj oceny od razu** (Piotr): Workers & Pages → `web` → Settings → Variables and Secrets → usuń `EVALUATE_URL`. Strony działają dalej, a ocena odpowiada kontrolowanym 503 i nie wywołuje płatnej usługi. Adres zapisz wcześniej w menedżerze haseł. Przywrócenie: dodaj sekret z powrotem.

**Zamknij też podglądy PR:** `web` → Settings → Domains & Routes → wyłącz **Preview URLs**. Są publiczne, mają własną kopię sekretów i nadal wywoływałyby usługę. Następne wdrożenie z CI włączy je z powrotem (`preview_urls: true`).

**Twarde zatrzymanie usługi** (Mikołaj): limit żądań w bramie API na 0 albo nowa wartość `ORIGIN_VERIFY_SECRET` tylko po stronie Lambdy.

**Łagodniej:** niższy limit w `services/web/wrangler.jsonc` (`EVAL_LIMITER`) albo w bramie API (Terraform, Mikołaj), przez PR.

**Koszty AWS:** AWS Settings → Billing. Alarmu budżetu jeszcze nie ma w Terraformie (zadanie Mikołaja), więc do tego czasu sprawdzajcie koszty raz w tygodniu.

## 6. Wyczerpany limit Workers Free

| Limit | Skutek | Kiedy się odnawia |
| --- | --- | --- |
| 100 000 żądań dziennie na **konto** (oba panele razem) | strona Cloudflare „Error 1027” zamiast obu paneli | o północy UTC (1:00 w Polsce zimą, 2:00 latem) |
| 0,5 GB logów dziennie | brak nowych logów, panele działają | codziennie |
| 10 ms CPU na żądanie | pojedyncze żądania kończą się błędem 1102 | od razu |

1. Zużycie: Workers & Pages → **Overview** → żądania dzisiaj. Pliki CSS, JS i fonty nie liczą się do limitu.
2. Znajdź źródło: Observability → `event = request`, grupowanie po `route`.
3. Jeśli to nadużycie, sekcja 5. Sam sekret `EVALUATE_URL` nie zmniejszy liczby żądań do Workera.
4. Przed odnowieniem limitu panele przywraca tylko plan płatny. To decyzja zespołu (ADR-0027: 0 USD, bez metody płatności), nie dyżurnego.

Na prezentację: sprawdź zużycie rano i miej lokalny tryb demonstracyjny (`npm run demo` w `services/web`), który nie zależy od Cloudflare.

## Po awarii

W ciągu 2 dni dopisz w issue: co się stało i kiedy, co widzieli użytkownicy, przyczyna, co zmieniamy, żeby się nie powtórzyło. Bez szukania winnych. Zaktualizuj ten runbook, jeśli któryś krok nie zadziałał.
