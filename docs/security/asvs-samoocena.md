# Samoocena bezpieczeństwa paneli — OWASP ASVS 5.0, poziom 1

- **Data i stan kodu:** 29.12.2026, `main` a2e6d80.
- **Zakres:** rozdziały V3 (frontend), V6 (uwierzytelnianie), V7 (sesje) i V8 (autoryzacja), wymagania poziomu 1 z [OWASP ASVS 5.0.0](https://github.com/OWASP/ASVS/tree/master/5.0) (razem 31). Panel administratora: `services/admin-api` za bramą `services/admin-gateway`. Panel klienta (`services/web`) ma tylko V3, bo nie ma kont ani sesji.
- **To samoocena autorów, a nie audyt ani potwierdzenie zgodności z ASVS.** Pozostałych rozdziałów (m.in. V1, V2, V4, V5, V11–V16) nie ocenialiśmy.
- **Statusy:** „spełnione” tylko z dowodem w pliku lub teście; „częściowo” i „niespełnione” mają opis luki w sekcji [Luki](#luki); „nie dotyczy” ma powód. Treść wymagań jest skrócona, wiąże oryginał.

| Status | Liczba |
| --- | --- |
| spełnione | 23 |
| częściowo | 2 |
| niespełnione | 4 |
| nie dotyczy | 2 |

Skróty ścieżek: `api/` = `services/admin-api/src/main/java/detector/admin/`, `api-test/` = `services/admin-api/src/test/java/detector/admin/`, `gw/` = `services/admin-gateway/`, `shared/` = `packages/worker-shared/`.

## V3. Bezpieczeństwo frontendu

| Nr | Wymaganie (skrót) | Status | Dowód |
| --- | --- | --- | --- |
| V3.2.1 | Przeglądarka nie zinterpretuje odpowiedzi w złym kontekście | spełnione | `nosniff` i CSP `default-src 'none'` na każdej odpowiedzi: `api-test/web/http/HttpFiltersTest` (`setsSecurityHeadersAndNoStore`), `shared/test/security-policy.test.ts`. Wgrany plik próbek nie jest nigdzie zwracany (`api/application/port/Upload.java`) |
| V3.2.2 | Tekst wyświetlany bez interpretacji jako HTML | spełnione | Panel administratora (JTE): `api-test/web/overview/OverviewControllerTest`, `api-test/web/audit/AuditControllerTest`. Panel klienta (Hono JSX): tekst wraca do pola formularza z zamienionymi znakami `<` i `&`, `services/web/test/analyze.test.ts`. htmx bez `eval` i skryptów z odpowiedzi: `api-test/web/WebPagesTest` (`htmxIsHardened`) |
| V3.3.1 | Ciasteczka z `Secure` i prefiksem `__Host-` albo `__Secure-` | częściowo | `Secure` jest: `api-test/security/SecurityIntegrationTest` (`sessionCookieIsHttpOnlySecureAndStrict`). Prefiksu brak ([L1](#luki)). Panel klienta nie ustawia ciasteczek |
| V3.4.1 | HSTS co najmniej rok na wszystkich odpowiedziach | spełnione | `max-age=31536000` w `shared/src/security-policy.ts`; brama dodaje go do odpowiedzi admin-api: `gw/test/gateway.test.ts` („keeps admin-api security headers and fills in the missing ones”) |
| V3.4.2 | CORS: stała wartość albo lista dozwolonych źródeł | spełnione | Żaden komponent nie wysyła `Access-Control-Allow-Origin`; API usługi oceny bez CORS: `infra/terraform/envs/dev/inference.tf` |
| V3.5.1 | Ochrona przed CSRF | spełnione | Polecenie zalogowanego administratora bez tokenu → 403: `api-test/security/SessionLifecycleTest`; logowanie bez tokenu: `api-test/security/SecurityIntegrationTest` (`loginWithoutValidCsrfTokenIsRejected`). Dodatkowo `SameSite=Strict`. Panel klienta nie ma sesji ani operacji w imieniu użytkownika |
| V3.5.2 | Bez obejścia mechanizmu preflight | nie dotyczy | Ochrona nie opiera się na preflight, tylko na tokenie CSRF (V3.5.1) |
| V3.5.3 | Operacje wrażliwe nie przez GET | spełnione | Zmiany stanu tylko w `@PostMapping`: `api/web/release/ReleasesController.java`; `POST /logout` i `POST /login` w `api/security/SecurityConfiguration.java` |

## V6. Uwierzytelnianie

| Nr | Wymaganie (skrót) | Status | Dowód |
| --- | --- | --- | --- |
| V6.1.1 | Udokumentowana ochrona przed zgadywaniem haseł i złośliwą blokadą kont | spełnione | `services/admin-api/README.md` („Bezpieczeństwo”), ADR-0027 pkt 3. Blokada dotyczy pary (login, IP), więc ktoś z innego adresu nie zablokuje administratora |
| V6.2.1 | Hasło co najmniej 8 znaków (zalecane 15) | spełnione | Minimum 12: `api/security/AdminAccounts.java`; `SecurityIntegrationTest` (`commandRejectsBadInput`) |
| V6.2.2 | Użytkownik może zmienić hasło | niespełnione | Tylko polecenie na serwerze ([L2](#luki)) |
| V6.2.3 | Zmiana hasła wymaga hasła bieżącego i nowego | niespełnione | `set-password` nie pyta o bieżące ([L2](#luki)) |
| V6.2.4 | Hasło sprawdzane na liście najpopularniejszych | niespełnione | Brak sprawdzenia ([L3](#luki)) |
| V6.2.5 | Bez reguł składu hasła | spełnione | Sprawdzana jest tylko długość: `AdminAccounts.validate` |
| V6.2.6 | Pole hasła `type=password` | spełnione | `WebPagesTest` (`loginFormMatchesSpringSecurityDefaults`) |
| V6.2.7 | Wklejanie i menedżery haseł dozwolone | spełnione | `autocomplete="current-password"`: `WebPagesTest` (jw.). `static/assets/admin.js` nie obsługuje zdarzenia wklejania |
| V6.2.8 | Hasło sprawdzane dokładnie tak, jak je podano | spełnione | `api-test/security/SessionLifecycleTest` (hasło z dodatkową spacją jest odrzucane); za długie hasło jest odrzucane, nie obcinane: `SecurityIntegrationTest` (`overlongInputIsRejectedBeforeHashing`) |
| V6.3.1 | Ochrona przed zgadywaniem działa zgodnie z dokumentacją | spełnione | 5 prób / 15 min: `SecurityIntegrationTest` (`fiveFailuresLockThePairEvenForTheRightPassword`); 5 prób / 60 s na bramie: `gw/test/gateway.test.ts` („allows 5 POST /login per minute per IP…”) |
| V6.3.2 | Brak kont domyślnych | spełnione | Migracje nie zakładają kont. Konto `admin` powstaje tylko w profilach `local` i `demo`, z losowym hasłem: `api/security/LocalAdminSeeder.java`, `api/security/DemoLogin.java` |
| V6.4.1 | Hasło początkowe losowe, krótko ważne, jednorazowe | niespełnione | Hasło początkowe wpisuje operator, a system nie wymusza zmiany ([L2](#luki)) |
| V6.4.2 | Bez podpowiedzi i pytań pomocniczych | spełnione | Formularz ma tylko login i hasło: `services/admin-api/src/main/jte/login.jte` |

## V7. Sesje

| Nr | Wymaganie (skrót) | Status | Dowód |
| --- | --- | --- | --- |
| V7.2.1 | Sesję sprawdza zaufany serwer | spełnione | Sesja w pamięci admin-api: `SessionLifecycleTest` |
| V7.2.2 | Tokeny sesji generowane dynamicznie | spełnione | Nowy identyfikator dla każdej sesji: `SessionLifecycleTest` |
| V7.2.3 | Token unikalny, z CSPRNG, co najmniej 128 bitów | spełnione | 32 znaki szesnastkowe: `SessionLifecycleTest`. Generator to domyślny `SecureRandom` Tomcata; konfiguracja go nie zmienia (`services/admin-api/src/main/resources/application.yaml`) |
| V7.2.4 | Nowy token po zalogowaniu, stary unieważniony | spełnione | `SessionLifecycleTest` (`loginReplacesTheSessionIdAndLogoutEndsItOnTheServer`) |
| V7.4.1 | Po wylogowaniu i wygaśnięciu sesji nie da się użyć | spełnione | Wylogowanie: `SessionLifecycleTest`. Wygaśnięcie po 30 min bezczynności: ustawienie w `application.yaml`, a nieważny identyfikator prowadzi do logowania (`SecurityIntegrationTest`, `expiredSessionShowsExpiryMessage`). Samego upływu 30 minut nie testujemy. Otwarta karta z odświeżaniem przedłuża sesję ([L4](#luki)) |
| V7.4.2 | Wyłączenie konta kończy jego sesje | częściowo | Wyłączone konto się nie zaloguje: `SecurityIntegrationTest` (`disabledAccountCannotLogInAndLooksLikeAWrongPassword`). Trwająca sesja działa dalej ([L4](#luki)) |

## V8. Autoryzacja

| Nr | Wymaganie (skrót) | Status | Dowód |
| --- | --- | --- | --- |
| V8.1.1 | Udokumentowane reguły dostępu | spełnione | Jedna rola `ADMIN`, lista ścieżek publicznych: `services/admin-api/README.md` („Bezpieczeństwo”) |
| V8.2.1 | Funkcje tylko dla uprawnionych | spełnione | `anyRequest().hasRole(ADMIN)`: `api/security/SecurityConfiguration.java`; `SecurityIntegrationTest` (`pagesRequireLoginAndHtmxGetsRefreshInsteadOfRedirect`) |
| V8.2.2 | Dostęp do danych według uprawnień do obiektu | nie dotyczy | Każdy administrator ma dostęp do wszystkich danych panelu; nie ma danych należących do jednego użytkownika |
| V8.3.1 | Reguły egzekwowane po stronie serwera | spełnione | Reguły w łańcuchu Spring Security, a nie w JavaScripcie: `SecurityConfiguration.java`; żądania spoza bramy → 403: `api-test/security/GatewayVerifyFilterTest` |

## Luki

| Nr | Wymagania | Opis i skutek | Propozycja | Właściciel |
| --- | --- | --- | --- | --- |
| L1 | V3.3.1 | Ciasteczko nazywa się `JSESSIONID`. Bez prefiksu przeglądarka nie gwarantuje, że ustawił je ten sam host. | Nazwa `__Host-JSESSIONID` w `application.yaml` i `SecurityConfiguration.SESSION_COOKIE`, ścieżka `/`, bez `Domain`. Sprawdzić lokalne demo po HTTP. | M. Deszcz (M08) |
| L2 | V6.2.2, V6.2.3, V6.4.1 | Hasło ustawia osoba z dostępem do serwera, więc zna je ktoś poza właścicielem konta. | Do oddania: właściciel konta sam wpisuje hasło w sesji `create-user` lub `set-password`. Później: strona zmiany hasła i wymuszenie zmiany po założeniu konta (kolumna w `core.app_user`). | M. Deszcz, R. Rubaszek |
| L3 | V6.2.4 | Da się ustawić długie, ale popularne hasło. | Lista z repozytorium (co najmniej 3000 haseł o długości ≥ 12) sprawdzana w `AdminAccounts.validate`. | M. Deszcz |
| L4 | V7.4.2 | Po wyłączeniu konta otwarta sesja działa dalej. Przegląd odpytuje serwer co 10 s i za każdym razem przedłuża sesję, więc przy otwartej karcie trwa ona do wylogowania albo restartu, a nie 30 minut. | Do oddania: po wyłączeniu konta restart kontenera `api` (sesje są w pamięci). Później: sprawdzanie `enabled` przy żądaniu albo rejestr sesji oraz maksymalny czas sesji niezależny od aktywności (V7.3.2, poziom 2). | M. Deszcz |

## Ryzyko przyjęte: brak drugiego składnika logowania

ASVS wymaga drugiego składnika od poziomu 2 (V6.3.3), więc nie zmienia on wyniku tej tabeli. Decyzja S15 (29.12.2026): **nie wprowadzamy go przed 12.01.2027**, bo wymaga migracji bazy i zmian w module logowania. Przejęte hasło administratora wystarcza więc do wejścia do panelu.

- **Co ogranicza ryzyko dziś:** limit prób na bramie, blokada (login, IP), hasła od 12 znaków z Argon2id, mała liczba kont, audyt operacji. ADR-0027 opisuje ten wybór i brak Cloudflare Access.
- **Propozycja na później:** klucze dostępu (passkeys, WebAuthn) w Spring Security, z TOTP jako zapasem. Potrzebne: tabela poświadczeń (R. Rubaszek), zmiany w łańcuchu logowania (M. Deszcz), strona rejestracji klucza (P. Stangret), nowy ADR.

## Aktualizacja

Tabelę sprawdza autor zmiany w logowaniu, sesji, nagłówkach albo rolach. Status „spełnione” bez działającego dowodu zmieniamy na „częściowo” lub „niespełnione”.
