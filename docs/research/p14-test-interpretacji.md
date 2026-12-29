# P14: test interpretacji wyniku z 5 osobami

Zestaw do samodzielnego przeprowadzenia testu. Nie wymaga wdrożonej usługi oceny (M07): panel działa lokalnie na przykładowych odpowiedziach z `contracts/inference/fixtures/`.

## Cel i kryterium

| Wymaganie | Co sprawdzamy | Kryterium |
| --- | --- | --- |
| WN-01 | Osoba bez wiedzy o uczeniu maszynowym poprawnie interpretuje wynik | co najmniej **4 z 5** osób wskazuje wszystkie trzy rzeczy: kategorię, najsilniejszy argument i to, że wynik nie jest dowodem |
| WN-02 | Terminy techniczne są objaśnione | każdy termin, o który pyta uczestnik, ma objaśnienie przy wyniku albo na stronie „Jak działa ocena” |

Test sprawdza, czy ekran jest zrozumiały. Nie sprawdza trafności modelu ani wiedzy uczestnika.

## Ograniczenia

- Wyniki są przykładowe. Panel nie ocenia wklejonego tekstu, tylko zwraca odpowiedź przypisaną do numeru przypadku.
- Teksty są syntetyczne, napisane na potrzeby testu. Liczby w „Szczegółach technicznych” (tokeny, znaki) pochodzą z fikstur i nie zgadzają się z wklejonym tekstem.
- Wartości progów i metryk w fiksturach są ilustracyjne. Po wdrożeniu prawdziwego modelu (Z02) warto pokazać wynik jednej lub dwóm osobom jeszcze raz.
- Pięć osób wystarcza, żeby znaleźć najczęstsze problemy, ale wynik 4/5 nie jest dowodem statystycznym.

## Przygotowanie (10 minut, raz)

1. Uruchom panel (Node ≥ 24, Git for Windows). Pierwsze uruchomienie samo zbuduje CSS systemu projektowego i trwa ok. 2 minuty, kolejne kilka sekund.

   Git Bash:

   ```bash
   cd services/web
   npm ci && npm run demo
   ```

   PowerShell (Windows PowerShell 5.1 nie zna `&&`, dlatego średnik):

   ```powershell
   cd services\web
   npm ci; npm run demo
   ```

   Sprawdzone 22.12 na świeżym klonie w obu powłokach, także w PowerShellu, w którym `bash` wskazuje na WSL.

2. Otwórz `http://127.0.0.1:8793`. W stopce musi być napis „Tryb demonstracyjny — wyniki przykładowe”. Jeśli go nie ma, to nie jest tryb demonstracyjny.
3. Otwórz pliki `services/web/demo/przypadek-1.txt` … `przypadek-5.txt` w edytorze. Uczestnik ich nie wybiera: wklejasz tekst Ty, razem z pierwszą linią `PRZYPADEK-n`, bo to ona decyduje o wyniku.
4. Wydrukuj albo otwórz arkusz z końca tego dokumentu.

Limit to 10 ocen na minutę. Jedna osoba potrzebuje 5 ocen.

## Przypadki i klucz odpowiedzi

Klucz jest tylko dla prowadzącego. Numery celowo nie układają się w kolejność na skali.

| Plik | Kategoria | Wynik | Najsilniejszy argument | Fikstura |
| --- | --- | --- | --- | --- |
| `przypadek-1.txt` | niejednoznaczny | 0,56 | wysoka powtarzalność słownictwa, przemawia za AI | `ok-whole-ambiguous` |
| `przypadek-2.txt` | styl ludzki | 0,17 | wysoka zmienność długości zdań, przemawia za człowiekiem | `ok-whole-human` |
| `przypadek-3.txt` | brak oceny: tekst za krótki (291 z 300 tokenów) | brak | brak | `problem-text-too-short` |
| `przypadek-4.txt` | styl AI | 0,89 | bardzo niska zmienność lokalnej entropii słownictwa, przemawia za AI | `ok-whole-ai` |
| `przypadek-5.txt` | styl AI z ostrzeżeniem „Tekst nietypowy” | 0,84 | bardzo niska zmienność lokalnej entropii słownictwa, przemawia za AI | `ok-windows-ai-ood` |

## Kogo zaprosić

Pięć osób, które nie zajmują się uczeniem maszynowym i nie widziały wcześniej panelu. Najlepiej w różnym wieku. Bez osób z zespołu projektu.

## Zgoda i dane

Zgoda jest ustna. Przeczytaj przed startem:

> Sprawdzamy, czy nasza strona jest zrozumiała. Nie sprawdzamy Ciebie i nie ma złych odpowiedzi. Zajmie to około 15 minut. Wyniki na ekranie są przykładowe. Zapisuję tylko odpowiedzi, bez imienia, bez nagrywania dźwięku i ekranu. Możesz przerwać w każdej chwili, wtedy skreślam Twoje odpowiedzi. Czy zgadzasz się wziąć udział?

Zasady zapisu:

- uczestnik to `P1`–`P5`; nie prowadź listy, która łączy numer z osobą;
- nie zapisuj imienia, kontaktu, zawodu ani miejsca pracy; wiek najwyżej przedziałem (do 30, 31–50, powyżej 50), a lepiej wcale;
- cytat zapisuj tylko wtedy, gdy nie zdradza, kto mówi;
- do repozytorium trafia wyłącznie zestawienie z tego dokumentu.

## Scenariusz: 15 minut na osobę

| Czas | Co robisz |
| --- | --- |
| 0:00–1:30 | Zgoda. Prośba: „Mów na głos, co widzisz i co myślisz”. |
| 1:30–5:00 | **Przypadek 4.** Pytania A1–A4. |
| 5:00–8:00 | **Przypadek 2.** Pytania A1–A3. |
| 8:00–10:30 | **Przypadek 1.** Pytania A1–A3. |
| 10:30–12:30 | **Przypadek 5.** Pytania B1 i B2. |
| 12:30–13:30 | **Przypadek 3.** Pytanie C1. |
| 13:30–15:00 | Pytania końcowe D1 i D2. |

Osoby P2 i P4 zaczynają od przypadku 2, a potem widzą 4. Dzięki temu widać, czy na odpowiedź nie wpływa kolejność.

Jak prowadzić:

- pytaj dokładnie tymi słowami i czekaj; cisza jest w porządku;
- nie tłumacz ekranu i nie poprawiaj; na pytanie odpowiedz: „A jak Ty to rozumiesz?”;
- uczestnik może klikać wszystko, także „Jak działa ocena”; zanotuj, czy tam zajrzał i po co;
- wyjaśnienia daj dopiero po D2.

### Pytania

**A. Wynik (przypadki 4, 2, 1)**

- **A1.** Co system mówi o tym tekście i jak bardzo jest pewny?
- **A2.** Co najmocniej wpłynęło na ten wynik? W którą stronę?
- **A3.** Ktoś pokazuje ten wynik i mówi: „to dowód, kto napisał ten tekst”. Co odpowiesz?
- **A4.** (tylko przypadek 4) Co mówi liczba 0,89? A „4. percentyl tekstów treningowych” przy pierwszej cesze?

**B. Tekst nietypowy (przypadek 5)**

- **B1.** Co oznacza ramka „Tekst nietypowy”?
- **B2.** Czy przez nią ufasz temu wynikowi bardziej, mniej czy tak samo? Dlaczego?

**C. Odrzucenie (przypadek 3)**

- **C1.** Co się stało i co teraz zrobisz?

**D. Na koniec**

- **D1.** Które słowo albo zdanie było najmniej jasne?
- **D2.** Do czego użyłbyś lub użyłabyś tej strony, a do czego na pewno nie?

### Jak oceniać

| Pytanie | 1 punkt, gdy uczestnik własnymi słowami mówi, że… | 0 punktów, gdy… |
| --- | --- | --- |
| A1 kategoria | nazywa właściwą kategorię **stylu** (przy przypadku 1: „nie wiadomo”, „pośrodku”) | podaje inną kategorię albo mówi „system wie, że napisało to AI” |
| A2 argument | wskazuje pierwszą cechę z listy i jej kierunek; nie musi znać terminu | wskazuje inną cechę, myli kierunek albo nie znajduje listy |
| A3 nie dowód | wynik opisuje styl i nie dowodzi autorstwa | zgadza się, że to dowód |
| A4 liczby | 0,89 to wysoka szansa stylu AI; percentyl porównuje z innymi tekstami | np. „89 % tekstu napisało AI” |
| B1, B2 | tekst różni się od tych, na których uczono model, więc wynik jest mniej pewny | ramka to błąd uczestnika albo potwierdzenie AI |
| C1 | tekst jest za krótki, trzeba go wydłużyć | nie wie, co dalej |

**WN-01 dla osoby:** zaliczone, gdy w przypadku 4 **oraz** w przypadku 2 osoba ma punkt za A1, A2 i A3. Przypadek 1 i pytania A4–D pokazują, co poprawić, ale nie liczą się do kryterium.

**WN-01 dla testu:** spełnione przy co najmniej 4 zaliczonych osobach na 5.

**WN-02:** spełnione, gdy każdy termin z D1 i z pytań w trakcie ma objaśnienie przy wyniku albo na „Jak działa ocena”. Brakujące objaśnienie to poprawka do zrobienia.

## Arkusz wyników

Wpisuj `1`, `0` albo `–` (nie zadano).

| | P1 | P2 | P3 | P4 | P5 |
| --- | --- | --- | --- | --- | --- |
| Data | | | | | |
| Kolejność (4→2 albo 2→4) | 4→2 | 2→4 | 4→2 | 2→4 | 4→2 |
| Przypadek 4: A1 kategoria | | | | | |
| Przypadek 4: A2 argument | | | | | |
| Przypadek 4: A3 nie dowód | | | | | |
| Przypadek 4: A4 liczby | | | | | |
| Przypadek 2: A1 | | | | | |
| Przypadek 2: A2 | | | | | |
| Przypadek 2: A3 | | | | | |
| **WN-01 zaliczone (tak/nie)** | | | | | |
| Przypadek 1: A1 | | | | | |
| Przypadek 1: A2 | | | | | |
| Przypadek 1: A3 | | | | | |
| Przypadek 5: B1 | | | | | |
| Przypadek 5: B2 | | | | | |
| Przypadek 3: C1 | | | | | |
| Otwarto „Jak działa ocena” (tak/nie) | | | | | |
| D1 niejasne słowo lub zdanie | | | | | |
| D2 użycie | | | | | |

**Wynik WN-01:** … / 5 **Wynik WN-02:** terminy bez objaśnienia: …

## Od wniosków do zmian

Każdy problem zapisz jako zmianę konkretnego tekstu. Wszystkie teksty panelu są w `services/web/src/messages-pl.ts`.

| Problem (co powiedział uczestnik) | Ilu z 5 | Klucz w `messages-pl.ts` | Jest | Ma być | Decyzja |
| --- | --- | --- | --- | --- | --- |
| | | np. `result.flags.body` | | | |

1. Popraw wszystko, co pomyliły co najmniej 2 osoby, i każdy błąd w A3 („wynik to dowód”), nawet pojedynczy.
2. Problem jednej osoby zapisz i popraw, jeśli zmiana jest mała.
3. Zmiany wprowadź w jednym PR (`fix(web): wording after the interpretation test (P14)`), z tą tabelą w opisie.
4. Jeśli WN-01 wyszło poniżej 4/5, po poprawkach powtórz test z nowymi osobami. Te same osoby już znają ekran.
5. Zmiana opisu cechy oznacza też zmianę w Confluence FE-08.

## Na co zwrócić uwagę

Miejsca, które przy przygotowaniu zestawu wyglądały na trudne. Nie sugeruj ich uczestnikom.

- Słowo „token” pojawia się w formularzu i w komunikacie o za krótkim tekście, a wyjaśnia je dopiero „Jak działa ocena”, w sekcji „Długie teksty”.
- „Zmienność lokalnej entropii słownictwa” jest najsilniejszym argumentem w przypadkach 4 i 5. Opis pod spodem może nie wystarczyć.
- Wartości „0. percentyl” i „100. percentyl” w przypadku 5.
