# System Detekcji Tekstów AI — kontekst projektu

## Charakter projektu
Projekt wdrożeniowy (inżynieryjny, nie tylko badawczy). System ma odzwierciedlać standardy produkcyjne: wydajność, bezpieczeństwo, niezawodność, utrzymywalność i obserwowalność są wymaganiami równorzędnymi z jakością modelu.

## Funkcje systemu

### 1. Część kliencka (inference)
- Klient dostarcza próbkę tekstu i otrzymuje ocenę: tekst wygenerowany przez AI czy napisany przez człowieka.
- Ocenę wykonuje wytrenowany model klasyfikujący (aktualnie wypromowana wersja).
- Pipeline modelu oceniającego już istnieje — trzeba go osadzić w systemie (serwowanie, API, wersjonowanie).

### 2. Część administracyjna (retraining / MLOps)
- Administrator dodaje nowe próbki tekstów pisanych przez człowieka.
- Dodanie próbek uruchamia pipeline:
  1. przyjęcie i walidacja nowych próbek ludzkich,
  2. wygenerowanie odpowiadających im próbek AI,
  3. włączenie ich do zbioru treningowego i trening nowego modelu,
  4. porównanie nowego modelu z obecnym (champion vs challenger) na ustalonych metrykach,
  5. promocja nowego modelu tylko, jeśli ma lepsze charakterystyki; w przeciwnym razie zostaje stary.
- Docelowo: możliwość wyboru jednego z kilku lokalnych modeli językowych używanych w pipeline (np. jako generator próbek AI).

### 3. Kontrola puli treningowej
- Zbiór treningowy nie może rosnąć bez ograniczeń.
- Potrzebny mechanizm zawężania/selekcji puli (np. limit rozmiaru, deduplikacja, selekcja reprezentatywnych lub najbardziej informatywnych próbek, retencja) — do zaprojektowania.

## Wymagania niefunkcjonalne
- Wydajność: czas odpowiedzi części klienckiej, obsługa obciążenia, oddzielenie ciężkich zadań (generacja, trening) od ścieżki inference.
- Bezpieczeństwo: uwierzytelnianie i autoryzacja (rozdział ról klient/admin), walidacja wejścia, limity zapytań, ochrona danych.
- Reprodukowalność i wersjonowanie: modele, zbiory danych, konfiguracje i wyniki ewaluacji.
- Obserwowalność: logi, metryki, monitoring jakości modelu.
- Niezawodność: bezpieczna promocja i możliwość wycofania modelu.

## Stan obecny
- Architektura jest zaprojektowana: ADR-y w `docs/adr/` i projekt prototypu (etap IV, `docs/etapy/etap4-projekt-prototypu-v1.0.pdf`).
- Trwa implementacja prototypu według harmonogramu z etapu V (`docs/etapy/etap5-harmonogram-realizacji-prototypu-v1.0.pdf`, 30.11.2026–12.01.2027, oddanie na kamieniu milowym VI).
- Działa usługa oceny (inference) na Lambdzie za API Gateway; stan wdrożenia opisuje tab. 14 etapu IV.

## Kwestie rozstrzygnięte (wcześniej otwarte)
- Rola wyboru lokalnego modelu: generator próbek AI (ADR-0001, ADR-0014).
- Metryki i progi promocji: bramki promocji z etapu IV (rozdz. 7.7–7.8, tab. 27; ADR-0021 do dodania w repo).
- Ograniczanie puli treningowej: etap IV, rozdz. 7.7 (ADR-0019, ADR-0020 do dodania w repo).
- Stos technologiczny i wdrożenie: ADR-0002, 0004, 0005, 0010, 0011, 0012 i etap IV.
- Podział pracy w zespole: etap V, rozdz. 3–6.
