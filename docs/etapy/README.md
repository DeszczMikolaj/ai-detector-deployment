# Dokumenty etapów (kamienie milowe)

Ostateczne wersje dokumentów oddawanych prowadzącemu (dr inż. P. Trajdos). Pliki PDF są niezmienne: poprawka po oddaniu to nowa wersja pod nową nazwą, nie nadpisanie pliku.

| Etap | Dokument | Wersja | Data | Autorzy |
|---|---|---|---|---|
| IV — projekt prototypu | [`etap4-projekt-prototypu-v1.0.pdf`](etap4-projekt-prototypu-v1.0.pdf) | 1.0 | 24.11.2026 | M. Deszcz, P. Stangret, R. Rubaszek |
| V — harmonogram realizacji prototypu | [`etap5-harmonogram-v1.0.pdf`](etap5-harmonogram-v1.0.pdf) | 1.0 | 29.11.2026 | P. Stangret, M. Deszcz, R. Rubaszek |

## Etap IV — projekt prototypu

Określa, które wymagania ze specyfikacji etapu III realizuje prototyp, przypadki użycia prototypu oraz projekt wysokiego poziomu i projekty części: frontend (rozdz. 5), backend i infrastruktura (rozdz. 6), baza danych i pipeline douczania (rozdz. 7). Rozdział 8 zawiera decyzje U-01…U-34 i jawne zmiany kryteriów względem specyfikacji etapu III (WF-A-06, WN-17).

Dokument powołuje się na ADR z [`docs/adr/`](../adr/README.md). Propozycje ADR wymienione w rozdz. 8 są w repozytorium jako ADR-0018…0024.

## Etap V — harmonogram realizacji prototypu

Plan implementacji metodą PERT: 40 zadań z szacunkami trójpunktowymi, sieć zależności z wyrównaniem zasobów, ścieżka krytyczna, wykres Gantta i prawdopodobieństwo dotrzymania terminu (12.01.2027), a także przydział zadań do osób z punktami styku. Identyfikatory zadań (P…, M…, R…, Z…) używamy w nazwach gałęzi i opisach PR, np. `feat/p02-contract-inference-v1.1`.

Źródła LaTeX dokumentów są w projektach Overleaf zespołu; dane planu etapu V (`dane/zadania.csv`) przeliczają się przy kompilacji.
