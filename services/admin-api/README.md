# admin-api

Panel administratora i backend ścieżki administracyjnej: Spring Boot 4.1, Java 21, Maven, szablony JTE (SSR) z htmx,
PostgreSQL 16 z migracjami Flyway (ADR-0011, ADR-0022, ADR-0024).

Stan: szkielet (M01) + klienci AWS i uzgadnianie aliasu championa (#38) + procedura wydania usługi oceny (#36) + porty i widoki admin-ui (P03) + układ panelu, logowanie, nagłówki bezpieczeństwa, przegląd stanu i profil `demo` bez bazy (P05) + schemat bazy, role i migracje (R02) + bezpieczeństwo: logowanie, sesja, CSRF, blokada prób (M08). Bez widoków P06–P10.

## Uruchomienie

Wymagania: JDK 21 i Docker (Testcontainers i Compose). Mavena nie trzeba instalować: `./mvnw` pobiera wersję
przypiętą w `.mvn/wrapper/maven-wrapper.properties` (na Windowsie `.\mvnw.cmd`).

| Cel | Polecenie (z katalogu `services/admin-api`) |
|---|---|
| Testy + pokrycie (bramka 80 % linii) | `./mvnw verify` → raport w `target/site/jacoco/index.html` |
| Aplikacja z bazą w kontenerze (bez instalowania Postgresa) | `./mvnw spring-boot:test-run` → http://localhost:8080; konto `admin`, hasło w logu startu |
| Jak wyżej, z odświeżaniem szablonów bez restartu | `./mvnw spring-boot:test-run -Dspring-boot.run.profiles=local` |
| Pełny stos jak na EC2 (bez tunelu Cloudflare) | `cp .env.example .env && docker compose up --build` |
| Panel na atrapach **bez Dockera i bazy** (profil `demo`, D5) | `./mvnw spring-boot:run -Dspring-boot.run.profiles=fake,demo` → http://localhost:8080/admin; konto `admin`, hasło w logu startu |
| CSS panelu lokalnie (bez Node.js) | `bash scripts/sync-admin-css.sh` → `src/main/resources/static/assets/admin.css` (poza gitem) |
| Sam obraz (kontekst = katalog główny repo) | z katalogu głównego: `docker build -f services/admin-api/Dockerfile -t admin-api .` |

Health check: `GET /actuator/health` (oraz `/actuator/health/liveness`, `/readiness`) — bez logowania sam status,
szczegóły komponentów tylko dla zalogowanego administratora.

## Bezpieczeństwo (M08, `detector.admin.security`)

Etap IV 6.3, ADR-0011, ADR-0027 pkt 3a; WF-A-01, WF-A-02, U-07.

- **Logowanie formularzem** (`POST /login`, pola `username` i `password`, token CSRF). Hasła **Argon2id** (OWASP: 19 MiB,
  2 iteracje, 1 wątek; Bouncy Castle). Login bez rozróżniania wielkości liter. Bez logowania dostępne są tylko
  `/login`, `/assets/**`, `/actuator/health` i `/error`.
- **Blokada** po 5 nieudanych próbach w 15 minut — na 15 minut, dla pary **(login, IP)** w `core.login_attempt`
  (przetrwa restart). Zablokowana para nie ma sprawdzanego hasła (`/login?locked`). Złe hasło, nieistniejący login
  i wyłączone konto dają ten sam komunikat i zwiększają licznik — odpowiedź nie zdradza, które konta istnieją.
  Login > 64 i hasło > 256 znaków są odrzucane przed Argon2 (ochrona przed DoS). Menedżer uwierzytelniania nie ma
  rodzica, więc odrzucenie nie trafia do drugiego dostawcy, który ominąłby blokadę.
- **Sesja** 30 min bezczynności, ciasteczko `JSESSIONID` `HttpOnly; Secure; SameSite=Strict` (ADR-0027; projekt etapu IV
  mówił `Lax` — obowiązuje nowsza decyzja), bez identyfikatora w URL, nowy identyfikator po zalogowaniu. Brak lub
  wygaśnięcie sesji: przekierowanie na `/login` (`?expired`), a dla htmx 401 z `HX-Refresh: true`. Wylogowanie:
  `POST /logout` z tokenem CSRF → `/login?logout`.
- **CSRF:** token w sesji; formularze — ukryte pole, htmx — nagłówek `X-CSRF-TOKEN` z meta tagu (`admin.js`). Zły
  token → 403; brak tokenu i sesji (np. formularz otwarty dłużej niż sesja) → jak wygasła sesja (`/login?expired`).
- **Nagłówki:** wyłącznie `SecurityHeadersFilter` — domyślne nagłówki Spring Security są wyłączone (bez duplikatów).
- **Aktor operacji** (`CurrentActor`): zalogowany administrator; konsumenci i zadania okresowe — system.
- **Sekret bramy `X-Gateway-Verify`** (`GatewayVerifyFilter`, ADR-0027 pkt 3c, #46): przy
  `detector.security.gateway.enabled=true` (EC2) każde żądanie bez poprawnego nagłówka dostaje 403 — poza
  `GET /actuator/health` (status dla deployu). Porównanie w stałym czasie, dwie wartości na czas rotacji
  (`detector.security.gateway.secrets`, z SSM przez `prepare.sh`). Dopiero po poprawnym sekrecie liczą się
  `X-Forwarded-For/Host/Proto` ustawione przez bramę — blokada (login, IP) widzi adres użytkownika; nagłówki wysłane
  z pominięciem bramy niczego nie zmieniają. Lokalnie i w testach brama jest wyłączona (adres z połączenia).
- **Logi:** `admin_login_succeeded`, `admin_login_failed`, `admin_login_locked` z loginem i adresem, nigdy z hasłem.

### Konta administratorów (WF-A-02)

Bez rejestracji w panelu. Polecenie działa zamiast aplikacji (nie uruchamia Springa, schedulerów ani konsumentów),
łączy się z bazą tymi samymi zmiennymi (`DB_URL`, `DB_USER`, `DB_PASSWORD`) i zapisuje wpis w `core.audit_log`.
Hasło jest czytane dwa razy z konsoli, nigdy z argumentów (12–256 znaków); login: 3–64 znaki `[a-z0-9._-]`.

```bash
# na EC2, w sesji SSM (sudo -i), katalog /opt/admin
docker compose run --rm --no-deps api create-user <login>
docker compose run --rm --no-deps api set-password <login>
```

Lokalnie (`spring-boot:test-run` albo profil `local`) przy pustej bazie powstaje konto `admin` z losowym hasłem
wypisanym w logu startu.

## Układ pakietów

Bazowy pakiet `detector.admin`. Zależności tylko w kierunku `web → application ← (persistence, aws, pipeline)`.

| Pakiet | Zawartość | Właściciel |
|---|---|---|
| `detector.admin.web` | kontrolery, htmx, mapowanie błędów | P. Stangret |
| `detector.admin.application.port` / `.view` / `.fake` | porty, rekordy widoków, atrapy (profil `fake`) | P. Stangret (P03) |
| `detector.admin.persistence`, `.pipeline`, `.events`, `.maintenance` | encje, repozytoria, moduł danych i douczania | R. Rubaszek |
| `detector.admin.application.text`, `.sample`, `detector.admin.language` | reguła tekstu (normalizacja, SHA-256, kubełek), wstępna walidacja próbek, adapter wykrywania języka | R. Rubaszek (R03) |
| `detector.admin.persistence.adminui` | realizacje portów `SamplePort`, `OverviewPort`, `AuditPort` na bazie (profil inny niż `fake`) | R. Rubaszek (R03) |
| `detector.admin.aws` | klienci AWS SDK, procedura wydania (ADR-0023) | M. Deszcz (M02) |
| `detector.admin.security` | Spring Security (M08) | M. Deszcz |

Porty admin-ui (P03): `SamplePort`, `RunPort`, `ModelPort`, `OverviewPort`, `CatalogPort`, `AuditPort` w `application.port`, rekordy i wyliczenia widoków w `application.view`. Kontrakt (sygnatury, błędy 404/409/422, polling z `sinceVersion`) — [`docs/design/frontend/porty-i-widoki.md`](../../docs/design/frontend/porty-i-widoki.md). Kierunek zależności pilnuje `ArchitectureTest` (ArchUnit): `view` zależy tylko od JDK, `port` bez Spring Web/JPA/AWS SDK, `web` bez encji i adapterów AWS.

**Profil `fake` (atrapy portów admin-ui, P03)** — dane demonstracyjne w pamięci, bez AWS: `./mvnw spring-boot:test-run -Dspring-boot.run.profiles=fake` (baza z Testcontainers; bez bazy: profil `demo`, niżej). Scenariusz demo: próbka → uruchomienie (w generacji jeden fragment pada — „Ponów nieudane fragmenty”) → challenger z raportem G1–G6 → promocja (`RUNNING` przez 3 ticki, potem `DONE` — bez kroków pośrednich, review #61) → przywrócenie v2; przywrócenie v1 kończy się `FAILED` z komunikatem testu dymnego (champion bez zmian). Uruchomienie przesuwa się o etap, a procedura wydania o tick co `detector.fake.run-tick-every` odczytów stanu (domyślnie 2, zakres 1–10), więc polling pokazuje zarówno 204, jak i postęp. Import próbek w atrapie: JSON Lines w UTF-8 (`{"text": …, "domain": …, "license": …}`). Te same testy kontraktowe (`…PortContractTest`) obsłużą realizacje R03 i P09.

Szablony: `src/main/jte/`, prekompilowane w buildzie (`jte-maven-plugin`), więc błąd w szablonie przerywa `./mvnw verify`.

## Widoki panelu (P05)

- **Układ:** `layout/page.jte` (nagłówek z oznaczeniem środowiska `detector.ui.environment-label`, nawigacja, region
  toastów), `layout/bare.jte` (logowanie). Wspólne dane stron (`LayoutContext`: teksty, CSRF, nawigacja,
  `request_id`) dokłada `LayoutAdvice`. Teksty wyłącznie z `src/main/resources/messages.properties`;
  nazwa produktu (Plaudit) to jeden klucz `app.name`.
- **Logowanie:** `GET /login`; formularz `POST /login` z polami `username` i `password` oraz parametry `?error`,
  `?locked`, `?logout`, `?expired` obsługuje Spring Security (sekcja „Bezpieczeństwo”). Token CSRF (atrybut `_csrf`) trafia do meta tagów i
  ukrytego pola; `admin.js` dokłada go jako nagłówek do żądań htmx. Wygasła sesja: 401 z `HX-Refresh: true` dla żądań
  htmx (M08), `admin.js` przeładowuje stronę jako zapas.
- **Nagłówki (`web.http`):** `SecurityHeadersFilter` — CSP `default-src 'none'` + tylko własny host, bez
  `unsafe-inline`/`unsafe-eval`, `frame-ancestors 'none'`, `nosniff`, `Referrer-Policy: same-origin`,
  `Cache-Control: no-store` (zasoby `/assets/**`: `no-cache`). `RequestIdFilter` — `X-Request-Id` (poprawny UUID od
  klienta albo UUIDv7), `request_id` w MDC i jedna linia logu `http_request` (metoda, wzorzec trasy, status, czas;
  bez ścieżki z wartościami, parametrów i treści).
- **htmx 2.0.11** z własnego hosta: `static/assets/htmx-2.0.11.min.js` z paczki npm `htmx.org@2.0.11`
  (integralność paczki sprawdzona `sha512` z rejestru), SHA-256 pliku
  `d6fdc75f204e6bdefa99b69bf1e6d4ac69b8a364f77929f45c13476b4000f717` (sprawdza `StaticAssetsTest`, razem z budżetem
  JS ≤ 25 KB gzip). Konfiguracja w `<meta name="htmx-config">`: `selfRequestsOnly`, bez `eval` i skryptów z
  odpowiedzi, `includeIndicatorStyles: false` (htmx nie wstrzykuje `<style>`, którego CSP by nie przepuściła),
  `historyCacheSize: 0` (treść stron nie trafia do `localStorage`).
- **Przegląd (`/admin`, WF-A-11):** strona i fragment `GET /admin/fragments/overview-status?v=<wersja>` odpytywany co
  10 s (`hx-swap="outerHTML"`). Odpowiedzi według `Polling`: 204 bez zmian, 200 z nowym fragmentem i nową wersją,
  286 po stanie końcowym (przegląd go nie ma; użyją go P06/P10). `Vary: HX-Request`, `no-store`; fragment otwarty bez
  htmx przekierowuje (303) na `/admin`. `/` przekierowuje na `/admin`. Bez realizacji `OverviewPort` (profil domyślny
  przed R03/P09) widok odpowiada 503.
- **Błędy (`web.error.ErrorAdvice`):** `ValidationException` → 422, `ConflictException` → 409 (komunikat według kodu),
  `NotFoundException` i nieznane trasy → 404, brak portu → 503, reszta → 500. Żądanie htmx dostaje toast doklejany do
  `#toasts` (`HX-Retarget`, `HX-Reswap: beforeend`; `htmx-config.responseHandling` podmienia odpowiedzi 4xx/5xx),
  pełne żądanie — stronę błędu w układzie panelu. Zawsze z `request_id`; w logu 5xx tylko typ i miejsce wyjątku, bez
  jego treści (wyjątki bibliotek potrafią cytować dane wejściowe).
- **Profil `demo` (D5):** tylko z `fake`. `application-demo.yaml` wyłącza autokonfiguracje DataSource, JDBC,
  Hibernate/JPA, Spring Data JPA i Flyway; `DemoConfiguration` usuwa beany z `detector.admin.persistence` (adaptery na
  repozytoriach R02) i podaje championa z atrap. Logowanie działa jak na EC2 (ten sam `SecurityConfiguration`, CSRF,
  sesja, blokada prób); tylko konta i licznik prób są w pamięci (`security.DemoLogin`), a hasło konta `admin` jest
  losowe przy każdym starcie i wypisane w logu. `demo` bez `fake` zatrzymuje start z komunikatem. Do przeglądu UI
  i przygotowania Z06, nie do wdrożeń.
- **Próbki (P08, A4):** `GET /admin/samples` (kolejka: filtry `status`, `type`, `domain`, `sort`, `page` w URL,
  htmx + historia), szczegóły w szufladzie (`GET /admin/samples/{id}`, htmx) albo na stronie — **treść próbki tylko
  tam**, nigdy w liście, URL, logach ani komunikatach. Dodanie (`/admin/samples/new`, `POST /admin/samples`, 422 przy
  polu, duplikat z linkiem do istniejącej próbki — link budowany z numeru, nie z adresu z portu), decyzje
  (`…/approve`, `…/reject` z powodem z listy R02), akcje zbiorcze (`POST /admin/samples/bulk`, do 100 próbek, raport
  pominiętych). Import JSON Lines (`/admin/samples/import`): ≤ 5 MB (`spring.servlet.multipart`, większy plik → 413:
  z JavaScriptem komunikat na stronie importu, bez niego strona błędu panelu, bo żądanie odrzuca filtr CSRF), ≤ 1000 rekordów, raport przyjętych i odrzuconych z polem rekordu, powodem i linkiem do
  istniejącej próbki (`EXACT_DUPLICATE`, `TEST_SET_DUPLICATE`, `INVALID_RECORD`, kody pól). Za krótki rekord nie jest
  błędem importu (U-05): próbka czeka na decyzję z niezaliczoną kontrolą długości. Liczba tokenów przed VALIDATE podpisana jako szacunek.
- **Modele (P06 cz. 1, WF-A-09/10):** `GET /admin/models` (rejestr od najnowszego) i `GET /admin/models/{v}` (dane
  modelu i raport champion vs challenger: bramki G1–G6, metryki, przekroje, kalibracja w tabeli, macierze pomyłek,
  ważność cech, dane treningowe). Wszystkie liczby i wyniki bramek z raportu — widok niczego nie przelicza. Wersja w
  ścieżce musi mieć format rejestru (`v2`, `v1.1`), inaczej 404 bez wywołania portu. Wykres kalibracji (SVG) wycięty
  (lista cięć).
- **Flaga akcji na modelach (S6):** `admin.models.actions-enabled` (`ModelActionsSettings`), domyślnie `false`. Przy
  `false` strona modelu nie ma przycisków ani okien dialogowych, a strony potwierdzenia i polecenia
  (`/admin/models/**/promote|reject|rollback…`) odpowiadają 404. Profil `fake` (także `demo`) ustawia `true` w
  `application-fake.yaml`. **Na EC2 włącza ją PR z usługą promocji (R08)** — bez niej procedura zostałaby w stanie
  `RUNNING` i blokowała kolejne (review #105, #107). Wycofanie: ustawić `false` i przeładować panel.
- **Akcje na modelach (P06 cz. 2, UC-A10, UC-A11):** przyciski tylko wtedy, gdy port na nie pozwala
  (`promotable`, `rollbackTarget`, challenger). Formularz w `<dialog>` na stronie modelu (htmx, `admin.js`) albo na
  stronie `…/promote/confirm`, `…/reject/confirm`, `/admin/models/rollback/confirm?target=` (bez JS). Klucz
  idempotencji (UUID) w ukrytym polu, nigdy w URL. Promocja wymaga przepisania wersji (`confirmVersion`) i wysyła
  `expectedChampion`. Sukces → Post/Redirect/Get (`HX-Redirect` albo 303); błąd pola → 422 z komunikatem przy polu;
  konflikt stanu → 409 z komunikatem w formularzu. Powód odrzucenia: lista + opis składane w jeden tekst ≤ 500 znaków.
- **Postęp procedury (`/admin/promotions/{id}`, D1):** fragment `…/fragments/status` co 2 s — 200 w toku, 286 po
  `DONE`/`FAILED` (port nie ma wersji stanu, więc bez 204). Nieokreślona linia oczekiwania, czas od startu liczony na
  serwerze, statyczny opis etapów z ADR-0023 bez wskazywania bieżącego; po błędzie komunikat i „Champion bez zmian”.
- **Generatory (`/admin/generators`, A12):** katalog tylko do odczytu; suma SHA-256 skrócona, pełna w `title`.
- **Audyt (`/admin/audit`, WF-A-12):** filtr w URL (`actor`, `action`, `from`, `to`, `page`), strony po 25 od
  najnowszych. Formularz GET działa bez JS; z htmx podmienia sekcję `#audit` i zapisuje adres w historii (przy
  odtwarzaniu historii — pełna strona). Błędny filtr → 422 z komunikatem przy polu.
- **CSS:** `packages/design-system/src/admin.css` (Tailwind zbiera klasy z `src/main/jte` przez `@source`).
  W obrazie buduje go etap `css` w `Dockerfile` (Tailwind standalone CLI ze sprawdzoną sumą SHA-256, budżet ≤ 25 KB
  gzip); lokalnie `scripts/sync-admin-css.sh`. Bez pliku CSS strony działają, tylko bez stylów. Fonty z
  `packages/design-system/fonts` (WOFF2 i licencja OFL) trafiają do `static/assets/fonts/` tą samą drogą: w obrazie
  przez `COPY`, lokalnie przez skrypt; `<link rel="preload">` tylko dla `ibm-plex-sans-400.woff2`.

## Tekst próbki i wstępna walidacja (R03)

- **Normalizacja, `text_sha256`, `char_count` i `split_bucket`** (`application.text`) według reguły v1 z [`contracts/text/normalization.v1.md`](../../contracts/text/normalization.v1.md). `TextRulesVectorsTest` odtwarza wszystkie wektory `contracts/text/vectors.v1.json`, te same co Python (`detector_features.text`), bo rozjazd psuje kontrolę duplikatów i podział grupowy (U-27, ADR-0026). Nigdy `String.strip()` ani `trim()` na tekście próbki: obcinają inne znaki niż reguła. `NewSample` normalizuje tekst w konstruktorze.
- **Wstępna walidacja przy przyjęciu** (`AdmissionChecks`, U-05, U-33) daje wynik w czasie żądania: `TOKEN_RANGE` z szacunku tokenów (`warning` w odległości ≤ 15 % od 300 i 800), `LANGUAGE_PL`, `ENCODING` (U+FFFD, znaki sterujące), `LICENSE_DECLARED` (brak → `warning`), `MANUAL_REVIEW` (`pending` do decyzji administratora). Duplikaty odrzuca serwis przed zapisem. Wiążąco liczbę tokenów sprawdza etap VALIDATE.
- **Szacunek tokenów** (`TokenEstimator`) przybliża token spaCy bez znaków białych, tak jak liczy go `detector_features`. Pomiar na 1000 losowych tekstach korpusu Śmigiel (15.12.2026): mediana błędu 0, 95 % tekstów z błędem ≤ 5,6 %, maksymalnie 31,7 %; żaden tekst z zakresu 300–800 wg spaCy nie dostał `failed` i żaden spoza zakresu nie dostał `passed`. Powtórzenie: `python scripts/spacy_token_counts.py --data …/data.tsv --out /tmp/token-counts.jsonl`, potem `./mvnw test -Dtest=TokenEstimateMeasurement -Dtoken.counts=/tmp/token-counts.jsonl` (plik zawiera teksty korpusu, więc trzymaj go poza repozytorium).
- **Wykrywanie języka** (`detector.admin.language.LinguaLanguageDetector`, biblioteka Lingua 1.2.2) za portem `LanguageDetector`: polski, angielski, niemiecki, czeski, słowacki, rosyjski i ukraiński w trybie niskiej dokładności. Na tych samych 1000 tekstach: 999 rozpoznanych jako polskie z pewnością ≥ 0,8, 2,7 ms na tekst, +7 MB sterty po wczytaniu modeli; jar ma ok. 77 MB.

## Próbki, przegląd stanu i dziennik audytu na bazie (R03)

Realizacje portów P03 w `persistence.adminui` przechodzą te same testy kontraktu co atrapy (`*AdapterContractTest` dziedziczą po `application.port.contract.*`). Działają w każdym profilu poza `fake`.

- **Przyjęcie próbki** (rys. 22): jedna transakcja — `core.sample` (`pending`, `group_id = id`, `split_bucket` z `text_sha256`), `sample_text`, siedem wierszy `sample_check` z `AdmissionChecks` i wpis `SAMPLE_ADDED` w audycie (bez tekstu, z `text_sha256`). Duplikat tekstu, także próbki odrzuconej, daje 422 `text:DUPLICATE` z linkiem `/samples/{id}`; wyścig dwóch równoległych zapisów rozstrzyga ograniczenie `sample_text_sha256_key`. Nieznana albo nieaktywna domena: `domain:UNKNOWN`.
- **Import** (`SamplePort.importFile`): plik **JSON Lines** w UTF-8, jeden obiekt na wiersz z polami `text` (wymagane), `domain`, `license`, `sourceRef`, `note`; puste wiersze są pomijane, BOM na początku jest dozwolony. Plik nie w UTF-8 → `file:UNREADABLE`. Rekordy z błędem trafiają do raportu z kodem: `EXACT_DUPLICATE` albo `TEST_SET_DUPLICATE` (z id istniejącej próbki), `INVALID_RECORD` (nie obiekt JSON), kod walidacji pola (`REQUIRED`, `INVALID`, `UNKNOWN`…). Każdy rekord to osobna transakcja; podsumowanie w audycie jako `SAMPLES_IMPORTED`.
- **Decyzje** (`approve`, `reject`, `bulk`): blokada wiersza (`SELECT … FOR UPDATE`), tylko próbki `pending`; kontrola `MANUAL_REVIEW` dostaje wynik `manual` z powodem odrzucenia. Akcja zbiorcza wykonuje każdą próbkę w osobnej transakcji i zwraca `NOT_FOUND` albo `NOT_PENDING` dla pozostałych.
- **Przegląd stanu** (tab. 30): karta championa z ostatniej promocji `DONE` i raportu ewaluacji (metryki `roc_auc`, `fpr_at_ai_min`, `ai_min` z `evaluation_metric`, wycinek `ALL`), licznik nowych próbek z zapytania etapu IV, aktywne uruchomienie z etykietą etapu i 10 ostatnich wpisów audytu. Alerty: `NO_CHAMPION`, `CHAMPION_REPORT_MISSING`, `PENDING_SAMPLES`, `AWAITING_DECISION`, `FAILED_CHUNKS`, `RUNNABLE_TOO_LONG` (`batch.runnable_max_minutes`), `ALIAS_MISMATCH`. Wersja stanu to dodatni skrót SHA-256 treści widoku, więc odpowiedź 204 oznacza brak jakiejkolwiek zmiany.
- **Dziennik audytu**: filtry po aktorze (zalogowany administrator albo „system”), akcji i dacie (całe doby czasu polskiego); cel wpisu jako `typ:id`.
- **Aktor** (`application.audit.CurrentActor`): realizacja z kontekstu Spring Security (`detector.admin.security`) —
  zalogowany administrator; bez uwierzytelnienia puste `created_by`, `reviewed_by` i `actor_user_id` (system).

## Integracja z AWS (`detector.aws.*`)

Porty w `detector.admin.application.port`, adaptery w `detector.admin.aws`:

| Port | Adapter AWS | Do czego |
|---|---|---|
| `BatchJobPort` | `AwsBatchJobAdapter` | zlecanie i przerywanie jobów na kolejkach `spot`/`ondemand` |
| `ArtifactStorePort` | `S3ArtifactStoreAdapter` | zapis tylko do `runs/` i `datasets/` (w `datasets/` z `If-None-Match`), odczyt artefaktów |
| `ChampionAliasPort` | `LambdaChampionAliasAdapter` | para championa (wersja, obraz, `MODEL_URI`, `MODEL_SHA256`) z aliasu `champion` |
| `ChampionStatePort` | `ChampionStateAdapter` (`detector.admin.persistence`, PostgreSQL) | champion zapisany w rejestrze modeli |
| `InferenceReleasePort` | `LambdaReleaseClient` | procedura wydania: `promote`, `rollback` (ADR-0023, ADR-0025) |

**`detector.aws.enabled`** (zmienna `DETECTOR_AWS_ENABLED`), domyślnie `false`: zamiast klientów AWS działa `AwsDisabledAdapter` — aplikacja startuje bez poświadczeń, a każda operacja AWS kończy się `AwsDisabledException`. `true`: klienci SDK z domyślnym łańcuchem poświadczeń (EC2 — rola instancji; lokalnie — poświadczenia z `aws login` lub zmiennych `AWS_*`). Pozostałe ustawienia (bucket, funkcja, alias, kolejki, limit czasu wywołań) — `application.yaml`.

**Uzgadnianie aliasu (zasada P7).** Po starcie `ChampionAliasReconciler` porównuje alias `champion` z rejestrem modeli. Wynik: komponent `championAlias` w `GET /actuator/health` — `UP` (zgodne), `OUT_OF_SYNC` (rozjazd; HTTP nadal 200 — wymaga decyzji człowieka, nie restartu) albo `UNKNOWN` (AWS wyłączony/niedostępny, pusty rejestr). Rozjazd daje też zdarzenie `event=champion_alias_mismatch` w logu JSON. Aliasu nic tu nie zmienia.

**Procedura wydania (`LambdaReleaseClient`, ADR-0023, ADR-0025)** — jedyna implementacja wydań; `scripts/deploy_inference.py --version N` zostaje tylko jako awaryjny rollback (ADR-0029).

| Rodzaj | Obraz | Model | Kroki |
|---|---|---|---|
| `promote(PromoteRequest)` | championa | challengera | alias + `RevisionId` → `$LATEST`: obraz championa (jeśli inny) i `MODEL_URI`/`MODEL_SHA256`, pozostałe zmienne bez zmian → `PublishVersion` (`CodeSha256`, `RevisionId`) → rozgrzanie i test dymny na wersji → `UpdateAlias` z `RevisionId` → tag `champion-N` w ECR |
| `rollback(N)` | wersji N | wersji N | test dymny na wersji N → `UpdateAlias` z `RevisionId` → tag `champion-N` |
| `releaseCode(tag)` (#57) | `<repozytorium championa>:<tag>` (sprawdzony w ECR) | championa | jak `promote` |
| `releaseConfig()` (#57) | championa | championa | jak `promote`; nowa wersja niesie konfigurację `$LATEST` zmienioną przez Terraform |

Konflikt `RevisionId` (ktoś zmienił funkcję lub alias w trakcie) → `ReleaseConflictException`; nieudany test dymny → `SmokeTestFailedException`; w obu przypadkach alias bez zmian. Test dymny = te same sprawdzenia co skrypt (3 oceny tekstu kontrolnego, pusty tekst → 400). Wywołanie trwa do kilku minut (zimny start) — uruchamiać poza wątkiem żądania HTTP. Wynik zapisuje w rejestrze wywołujący (pipeline, R02).

**Wydania z panelu (#57, ADR-0029).** Strona **Wydania** (`/admin/releases`): tag obrazu z podsumowania `deploy.yml` → „Wydaj kod”; po zmianie konfiguracji funkcji w Terraform → „Wydaj konfigurację”. `InferenceReleaseService` zakłada wydanie w `ml.inference_release` (V9; unikalny indeks — jedno RUNNING naraz, kolejne → 409) i wykonuje procedurę w jednym wątku `inference-release`; tabela odświeża się przez htmx, dopóki wydanie trwa. Każda zmiana stanu ma wpis w dzienniku audytu (`INFERENCE_RELEASE_STARTED`, `…_SUCCEEDED`, `…_FAILED`). Wydanie RUNNING po restarcie aplikacji jest zamykane jako przerwane (alias zmienia się atomowo, więc stan sprawdza się w aliasie). Trwające wydanie blokuje wieczorne zatrzymanie instancji.

Logi: JSON (ECS), w profilu `local` zwykły tekst. Uprawnienia IAM: `infra/terraform/envs/dev/admin_api.tf`.

## Konsument logu ocen i retencja (R07, `detector.admin.events`, `detector.admin.maintenance`)

**Konsument `inference-log`** (`InferenceLogConsumer`, `detector.events.inference-log.*`). Jeden wątek odbiera wiadomości z SQS long pollingiem (do 10 naraz, 20 s), sprawdza je według kontraktu `inference-log.v1` (`InferenceLogParser`: pola i wzorce schematu oraz niezmienniki, w tym nazwy i liczba cech z `core.feature_schema`), zapisuje do `obs.inference_log` i dopiero wtedy usuwa z kolejki. Ponowne dostarczenie tej samej wiadomości odrzuca klucz główny `(created_at, request_id)`. Do bazy trafiają tylko pola kontraktu, więc dodatkowe pole wiadomości nie ma jak się zapisać (ADR-0006). Wiadomość niezgodna z kontraktem albo odrzucona przez ograniczenia tabeli zostaje w kolejce i po 5 odbiorach trafia do DLQ z alarmem; w logu jest zdarzenie `event=inference_log_message_invalid` z identyfikatorem wiadomości i powodem, nigdy z treścią. Przy niedostępnej kolejce albo bazie konsument czeka `error-backoff` i ponawia. Adres kolejki ustala `GetQueueUrl` z nazwy w `application.yaml`, więc brak uprawnień nie blokuje startu.

**Retencja (UC-S2)** (`RetentionMaintenance`, `detector.maintenance.retention.*`), przy starcie i raz na dobę o 12:00 czasu polskiego, czyli w godzinach pracy instancji (ADR-0024):

1. W jednej transakcji agregaty `obs.drift_weekly_summary` dla tygodni z partycji, które zaraz znikną, a potem `obs.maintain_partitions()`: partycje na dwa miesiące do przodu i usunięcie partycji starszych niż 90 dni. Agregaty liczymy tylko przed usunięciem danych, bo monitoring dryfu jest poza prototypem (U-17); `feature_psi` zostaje puste.
2. Usunięcie `ml.job_event` starszych niż 30 dni.

Każdy krok jest idempotentny: po błędzie (`event=retention_failed`) następny przebieg nadrabia zaległości.

Oba moduły są domyślnie wyłączone. Na EC2 włączają je `DETECTOR_EVENTS_INFERENCE_LOG_ENABLED=true` i `DETECTOR_MAINTENANCE_RETENTION_ENABLED=true` w `deploy/docker-compose.ec2.yml`; konsument wymaga też `DETECTOR_AWS_ENABLED=true` i uprawnienia `ConsumeInferenceLog` roli instancji.

## Baza danych (R02)

PostgreSQL 16 ze schematami `core` (próbki, cechy, użytkownicy, audyt, ustawienia), `ml` (uruchomienia, snapshoty,
modele, ewaluacja, promocje) i `obs` (log ocen w partycjach miesięcznych, agregaty driftu) — etap IV, rozdz. 7.

**Role** (etap IV, tab. 29) zakłada [`db/init/01-roles.sh`](db/init/01-roles.sh) przy pierwszym starcie bazy
z pustym wolumenem; ten sam skrypt montuje `docker-compose.yml` i konfiguracja testów.

| Rola | Używa | Uprawnienia |
|---|---|---|
| `tai_owner` | — (`NOLOGIN`) | właściciel bazy, schematów i wszystkich obiektów |
| `tai_migrator` | Flyway, osobne połączenie | członek `tai_owner`; migracje po `SET ROLE tai_owner` |
| `tai_app` | aplikacja (Hikari, 10 połączeń) | DML bez DDL; `core.audit_log` i `ml.dataset_snapshot_member` tylko INSERT; w `ml.prompt_template` UPDATE tylko kolumny `active`; EXECUTE na `obs.maintain_partitions()` |
| `tai_readonly` | analizy przez SSM | SELECT na `ml` i `obs`; w `core` bez `sample_text` i `app_user` |

**Migracje** `src/main/resources/db/migration/V<n>__<opis>.sql`: V1 schematy i uprawnienia, V2 użytkownicy, ustawienia
i audyt, V3 próbki i cechy, V4 generatory, szablony i pochodzenie, V5 uruchomienia, V6 snapshoty, modele, ewaluacja
i promocje, V7 `obs` z partycjami, V8 dane słownikowe. Schemat tworzy wyłącznie Flyway (`ddl-auto: validate`).
Przyjętej migracji nie edytujemy — zmiana to nowa migracja.

**Niezmienniki pilnuje baza** (etap IV, D7, tab. 23): jedno aktywne uruchomienie, jeden champion, jedna trwająca
promocja, jeden aktualny zbiór testowy (częściowe indeksy unikalne), długość i skończoność wektora cech, unikalny
hash tekstu, spójność stanów końcowych. Każde ograniczenie ma test w `src/test/java/detector/admin/persistence/`.

**Realizacje portów admin-ui (P09, `detector.admin.persistence.adminui`, `@Profile("!fake")`).**
`ModelAdapter` (`ModelPort`): rejestr z okresami championa (z `ml.model_promotion`) i metrykami ostatniego raportu,
raport z bazy (bramki z `evaluation_report.gates`, metryki i przekroje z `evaluation_metric`, zbiory z
`dataset_snapshot`); polecenia w kolejności atrapy, wiersz `ml.model_promotion` w stanie `RUNNING` z kluczem
idempotencji, wpis `core.audit_log` i zdarzenie `PromotionRequested` dla usługi promocji (R08); wiersz `RUNNING` jest
outboxem, który R08 podejmuje też przy starcie. Powtórka z tym samym kluczem porównuje tylko rodzaj i wersję docelową.
Krzywe kalibracji, macierze pomyłek i ważność cech czyta `S3EvaluationReports` (`EvaluationReportPort`, S8) z
niezmiennego raportu `evaluation-report.v1` pod adresem z `evaluation_report.report_s3_uri`: tylko `GetObject` przez
`ArtifactStorePort`, limit 1 MB, cache po wersji bez unieważniania (raport wersji się nie zmienia). Brak raportu, błąd
S3 albo plik niezgodny z kontraktem — sekcje puste i zdarzenie `evaluation_report_skipped` w logu (bez treści). `CatalogAdapter` (`CatalogPort`): `ml.llm_catalog` z liczbą próbek z `core.sample_lineage`. Testy:
abstrakcyjne `…PortContractTest` z P03 na Testcontainers (transakcja otwierana ręcznie — metody klasy bazowej nie
dostają transakcji testu Springa) i testy mapowania.

**Partycje logu ocen.** `obs.maintain_partitions(p_today, p_retention_days, p_months_ahead)` tworzy bieżący miesiąc
i dwa kolejne oraz usuwa partycje w całości starsze niż 90 dni (D6). Granice partycji są w UTC. Wywołuje ją
maintenance (R07) przy starcie i raz na dobę, po policzeniu agregatów tygodniowych; migracja V7 tworzy pierwsze
partycje.

**Dane słownikowe (V8).** Schemat cech v2 (38 nazw; zgodność z `packages/features` sprawdza
`packages/features/tests/test_feature_schema_seed.py`), ustawienia domyślne z decyzji etapu IV i ADR oraz
**tymczasowa lista domen** (`publicystyka`, `literatura`, `nauka`, `blog`, `forum`, `urzedowy`). Lista domen nie
wynika z żadnego dokumentu; gdy zespół ją ustali, zmieniamy ją nową migracją (nowe kody dodajemy, zbędne oznaczamy
`active = false`, bo mogą na nie wskazywać próbki).

**Identyfikator próbki.** `core.sample.id` jest `GENERATED BY DEFAULT`, a nie `ALWAYS`: próbka ludzka jest korzeniem
swojej grupy (`group_id = id`), więc aplikacja pobiera id z sekwencji przed `INSERT`.

## Konfiguracja

Połączenie z bazą wyłącznie ze zmiennych środowiskowych (lokalnie `.env` według `.env.example`, na EC2 parametry SSM).
Żadnych haseł w repo (AGENTS.md, zasada 2).

| Zmienna | Domyślnie | Znaczenie |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/detector` | adres bazy |
| `DB_USER`, `DB_PASSWORD` | `tai_app` | połączenie aplikacji |
| `DB_MIGRATOR_USER`, `DB_MIGRATOR_PASSWORD` | `tai_migrator` | połączenie Flyway |

W `docker-compose.yml` hasła ról pochodzą z `TAI_*_PASSWORD`, a superużytkownik `postgres` (`DB_SUPERUSER_PASSWORD`)
służy tylko do inicjalizacji. Wolumen bazy sprzed R02 nie ma ról — usuń go raz: `docker compose down -v`.
