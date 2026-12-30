# Protokół ręcznego testu dostępności obu paneli

Testy automatyczne (axe-core w E2E) nie sprawdzą, czy komunikat jest zrozumiały w czytniku ekranu ani czy kolejność fokusu ma sens. Ten arkusz obejmuje to, co musi sprawdzić człowiek. Cel: WCAG 2.2 AA (WN-18).

- **Wykonuje:** P. Stangret, ok. 60–75 minut. Błędy poprawia Claude Code w torze A (panel administratora) albo B (panel klienta).
- **Wynik kroku:** `OK`, `BŁĄD` albo `NIE SPRAWDZONO`. Przy błędzie wpisz, co się stało i co odczytał czytnik.
- Arkusz bez wypełnionych wyników **nie jest dowodem** dostępności.

## Przygotowanie

1. NVDA (bieżąca wersja, język polski) i Firefox. `Insert`+`Q` zamyka NVDA, `Ctrl` przerywa czytanie.
2. Panel klienta: `https://web.plai-detektor.workers.dev`. Przygotuj własny, neutralny tekst po polsku o długości co najmniej 250–300 słów. Nie używaj cudzych ani poufnych tekstów.
3. Panel administratora lokalnie, na danych demonstracyjnych: `docs/runbooks/demo-panelu.md`, sekcje 1 i 2 (do merge'u Z06 plik jest na gałęzi `feat/z06-admin-e2e`). Adres: `http://localhost:8080/admin`.
4. Do kroków 1–6 i 9–14 odłóż mysz.

| Dane testu | |
| --- | --- |
| Data | |
| Wersja NVDA / Firefox / Windows | |
| Commit panelu klienta / administratora | |

## A. Panel klienta

| # | Tryb | Co zrobić | Oczekiwany wynik | Wynik | Uwagi |
| --- | --- | --- | --- | --- | --- |
| 1 | klawiatura | Otwórz stronę, naciśnij `Tab`, potem `Enter`. | Pierwszy fokus: „Przejdź do treści”, widoczny. `Enter` przenosi do treści, z pominięciem nawigacji. | | |
| 2 | klawiatura | Przejdź `Tab` przez całą stronę i wróć `Shift`+`Tab`. | Kolejność zgodna z układem, fokus zawsze widoczny i niczym nie zasłonięty, nigdzie nie utyka. | | |
| 3 | NVDA | `H` po nagłówkach, `D` po obszarach. | Jeden nagłówek poziomu 1, poziomy bez przeskoków; są nawigacja i treść główna. | | |
| 4 | NVDA | Wejdź w pole „Tekst do oceny”. | Czytnik podaje nazwę pola i podpowiedź o limicie 20 000 znaków i niezapisywaniu tekstu. | | |
| 5 | NVDA | Wklej tekst, wybierz „Oceń styl tekstu”. | Czytnik sam ogłasza „Trwa ocena tekstu.”, a potem wynik albo komunikat. Nie trzeba go szukać. | | |
| 6 | NVDA | Przeczytaj wynik strzałkami, rozwiń „Dane skali w tabeli” i „Szczegóły techniczne”. | Kategoria jest podana słowami. Tabela skali ma te same dane co wykres. Zastrzeżenie „nie dowód autorstwa” jest czytane. | | |
| 7 | 200 % i 320 px | Powiększ stronę do 200 %, a potem ustaw szerokość 320 px (`Ctrl`+`Shift`+`M`). Powtórz z wynikiem na ekranie. | Bez przewijania strony w poziomie, tekst i przyciski nieucięte. | | |
| 8 | wysoki kontrast | Włącz motyw kontrastowy Windows (`Lewy Alt`+`Lewy Shift`+`PrtScn`), obejrzyj formularz i wynik. | Widać granice pól, przyciski, fokus i znacznik na skali. Strefy da się odróżnić po podpisach. | | |

## B. Panel administratora

| # | Tryb | Co zrobić | Oczekiwany wynik | Wynik | Uwagi |
| --- | --- | --- | --- | --- | --- |
| 9 | klawiatura | Zaloguj się: najpierw złym hasłem, potem dobrym z konsoli. | Po błędzie komunikat jest czytelny i odczytany. Po zalogowaniu otwiera się Przegląd. | | |
| 10 | NVDA | Zostań na Przeglądzie przez 30 sekund. | Odświeżanie co 10 s nie przerywa czytania i nie zabiera fokusu. | | |
| 11 | NVDA | Próbki → otwórz próbkę czekającą. | Fokus przechodzi na nagłówek szczegółów. Czytnik nie zaczyna sam czytać całej treści próbki. | | |
| 12 | klawiatura i NVDA | Odrzuć próbkę z powodem „Inny powód”, bez komentarza; potem z komentarzem. | Fokus trafia na błędne pole, a czytnik podaje komunikat. Druga próba kończy się potwierdzeniem. | | |
| 13 | NVDA | Import z pliku: wybierz plik z sekcji 1 runbooka. | Czytnik odczytuje podsumowanie. W tabeli odrzuconych (`T`, `Ctrl`+`Alt`+strzałki) podaje nagłówki kolumn „Pole” i „Powód”. | | |
| 14 | klawiatura | Modele → `v1` → „Przywróć v1…”. Sprawdź `Tab`, potem `Escape`. | Fokus zaczyna na „Anuluj” i nie wychodzi poza okno. `Escape` zamyka je, a fokus wraca na przycisk. | | |
| 15 | NVDA | Otwórz to okno jeszcze raz i potwierdź. | Czytnik podaje tytuł okna, a po zakończeniu wynik „Champion bez zmian”. Nie powtarza licznika czasu co 2 sekundy. | | |
| 16 | NVDA | Douczanie → uruchom → „Zadania AWS Batch” → „Ponów nieudane porcje…”. | Bieżący etap jest oznaczony słowem. Tabela podaje stan i powód błędu. Otwarte okno nie zamyka się przy odświeżeniu listy. | | |
| 17 | NVDA | Modele → `v2`: przejrzyj raport. | Tabele mają tytuły i nagłówki. Wykres kalibracji jest pomijany, a jego dane są w tabeli obok. Wynik bramki jest słowem. | | |
| 18 | 200 % i 320 px | Powtórz krok 7 dla Próbek, raportu `v2` i zadań uruchomienia. | Strona nie przewija się w poziomie. Szerokie tabele przewijają się w swoim panelu, także strzałkami po ustawieniu fokusu. | | |
| 19 | wysoki kontrast | Powtórz krok 8 dla listy próbek, raportu i okna dialogowego. | Statusy rozróżnia symbol i słowo. Okno odcina się od tła, fokus jest widoczny. | | |
| 20 | klawiatura | Wyloguj się przyciskiem w nagłówku. | Strona logowania z odczytanym komunikatem „Wylogowano.”. | | |

## Podsumowanie

| | |
| --- | --- |
| Kroki `OK` / `BŁĄD` / `NIE SPRAWDZONO` | |
| Błędy blokujące (nie da się wykonać zadania) | |
| Błędy do poprawy przed 12.01 | |
| Zapisane jako znane ograniczenia | |

Znane przed testem: panel administratora nie ma trybu ciemnego, a teksty próbek mogą zawierać słowa w innych językach bez oznaczenia `lang`.
