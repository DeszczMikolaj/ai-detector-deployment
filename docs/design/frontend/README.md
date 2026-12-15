# Frontend — specyfikacje implementacyjne

Wyciąg z dokumentacji frontendu w Confluence (folder Frontend, przestrzeń TAIDETEKTO), potrzebny przy implementacji zadań P03–P14 z harmonogramu etapu V. Agent kodujący i recenzent pracują na tych plikach, bez dostępu do Confluence.

| Plik | Zawartość | Źródło |
| --- | --- | --- |
| [`porty-i-widoki.md`](porty-i-widoki.md) | Porty aplikacyjne admin-ui, rekordy widoków, wyliczenia, mapowanie wyjątków | FE-12 rozdz. 4 i 9, FE-07 sekcja 7.6 |
| [`system-projektowy.md`](system-projektowy.md) | Zasady, lista anti-slop, tokeny (kolory, typografia, przestrzeń), mapa tekstu, wizualizacje, pisanie interfejsu | FE-09 |

## Kolejność źródeł

1. Przyjęte ADR w `docs/adr/` (przede wszystkim ADR-0022) i `docs/kontekst-projektu.md`.
2. Kontrakty w `contracts/` (usługa oceny 1.1, schemat cech v2).
3. Projekt prototypu etapu IV (`docs/etapy/`), rozdz. 5 i 8.
4. Pliki w tym katalogu.
5. Strony FE-01…FE-13 w Confluence.

Przy rozbieżności obowiązuje źródło wyżej na liście. Przykład: limit ocen w Workerze to 10 / 60 s / IP (ADR-0022, U-10), choć FE-12 opisuje wcześniejszy wariant 20 / 10 min.

## Zmiana specyfikacji

Zmiana portu, rekordu albo tokenu = PR do tego katalogu przed kodem. Zmiana portu wymaga review właściciela realizacji (`application`: M. Deszcz; ModelPort i CatalogPort od P09: P. Stangret) i R. Rubaszka, jeśli dotyczy danych z bazy.
