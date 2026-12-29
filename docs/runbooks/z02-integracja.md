# Runbook Z02: połączenie panelu klienta z usługą oceny

Procedura dla P. Stangreta (Cloudflare, GitHub) i M. Deszcza (AWS). Kończy się kamieniem KM-B: ocena tekstu w kontrakcie 1.1 przez publiczny panel i test znacznika WN-10. Sekrety ustawia człowiek; żadna wartość nie trafia do czatu, issue, PR ani pliku.

Powiązane: `docs/runbooks/cloudflare.md` (krok 7: skąd sekret i jak go rotować), `infra/terraform/envs/dev/README.md` (krok 5: sprawdzenie usługi oceny), ADR-0022, ADR-0027.

**Powłoka:** polecenia `aws` uruchamiaj w AWS CloudShell. Git Bash na Windows zamienia ścieżki typu `/ai-text-detector/…` na ścieżki dysku; jeśli musisz go użyć, poprzedź polecenie `MSYS_NO_PATHCONV=1`.

## Stan 22.12.2026

Kroki 1 i 2 są zrobione: produkcja ocenia teksty prawdziwą usługą (sprawdzone 22.12, model v1 bez kalibracji). Zostają krok 3 (WN-10 na całej ścieżce), krok 5 i odhaczenie KM-B. Krok 1 zostaje w runbooku na wypadek rotacji sekretu albo odtworzenia Workera.

## 0. Warunki wejścia

| Warunek | Jak sprawdzić | Kto |
| --- | --- | --- |
| P11–P13 i Z04 są w `main` | `git fetch origin && git ls-tree -r --name-only origin/main services/web/src` pokazuje `evaluation/client.ts` i `views/error-action.ts` | Piotr |
| Produkcja ma ten kod | ostatni przebieg `web` na `main` jest zielony, razem z jobem „Wdrożenie produkcyjne” | Piotr |
| Usługa oceny 1.1 działa na dev (M04, M07) | ostatni `Deploy` na `main` jest zielony, razem z krokiem „Test publicznego endpointu” | Mikołaj |
| Testy dymne są zielone | `web-smoke` na `main` (po wdrożeniu nie wywołuje usługi oceny) | Piotr |

**Uwaga na pierwszy warunek.** PR zmergowany do gałęzi, która sama już trafiła do `main`, nie trafia do `main`. Tak stało się z #92. Sprawdzaj drzewo, a nie status PR.

## 1. Adres i sekret

1. Mikołaj podaje adres usługi. To nie jest sekret:

   ```bash
   cd infra/terraform/envs/dev && terraform output -raw evaluate_url
   ```

   Adres musi zaczynać się od `https://` i kończyć na `/evaluate`. Adres bez `https://` Worker odrzuci i dalej będzie odpowiadał 503.

2. Mikołaj odczytuje sekret i przekazuje go Piotrowi przez menedżer haseł, nie czatem:

   ```bash
   aws ssm get-parameter --name /ai-text-detector/inference/origin-verify --with-decryption --query Parameter.Value --output text | head -n 1
   ```

   `head -n 1` jest ważne: podczas rotacji parametr ma dwie wartości w osobnych liniach, a Worker wysyła jedną.

3. Piotr ustawia oba sekrety. Wrangler pyta o wartość w prompcie:

   ```bash
   cd services/web
   npx wrangler login          # raz na komputer
   npx wrangler secret put EVALUATE_URL
   npx wrangler secret put ORIGIN_VERIFY_SECRET
   npx wrangler secret list    # pokazuje tylko nazwy
   ```

   `secret put` od razu wdraża nową wersję z sekretem.

**Gdy `secret put` odmawia** z komunikatem „the latest version of your Worker isn't currently deployed”: najnowszą wersją jest podgląd jakiegoś PR (`versions upload`). Nie wdrażaj go. Uruchom ponownie `web` na `main` (Actions → **web** → **Run workflow** → `main`), zatwierdź wdrożenie i powtórz `secret put`, zanim ktoś wypchnie kolejny PR.

**Skutek uboczny:** podglądy PR należą do tego samego Workera, więc od tej chwili też wywołują prawdziwą usługę (`cloudflare.md`, krok 6).

## 2. Pierwsza ocena

```bash
cd services/web && npm ci
E2E_BASE_URL=https://web.plai-detektor.workers.dev E2E_REMOTE_EVAL=1 npm run test:remote
```

Jeśli na komputerze nie ma przeglądarki Playwright, dodaj `E2E_CHANNEL=chrome`. To samo bez terminala: Actions → **web-smoke** → **Run workflow** → zaznacz „Wykonaj jedną ocenę prawdziwą usługą”.

Test wysyła tekst kontrolny z `contracts/inference/smoke-text.txt` ze znacznikiem i wypisuje linię potrzebną w kroku 3:

```text
WN-10: marker=ZNACZNIK-WN10-… request_id=…
```

| Wynik | Przyczyna | Co zrobić |
| --- | --- | --- |
| 503 „Ocena jest chwilowo niedostępna” | brak sekretu albo adres nie jest `https://` | krok 1; w logu Workera `"outcome":"not_configured"` |
| 503 „Usługa oceny jest chwilowo niedostępna” | brak połączenia z bramą API | sprawdź adres; w logu `"outcome":"unreachable"` |
| 502, w logu `"upstream_status":403` | zły sekret | porównaj z pierwszą linią parametru SSM; Lambda czyta sekret przy starcie, więc po zmianie parametru potrzebne jest nowe wydanie |
| 502 z innym statusem | odpowiedź niezgodna z kontraktem 1.1 albo błąd usługi | podaj Mikołajowi `request_id` |
| 504 „Model się uruchamia” | brak odpowiedzi w 28 s | ponów; jeśli się powtarza, sprawdź `Init Duration` w CloudWatch |
| 429 | limit Workera (10/min/IP) albo bramy API | odczekaj minutę |

## 3. Test znacznika WN-10 na całej ścieżce

Znacznik jest syntetyczny. Nie może wystąpić nigdzie poza przeglądarką. `request_id` **musi** wystąpić w każdym miejscu, bo bez tego pusty wynik wyszukiwania niczego nie dowodzi.

Podstaw wartości z kroku 2:

```bash
MARKER='ZNACZNIK-WN10-…'
REQUEST_ID='…'
```

**a) Logi Workera (Piotr).** Panel Cloudflare → Workers & Pages → `web` → **Observability**. Ustaw zakres „ostatnia godzina”.
- filtr po `REQUEST_ID`: są wpisy `request` i `evaluation`, z `char_count`, bez tekstu;
- filtr po `MARKER`: 0 wyników.

**b) CloudWatch usługi oceny (Mikołaj).**

```bash
for P in "$REQUEST_ID" "$MARKER"; do
  echo "== $P"
  aws logs filter-log-events --log-group-name /aws/lambda/ai-text-detector-inference \
    --start-time $(( ($(date +%s) - 3600) * 1000 )) --filter-pattern "\"$P\"" --query 'events[].message' --output text
done
```

Dla `REQUEST_ID` jest wpis `evaluate` z `text_sha256` i liczbami. Dla `MARKER` wynik jest pusty.

**c) Kolejka SQS `inference-log` (Mikołaj).**

```bash
Q=$(aws sqs get-queue-url --queue-name ai-text-detector-inference-log --query QueueUrl --output text)
aws sqs receive-message --queue-url "$Q" --max-number-of-messages 10 --wait-time-seconds 10 --query 'Messages[].Body' --output text > /tmp/q.txt
grep -c "$REQUEST_ID" /tmp/q.txt; grep -c "$MARKER" /tmp/q.txt; rm /tmp/q.txt
```

Oczekiwane: co najmniej 1 i dokładnie 0.
- Nie powtarzaj odczytu więcej niż 3 razy: po 5 odbiorach bez usunięcia wiadomość trafia do DLQ i włącza alarm.
- Pierwsze `grep` może dać 0, gdy w kolejce jest więcej wiadomości albo odebrał ją już konsument admin-api (R07). Wtedy sprawdź bazę (punkt d) albo powtórz test z nowym znacznikiem.
- Kolejka trzyma wiadomości 14 dni.

**d) Baza (Robert, gdy działa konsument R07).** W `obs.inference_log` jest wiersz z `request_id`, a żadna kolumna nie zawiera znacznika.

**e) Przeglądarka.** Adres, ciasteczka, `localStorage` i pamięć podręczną sprawdza automatycznie `e2e/privacy.spec.ts`.

Jeśli znacznik gdziekolwiek wystąpi: wycofaj integrację (niżej), zgłoś miejsce i dopiero potem szukaj przyczyny.

## 4. Testy po wdrożeniu

`web-smoke` uruchamia się sam po każdym udanym przebiegu `web` na `main` oraz co 6 godzin i nie wywołuje usługi oceny: sprawdza strony, nagłówki, zasoby, 404 i odrzucenie pustego tekstu.

Jedną ocenę prawdziwą usługą wykonuje tylko ręczne uruchomienie: Actions → **web-smoke** → **Run workflow** → zaznacz „Wykonaj jedną ocenę prawdziwą usługą”. Test wysyła wtedy dokładnie jedno żądanie z tekstem kontrolnym, bez ponowień. Powód: limit 10 ocen na minutę i koszt wywołania Lambdy. Taka ocena trafia do `inference-log` jak każda inna.

## 5. Sprawdzenie ręczne

Na komputerze i na telefonie: ocena tekstu, wynik czytelny bez przewijania w bok, błąd przy krótkim tekście, strony „Jak działa ocena” i „Prywatność”.

Porównaj stronę `/privacy` z rzeczywistością: okresy przechowywania, region i kontakt administratora (znacznik `[DO UZUPEŁNIENIA PRZEZ ZESPÓŁ]`).

## Gotowe (KM-B), gdy

- [ ] `E2E_REMOTE_EVAL=1 npm run test:remote` jest zielone na `https://web.plai-detektor.workers.dev`
- [ ] odpowiedź usługi przechodzi walidację kontraktu 1.1 w Workerze (brak 502)
- [ ] znacznika nie ma w logach Workera, CloudWatch ani SQS, a `request_id` jest w każdym z nich
- [ ] `web-smoke` uruchomiony ręcznie z oceną jest zielony
- [ ] sprawdzone na telefonie i komputerze
- [ ] data, wersja modelu i `request_id` testu zapisane w zadaniu Z02

## Wycofanie

```bash
cd services/web && npx wrangler secret delete EVALUATE_URL
```

Panel od razu wraca do kontrolowanego 503, reszta stron działa.
