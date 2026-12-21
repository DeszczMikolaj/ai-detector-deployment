# Runbook: pokaz prototypu — panel administratora (Z07)

- **Podstawa:** scenariusz demonstracyjny z etapu IV, podrozdz. 2.2 (kroki 1–6, cele C1–C4).
- **Dwa tryby:** **lokalnie na atrapach** (profil `fake,demo`: bez bazy, Dockera i AWS) — działa już dziś; **na dev** — po M06 (wejście przez bramę), M08 (logowanie) i realizacjach portów na bazie.
- **Czasy** w kolumnie „atrapy” zmierzono 17.12.2026 na laptopie, z jarem i domyślnym tempem atrap. Kolumna „dev” opisuje stan docelowy — sprawdź ją w próbie generalnej.
- **Prowadzący pokaz:** P. Stangret (panel). Zmiany w infrastrukturze i konta na dev: M. Deszcz.

## 1. Przygotowanie lokalne (dzień wcześniej)

Wymagania: JDK 21, Git Bash (skrypt CSS), przeglądarka. Z katalogu `services/admin-api`:

```bash
bash scripts/sync-admin-css.sh      # admin.css i fonty; bez tego panel nie ma stylów
./mvnw -DskipTests package          # raz; potem jar startuje bez Mavena i bez sieci
```

Plik do importu (51 poprawnych rekordów, w tym jeden powtórzony, i jeden uszkodzony — raport ma wtedy co pokazać), w Git Bash:

```bash
for i in $(seq 1 50) 1; do
  printf '{"text":"Próbka pokazowa numer %s: krótki tekst napisany ręcznie na potrzeby demonstracji panelu.","domain":"blog","license":"CC-BY-4.0"}\n' "$i"
done > ~/demo.jsonl
echo '{uszkodzony rekord' >> ~/demo.jsonl
```

Plik jest syntetyczny. Nie używaj prawdziwych tekstów klientów ani próbek z korpusu.

## 2. Start

```bash
java -jar target/admin-api-0.1.0-SNAPSHOT.jar --spring.profiles.active=fake,demo --server.address=127.0.0.1
```

Start trwa ok. 6 s. W konsoli szukaj linii `Profil demo: konto admin z hasłem …` — hasło jest nowe przy każdym starcie. Wejdź na **http://localhost:8080/admin** (nie `127.0.0.1`: ciasteczko sesji jest `Secure` i po HTTP przeglądarki przyjmują je na pewno tylko dla `localhost`).

Przed wejściem publiczności: zaloguj się, otwórz Przegląd, ustaw powiększenie 125–150 %, schowaj konsolę z hasłem. Akcje na modelach (promocja, przywrócenie, odrzucenie) są za flagą `admin.models.actions-enabled` (S6): profil `demo` ją włącza, na dev jest wyłączona do czasu usługi promocji (R08) — wtedy kroki 7–9 pokazuj lokalnie. Dane atrap żyją w pamięci — **restart przywraca stan początkowy** (champion `v2`, zarchiwizowany `v1`, 12 próbek, w tym 2 czekające).

## 3. Przebieg

| # | Krok (etap IV, 2.2) | Co zrobić i co pokazać na atrapach | Czas | Co się zmienia na dev |
| --- | --- | --- | --- | --- |
| 1 | **Ocena tekstu (C1)** | Panel klienta to osobny Worker (tor B, `services/web`), nie ten jar. Pokaż go według `services/web/README.md` albo na podglądzie PR. | 3 min | `web.plai-detektor.workers.dev`; telefon i komputer; prawdziwy model |
| 2 | **Logowanie** | `/admin` przekierowuje na `/login`. Wpisz `admin` i hasło z konsoli. | 0,5 min | Adres bramy `admin.plai-detektor.workers.dev`; konto założone wcześniej poleceniem `create-user` |
| 3 | **Próbki (C2): import** | Próbki → „Import z pliku” → `demo.jsonl`. Raport: **52 rekordy, 50 przyjętych, 2 odrzucone** (duplikat z linkiem do istniejącej próbki, uszkodzony rekord). | 1 min | Prawdziwa walidacja: język (Lingua), szacunek tokenów, duplikaty w bazie; domena musi być na liście z bazy. Kontrola długości wymaga co najmniej 300 tokenów — teksty pokazowe z sekcji 1 są na dev za krótkie |
| 4 | **Próbki (C2): decyzje** | Próbki → status „Czeka”. Kliknij numer: szczegóły z boku, **treść widać tylko tutaj**. Zaznacz kilka → „Zatwierdź” → „Wykonaj”, przewiń do góry po podsumowanie. Lista ma 25 próbek na stronę. | 2 min | Bez zmian w obsłudze |
| 5 | **Douczanie (C2)** | Douczanie → trzy warunki startu spełnione → generator Bielik, szablon `rewrite`, kolejka Spot → „Uruchom douczanie”. Etapy zmieniają się same; strony nie trzeba odświeżać. Po **ok. 35 s** „Czeka na decyzję”. | 1,5 min | Pełny przebieg trwa do 3 h (WN-08): **wykonaj go przed pokazem**, na żywo pokaż tylko start i pierwszy etap. Minimum 50 próbek (w atrapach 5) |
| 6 | **Decyzja (C3): raport** | Modele → `v3` (Challenger): bramki G1–G6, przekroje, kalibracja, skład zbioru. Panel niczego nie przelicza — pokazuje raport. | 2 min | Kalibracja, macierze i ważność cech będą puste, dopóki zespół nie wybierze ich źródła (pytanie w #105) |
| 7 | **Decyzja (C3): promocja** | „Promuj v3…”. Najpierw wpisz `3` → błąd przy polu, potem `v3`. Postęp i po **ok. 11 s** „Championem jest teraz model v3”. | 1 min | Wymaga R08. Publikacja wersji, rozgrzanie i test dymny trwają dłużej; potem w szczegółach technicznych wyniku klient widzi nową wersję |
| 8 | **Wycofanie (C3)** | Modele → `v2` → „Przywróć v2…”: ostrzeżenie o rozgrzewaniu, po **ok. 11 s** gotowe. | 1 min | Do 60 s. **Rozgrzej wersję docelową przed pokazem** (ADR-0004, U-22) |
| 9 | **Nieudana procedura** | Modele → `v1` → „Przywróć v1…”. W atrapach zawsze kończy się „Champion bez zmian: model v2” — to celowy przykład, nie awaria. | 0,5 min | Nie wywołuj błędu na dev; pokaż ten krok lokalnie |
| 10a | **Wylogowanie** | Przycisk „Wyloguj” w nagłówku → strona logowania z komunikatem „Wylogowano.”. Na wspólnym laptopie zawsze przed oddaniem stanowiska. | 0,2 min | Bez zmian |
| 10 | **Audyt (C3)** | Audyt: wszystkie kroki pokazu, w tym udana i nieudana procedura. Filtr „Akcja”: `MODEL_PROMOTED`. | 0,5 min | Wpisy mają login zalogowanej osoby (w atrapach `admin.demo`) |
| 11 | **Prywatność (C4)** | Pokaż wynik testu znacznika WN-10: `cd e2e/admin && npx playwright test privacy` (4 testy, ok. 20 s; wymaga Node i `npm ci`, zob. `e2e/admin/README.md`). Uruchom go wcześniej i pokaż wynik. | 1 min | Dodatkowo log w CloudWatch; alerty AWS Budgets pokazuje M. Deszcz |

Razem ok. 14 min z panelem klienta, ok. 11 min bez niego.

## 4. Dev — lista kontrolna przed pokazem

1. Stan `main` wdrożony, `GET /actuator/health` zwraca `UP`.
2. Konto prowadzącego działa. Zakładanie: `infra/terraform/envs/dev/README.md`, sekcja o kontach (`create-user`).
3. Wejście do panelu działa z sieci, w której odbywa się pokaz. Po włączeniu `X-Gateway-Verify` (#101) panel odpowiada **tylko przez bramę** — także przekierowanie portu SSM dostaje 403.
4. **Wieczorne zatrzymanie EC2** rusza od 20:00 (`nightly-stop`). Pokaz wieczorem uzgodnij z M. Deszczem.
5. Pełne uruchomienie douczania zakończone i czeka na decyzję; wersja do przywrócenia rozgrzana.
6. Próba generalna całej tabeli na dev i zapisanie rzeczywistych czasów.

## 5. Plan B

| Objaw | Działanie |
| --- | --- |
| Dev nie odpowiada, 403 albo 503 | Przejdź na lokalny profil demo (sekcja 2) i powiedz, że to dane pokazowe. Jar ma być zbudowany i uruchomiony przed pokazem. |
| Utrata sieci | Lokalne demo działa bez internetu (fonty i skrypty są z własnego hosta). |
| Port 8080 zajęty | Dodaj `--server.port=8090` i wejdź na `http://localhost:8090/admin`. |
| „Zbyt wiele nieudanych prób” | Lokalnie: zrestartuj aplikację i weź nowe hasło. Na dev: odczekaj 15 min albo użyj drugiego konta. |
| Panel bez stylów | Brak `admin.css`: `bash scripts/sync-admin-css.sh`, ponowny build. |
| Atrapy w nieoczekiwanym stanie | Restart (6 s) przywraca dane początkowe. |
| Awaria laptopa | Nagranie ekranu z próby generalnej — przygotuj je dzień wcześniej. |

Po pokazie zatrzymaj aplikację (`Ctrl+C`); dane znikają razem z procesem.
