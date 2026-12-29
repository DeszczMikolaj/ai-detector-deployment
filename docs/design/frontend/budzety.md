# Budżety panelu klienta: rozmiary i czas renderu

Pomiar z 17.12.2026 na gałęzi `feat/z02-remote-smoke` (P11–P14, testy zdalne i poprawka fontów). Limity: OGR-06 (JavaScript ≤ 25 KB gzip na panel), etap IV (render wyniku ≤ 5 ms CPU), system projektowy (CSS ≤ 25 KB gzip na panel).

**Wniosek: wszystko mieści się w budżetach i nic nie przekracza 80 % limitu.** Najbliżej jest JavaScript (70 %), prawie w całości htmx.

## Pliki

| Plik | Surowy | gzip | Udział w limicie |
| --- | --- | --- | --- |
| `htmx.js` 2.0.11 | 51,0 KB | 16,5 KB | 66 % |
| `progressive.js` | 1,9 KB | 0,9 KB | 4 % |
| **JavaScript razem** | 52,9 KB | **17,4 KB** | **70 %** z 25 KB |
| **`web.css`** | 22,6 KB | **4,7 KB** | **19 %** z 25 KB |
| Paczka Workera (kod serwera) | – | 55 KB | 2 % z 3 MB (plan darmowy) |

KB = 1024 B. Do limitu JavaScriptu zostaje 7,6 KB. Z planowanych zmian może go naruszyć tylko duża aktualizacja htmx.

## Strony

JavaScript ładuje tylko strona z formularzem. CSS i JS mają hash w nazwie i cache na rok, więc przy kolejnych wejściach przeglądarka pobiera sam HTML.

| Strona | HTML | CSS + JS przy pierwszym wejściu (gzip) | Render w workerd, średnia z 200 | Udział w limicie 5 ms |
| --- | --- | --- | --- | --- |
| `GET /` | 3,4 KB | 22,1 KB | 0,3–0,5 ms | do 10 % |
| `GET /methodology` | 17,1 KB | 4,7 KB | 0,6–1,5 ms | do 31 % |
| `GET /privacy` | 6,0 KB | 4,7 KB | 0,3–0,5 ms | do 11 % |
| 404 | 1,4 KB | 4,7 KB | 0,2–0,3 ms | do 6 % |
| `POST /analyze`, największy wynik, pełna strona | 22,7 KB | 22,1 KB | 1,4–1,9 ms | do 37 % |
| `POST /analyze`, błąd 422, pełna strona | 11,5 KB | 22,1 KB | 0,8–1,2 ms | do 24 % |

Czasy w tabeli to średnie z 200 powtórzeń (22.12). Test w CI liczy najszybszą z 5 serii po 40, żeby obciążenie runnera nie dawało fałszywych błędów.

HTML jest bez kompresji. Strony `/analyze` zawierają odesłany tekst (tu 7,6 KB).

**Fonty** nie wchodzą do OGR-06: 6 plików WOFF2, razem 162 KB, po 21–32 KB. Przeglądarka pobiera tylko używane odmiany, a tekst jest widoczny od razu dzięki `font-display: swap`.

## Zimny i ciepły start (wdrożony panel)

Pomiar 22.12.2026, 03:53, dwa żądania `POST /analyze` z tekstem kontrolnym (`contracts/inference/smoke-text.txt`, 342 tokeny), model v1 bez kalibracji:

| Żądanie | Czas do odpowiedzi Workera | Ocena w usłudze (`processing_ms`) |
| --- | --- | --- |
| pierwsze po kilku dniach bez ruchu (zimny start) | 10,8 s | 549 ms |
| zaraz po nim (ciepły) | 0,75 s | 530 ms |

Różnica to uruchomienie usługi oceny (spaCy i model). Worker czeka najwyżej 28 s, czyli krócej niż 29 s API Gateway; potem pokazuje 504 z komunikatem o uruchamianiu modelu, a tekst zostaje w formularzu. Od 3. sekundy formularz mówi, że model może się uruchamiać, także czytnikom ekranu (region `role="status"`, #120).

## Jak mierzymy

- Rozmiary JS i CSS: `npm run check:budget` w `services/web`. CI przerywa build powyżej 25 KB.
- Render: `test/render-budget.test.ts`, całe żądanie Workera (middleware, walidacja odpowiedzi usługi, HTML) z atrapą usługi. Test oblewa się powyżej 5 ms. Zakresy w tabeli pochodzą z sześciu uruchomień na komputerze deweloperskim. Liczy się rząd wielkości, a nie różnica 0,1 ms.
- Paczka Workera: krok „Rozmiar paczki Workera” w `.github/workflows/web.yml` (tu przebieg gałęzi `feat/z04-e2e` z 16.12.2026).

To czas zegarowy w lokalnym workerd, a nie CPU zmierzone przez Cloudflare. Plan darmowy daje 10 ms CPU na żądanie. Po Z02 warto porównać tabelę z wykresem „CPU time” w panelu Cloudflare.

## Kiedy aktualizować

Po zmianie wersji htmx, dodaniu skryptu albo fontu i przed oddaniem prototypu (Z07).
