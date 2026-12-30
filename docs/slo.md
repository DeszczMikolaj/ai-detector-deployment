# Cele niezawodności (SLO) panelu klienta

- **Zakres:** ocena tekstu w panelu klienta (`POST /analyze` w Workerze `web`), razem z usługą oceny.
- **Poza zakresem:** panel administratora. Jego instancja jest celowo zatrzymywana dla oszczędności (ADR-0024), więc dostępność 24/7 nie jest celem.
- **Właściciel:** P. Stangret (panel klienta), M. Deszcz (usługa oceny). Cele są wewnętrzne, nie są obietnicą dla użytkowników.

## Cele

| Wskaźnik | Cel (okno 28 dni) | Jak liczymy |
| --- | --- | --- |
| Dostępność oceny | **99 %** | udane oceny ÷ (udane + nieudane z naszej winy) |
| Czas oceny, typowy | **90 %** udanych ocen ≤ **15 s** | `duration_ms` wpisów `outcome = ok` |
| Czas oceny, najgorszy | **99 %** prób ≤ **28 s** | udział prób bez `outcome = timeout` |

**Zimny start mieści się w celu.** Po przerwie model uruchamia się od nowa: 10,8 s (22.12) i 12,3 s (23.12) na produkcji. Kolejna ocena trwała 0,75 s. Nie pingujemy usługi, żeby ją rozgrzać: kosztuje to i ukrywa prawdziwy czas. 28 s to limit Workera, krótszy niż 29 s bramy API.

**Co liczymy jako błąd.** Źródłem jest wpis `evaluation` w logach Workera:

| `outcome` | Znaczenie | Liczy się jako |
| --- | --- | --- |
| `ok` | ocena wykonana | sukces |
| `timeout`, `unreachable`, `not_configured` | brak odpowiedzi usługi | błąd |
| `internal`, `invalid_body`, `origin_not_allowed`, `contract_violation`, `unexpected_status` | zła odpowiedź usługi | błąd |
| `throttled` | dławienie w bramie API | błąd |
| `empty`, `text_too_long_local`, `text_too_long`, `text_too_short`, `text_not_polish` | tekst nie spełnia warunków | nie liczy się |

Przekroczenie limitu 10 ocen na minutę odrzuca Worker przed oceną, więc nie ma wpisu `evaluation` i nie wpływa na wynik.

## Jak sprawdzić

Workers & Pages → **web** → **Observability** → **Query Builder**. Nazwy pól w kreatorze mogą się różnić zależnie od wersji panelu Cloudflare.

1. **Dostępność:** filtr `event = evaluation`, funkcja `Count`, grupowanie po `outcome`. Podstaw wyniki do wzoru z tabeli.
2. **Czas typowy:** filtry `event = evaluation` i `outcome = ok`, funkcja `P90` na `duration_ms`. Ma być najwyżej 15 000.
3. **Najgorszy czas:** z zapytania 1 liczba `timeout` ÷ wszystkie próby, które się liczą. Ma być najwyżej 1 %.

**Logi żyją najwyżej 7 dni, a okno celu ma 28.** Dlatego raz w tygodniu zapisz liczby w tabeli, a wynik okna licz z czterech ostatnich wierszy (sumuj liczby, nie uśredniaj procentów):

| Tydzień (od poniedziałku) | Udane | Błędy z naszej winy | w tym `timeout` | P90 czasu [ms] |
| --- | --- | --- | --- | --- |
| | | | | |

Drugie źródło: workflow `web-smoke` co 6 godzin sprawdza, czy panel odpowiada (Z02). Nie wywołuje usługi oceny, więc nie zastępuje powyższych zapytań.

**Mały ruch.** Przy mniej niż 100 ocenach w oknie jeden błąd to więcej niż 1 %. Wtedy każdy błąd omawiamy osobno, zamiast patrzeć na procent.

## Budżet błędów

Gdy w oknie 28 dni błędów jest więcej niż 1 %, wstrzymujemy nowe funkcje na ścieżce klienta i najpierw usuwamy przyczynę; wyjątkiem są poprawki bezpieczeństwa.

Co robić podczas awarii: `docs/runbooks/awarie.md`.
