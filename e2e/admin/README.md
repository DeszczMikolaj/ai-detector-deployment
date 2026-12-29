# E2E panelu administratora (Z06)

Playwright i axe-core na spakowanym `admin-api` z profilem `fake,demo`: atrapy portów w pamięci, bez bazy, Dockera,
AWS i sekretów. Pakiet nie należy do usługi — Node jest tu tylko narzędziem testowym.

## Uruchomienie

Wymagania: JDK 21, Node ≥ 24.

```bash
cd services/admin-api && bash scripts/sync-admin-css.sh && ./mvnw -DskipTests package
cd ../../e2e/admin && npm ci && npx playwright install chromium
npm test
```

| Zmienna | Znaczenie |
| --- | --- |
| `appArgs` (opcja testu) | dodatkowe argumenty aplikacji dla pliku albo testu, np. `test.use({ appArgs: ["--admin.models.actions-enabled=false"] })` |
| `E2E_CHANNEL=chrome` | użyj zainstalowanego Chrome zamiast pobierać Chromium Playwrighta |
| `ADMIN_JAR` | ścieżka do innego jara niż `services/admin-api/target/admin-api-*.jar` |
| `JAVA_HOME` | JDK 21; bez niej używane jest `java` z `PATH` |

Po zmianie szablonu, CSS albo kodu Javy trzeba zbudować jar od nowa — testy nie robią tego same.

## Zakres

| Plik | Scenariusze |
| --- | --- |
| `tests/runs.spec.ts` | UC-A5: uruchomienie → etapy → ponowienie nieudanej porcji → decyzja → 286; lista zadań z pollingiem i konfliktem w oknie; on-demand z potwierdzeniem, konflikt 409, anulowanie (też bez JS) |
| `tests/releases.spec.ts` | widok „Wydania” (#113): zły tag obrazu → 422 przy polu, bez wydania |
| `tests/models.spec.ts` | UC-A8: promocja z wpisaniem wersji → postęp → 286, konflikt championa; UC-A9: przywrócenie z ostrzeżeniem i FAILED („Champion bez zmian”); odrzucenie z powodem |
| `tests/samples.spec.ts` | dodanie, duplikat 422 z linkiem, decyzje, akcja zbiorcza, import JSON Lines, plik > 5 MB |
| `tests/panel.spec.ts` | axe na każdej stronie i stronach błędów, polling przeglądu, filtr audytu, układ przy 1280/768/320 px, klawiatura |
| `tests/login.spec.ts` | logowanie, powrót na żądaną stronę, blokada po 5 próbach, wygasła sesja, zły CSRF, wylogowanie (też bez JS) |
| `tests/flags.spec.ts` | akcje na modelach (`admin.models.actions-enabled=false`, S6) i ponowienie porcji (`admin.runs.chunk-retry-enabled=false`, S14): brak przycisków, 404 na adresach akcji |
| `tests/privacy.spec.ts` | znacznik WN-10 dla próbek, nagłówki bezpieczeństwa i `no-store`, testy kontrolne strażników |

Formularze krytyczne (uruchomienie, promocja, przywrócenie, odrzucenie, próbki) mają też warianty bez JavaScriptu.

## Zasady

- **Każdy test ma własną aplikację** (`src/app.ts`): port wybiera system, stan atrap i log są osobne. Testy są
  niezależne i biegną równolegle (2 procesy).
- **Strażnicy w każdym teście** (`src/fixtures.ts`): naruszenie CSP, wyjątek JavaScriptu albo niepobrany font, styl
  lub skrypt oblewa test. Po każdej podmianie htmx wywołaj `expectAccessible(page, "opis stanu")`.
- Bez ponowień (`retries: 0`) — test niestabilny to błąd do naprawienia.
- `--detector.fake.run-tick-every=1`: każdy odczyt stanu przesuwa atrapę o krok, więc scenariusze trwają sekundy.
- Logi aplikacji i ślady Playwrighta: `.e2e/` (poza gitem); w CI artefakt tylko przy błędzie.
