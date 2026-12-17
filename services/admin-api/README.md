# admin-api

Panel administratora i backend ścieżki administracyjnej: Spring Boot 4.1, Java 21, Maven, szablony JTE (SSR) z htmx,
PostgreSQL 16 z migracjami Flyway (ADR-0011, ADR-0022, ADR-0024).

Stan: szkielet (M01) + klienci AWS i uzgadnianie aliasu championa (#38) + procedura wydania usługi oceny (#36) + porty i widoki admin-ui (P03) + układ panelu, logowanie, nagłówki bezpieczeństwa, przegląd stanu i profil `demo` bez bazy (P05). Bez Spring Security (M08) i widoków P06–P10.

## Uruchomienie

Wymagania: JDK 21 i Docker (Testcontainers i Compose). Mavena nie trzeba instalować: `./mvnw` pobiera wersję
przypiętą w `.mvn/wrapper/maven-wrapper.properties` (na Windowsie `.\mvnw.cmd`).

| Cel | Polecenie (z katalogu `services/admin-api`) |
|---|---|
| Testy + pokrycie (bramka 80 % linii) | `./mvnw verify` → raport w `target/site/jacoco/index.html` |
| Aplikacja z bazą w kontenerze (bez instalowania Postgresa) | `./mvnw spring-boot:test-run` → http://localhost:8080 |
| Jak wyżej, z odświeżaniem szablonów bez restartu | `./mvnw spring-boot:test-run -Dspring-boot.run.profiles=local` |
| Pełny stos jak na EC2 (bez Caddy) | `cp .env.example .env && docker compose up --build` |
| Panel na atrapach **bez Dockera i bazy** (profil `demo`, D5) | `./mvnw spring-boot:run -Dspring-boot.run.profiles=fake,demo` → http://localhost:8080/admin |
| CSS panelu lokalnie (bez Node.js) | `bash scripts/sync-admin-css.sh` → `src/main/resources/static/assets/admin.css` (poza gitem) |
| Sam obraz (kontekst = katalog główny repo) | z katalogu głównego: `docker build -f services/admin-api/Dockerfile -t admin-api .` |

Health check: `GET /actuator/health` (oraz `/actuator/health/liveness`, `/readiness`).

## Układ pakietów

Bazowy pakiet `detector.admin`. Zależności tylko w kierunku `web → application ← (persistence, aws, pipeline)`.

| Pakiet | Zawartość | Właściciel |
|---|---|---|
| `detector.admin.web` | kontrolery, htmx, mapowanie błędów | P. Stangret |
| `detector.admin.application.port` / `.view` / `.fake` | porty, rekordy widoków, atrapy (profil `fake`) | P. Stangret (P03) |
| `detector.admin.persistence`, `.pipeline`, `.events`, `.maintenance` | encje, repozytoria, moduł danych i douczania | R. Rubaszek |
| `detector.admin.aws` | klienci AWS SDK, procedura wydania (ADR-0023) | M. Deszcz (M02) |
| `detector.admin.security` | Spring Security (M08) | M. Deszcz |

Porty admin-ui (P03): `SamplePort`, `RunPort`, `ModelPort`, `OverviewPort`, `CatalogPort`, `AuditPort` w `application.port`, rekordy i wyliczenia widoków w `application.view`. Kontrakt (sygnatury, błędy 404/409/422, polling z `sinceVersion`) — [`docs/design/frontend/porty-i-widoki.md`](../../docs/design/frontend/porty-i-widoki.md). Kierunek zależności pilnuje `ArchitectureTest` (ArchUnit): `view` zależy tylko od JDK, `port` bez Spring Web/JPA/AWS SDK, `web` bez encji i adapterów AWS.

**Profil `fake` (atrapy portów admin-ui, P03)** — dane demonstracyjne w pamięci, bez AWS: `./mvnw spring-boot:test-run -Dspring-boot.run.profiles=fake` (baza z Testcontainers; bez bazy: profil `demo`, niżej). Scenariusz demo: próbka → uruchomienie (w generacji jeden fragment pada — „Ponów nieudane fragmenty”; profil `demo` wyłącza ten błąd przez `detector.fake.failing-chunk: false`, bo ponowienia nie ma w UI) → challenger z raportem G1–G6 → promocja (`RUNNING` przez 3 ticki, potem `DONE` — bez kroków pośrednich, review #61) → przywrócenie v2; przywrócenie v1 kończy się `FAILED` z komunikatem testu dymnego (champion bez zmian). Uruchomienie przesuwa się o etap, a procedura wydania o tick co `detector.fake.run-tick-every` odczytów stanu (domyślnie 2, zakres 1–10), więc polling pokazuje zarówno 204, jak i postęp. Import próbek w atrapie: JSON Lines w UTF-8 (`{"text": …, "domain": …, "license": …}`). Te same testy kontraktowe (`…PortContractTest`) obsłużą realizacje R03 i P09.

Szablony: `src/main/jte/`, prekompilowane w buildzie (`jte-maven-plugin`), więc błąd w szablonie przerywa `./mvnw verify`.

## Widoki panelu (P05)

- **Układ:** `layout/page.jte` (nagłówek z oznaczeniem środowiska `detector.ui.environment-label`, nawigacja, region
  toastów), `layout/bare.jte` (logowanie). Wspólne dane stron (`LayoutContext`: teksty, CSRF, nawigacja,
  `request_id`) dokłada `LayoutAdvice`. Teksty wyłącznie z `src/main/resources/messages.properties`.
- **Logowanie:** `GET /login`; formularz `POST /login` z polami `username` i `password` oraz parametry `?error`,
  `?logout`, `?expired` obsługuje Spring Security z M08 (#50). Token CSRF (atrybut `_csrf`) trafia do meta tagów i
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
  repozytoriach R02) i podaje championa z atrap. `demo` bez `fake` zatrzymuje start z komunikatem. Do przeglądu UI
  i przygotowania Z06, nie do wdrożeń.
- **Próbki (P08, A4):** `GET /admin/samples` (kolejka: filtry `status`, `type`, `domain`, `sort`, `page` w URL,
  htmx + historia), szczegóły w szufladzie (`GET /admin/samples/{id}`, htmx) albo na stronie — **treść próbki tylko
  tam**, nigdy w liście, URL, logach ani komunikatach. Dodanie (`/admin/samples/new`, `POST /admin/samples`, 422 przy
  polu, duplikat z linkiem do istniejącej próbki — link budowany z numeru, nie z adresu z portu), decyzje
  (`…/approve`, `…/reject` z powodem z listy R02), akcje zbiorcze (`POST /admin/samples/bulk`, do 100 próbek, raport
  pominiętych). Import JSON Lines (`/admin/samples/import`): ≤ 5 MB (`spring.servlet.multipart`, większy plik → 413
  z komunikatem na stronie), ≤ 1000 rekordów, raport przyjętych i odrzuconych (`EXACT_DUPLICATE`,
  `TEST_SET_DUPLICATE`, `INVALID_RECORD`, kody pól). Liczba tokenów przed VALIDATE podpisana jako szacunek.
- **Uruchomienia (P10 cz. 1, A6):** `/admin/runs/new` — warunki startu z portu (symbol + słowo), generator, szablon
  (`id:wersja`), kolejka spot/on-demand (on-demand wymaga potwierdzenia kosztu), klucz idempotencji w ukrytym polu;
  `POST /admin/runs` → PRG na `/admin/runs/{id}`, 409 przy trwającym uruchomieniu. Strona uruchomienia: etapy z
  bieżącym oznaczonym `aria-current="step"`, fragment co 3 s z wersją stanu (204/200/286), anulowanie z
  potwierdzeniem. Lista jobów Batch i ponowienie porcji — wycięte (lista cięć 1 i 3).
- **Modele (P06 cz. 1, WF-A-09/10):** `GET /admin/models` (rejestr od najnowszego) i `GET /admin/models/{v}` (dane
  modelu i raport champion vs challenger: bramki G1–G6, metryki, przekroje, kalibracja w tabeli, macierze pomyłek,
  ważność cech, dane treningowe). Wszystkie liczby i wyniki bramek z raportu — widok niczego nie przelicza. Wersja w
  ścieżce musi mieć format rejestru (`v2`, `v1.1`), inaczej 404 bez wywołania portu. Wykres kalibracji (SVG) wycięty
  (lista cięć).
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

## Integracja z AWS (`detector.aws.*`)

Porty w `detector.admin.application.port`, adaptery w `detector.admin.aws`:

| Port | Adapter AWS | Do czego |
|---|---|---|
| `BatchJobPort` | `AwsBatchJobAdapter` | zlecanie i przerywanie jobów na kolejkach `spot`/`ondemand` |
| `ArtifactStorePort` | `S3ArtifactStoreAdapter` | zapis tylko do `runs/` i `datasets/` (w `datasets/` z `If-None-Match`), odczyt artefaktów |
| `ChampionAliasPort` | `LambdaChampionAliasAdapter` | para championa (wersja, obraz, `MODEL_URI`, `MODEL_SHA256`) z aliasu `champion` |
| `ChampionStatePort` | `InMemoryChampionState` (do R02) | champion zapisany w rejestrze modeli |
| `InferenceReleasePort` | `LambdaReleaseClient` | procedura wydania: `promote`, `rollback` (ADR-0023, ADR-0025) |

**`detector.aws.enabled`** (zmienna `DETECTOR_AWS_ENABLED`), domyślnie `false`: zamiast klientów AWS działa `AwsDisabledAdapter` — aplikacja startuje bez poświadczeń, a każda operacja AWS kończy się `AwsDisabledException`. `true`: klienci SDK z domyślnym łańcuchem poświadczeń (EC2 — rola instancji; lokalnie — poświadczenia z `aws login` lub zmiennych `AWS_*`). Pozostałe ustawienia (bucket, funkcja, alias, kolejki, limit czasu wywołań) — `application.yaml`.

**Uzgadnianie aliasu (zasada P7).** Po starcie `ChampionAliasReconciler` porównuje alias `champion` z rejestrem modeli. Wynik: komponent `championAlias` w `GET /actuator/health` — `UP` (zgodne), `OUT_OF_SYNC` (rozjazd; HTTP nadal 200 — wymaga decyzji człowieka, nie restartu) albo `UNKNOWN` (AWS wyłączony/niedostępny, pusty rejestr). Rozjazd daje też zdarzenie `event=champion_alias_mismatch` w logu JSON. Aliasu nic tu nie zmienia.

**Procedura wydania (`LambdaReleaseClient`, ADR-0023, ADR-0025)** — jedyna implementacja; `scripts/deploy_inference.py` jest przejściowy (#57).

| Rodzaj | Obraz | Model | Kroki |
|---|---|---|---|
| `promote(PromoteRequest)` | championa | challengera | alias + `RevisionId` → `$LATEST`: obraz championa (jeśli inny) i `MODEL_URI`/`MODEL_SHA256`, pozostałe zmienne bez zmian → `PublishVersion` (`CodeSha256`, `RevisionId`) → rozgrzanie i test dymny na wersji → `UpdateAlias` z `RevisionId` → tag `champion-N` w ECR |
| `rollback(N)` | wersji N | wersji N | test dymny na wersji N → `UpdateAlias` z `RevisionId` → tag `champion-N` |

Konflikt `RevisionId` (ktoś zmienił funkcję lub alias w trakcie) → `ReleaseConflictException`; nieudany test dymny → `SmokeTestFailedException`; w obu przypadkach alias bez zmian. Test dymny = te same sprawdzenia co skrypt (3 oceny tekstu kontrolnego, pusty tekst → 400). Wywołanie trwa do kilku minut (zimny start) — uruchamiać poza wątkiem żądania HTTP. Wynik zapisuje w rejestrze wywołujący (pipeline, R02).

Logi: JSON (ECS), w profilu `local` zwykły tekst. Uprawnienia IAM: `infra/terraform/envs/dev/admin_api.tf`.

## Migracje

`src/main/resources/db/migration/V<n>__<opis>.sql`. Schemat tworzy wyłącznie Flyway (`ddl-auto: validate`).
Przyjętej migracji nie edytujemy — zmiana to nowa migracja.

## Konfiguracja

Połączenie z bazą wyłącznie ze zmiennych `DB_URL`, `DB_USER`, `DB_PASSWORD` (lokalnie `.env`, na EC2 parametry SSM).
Żadnych haseł w repo (AGENTS.md, zasada 2).
