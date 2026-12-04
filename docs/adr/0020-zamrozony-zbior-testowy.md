# ADR-0020: Zamrożony zbiór testowy — wersjonowany, z rezerwą z nowych próbek

- **Status:** przyjęta
- **Data:** 2026-11-24
- **Dotyczy:** ADR-0012, ADR-0019, ADR-0021; projekt prototypu (etap IV): podrozdz. 7.7, U-13, U-19, U-26, U-27, WF-T-02, WF-T-03
- **Źródło:** „Pula treningowa, zbiór testowy i reguła promocji — propozycje ADR (część 3/3)”, Confluence (propozycja ADR-0019, numer zmieniony zgodnie z U-02); zmiana pkt 1 według U-26

## Kontekst
Porównanie champion vs challenger ma sens tylko na danych, których żaden z nich nie widział i które nie zmieniają się między uruchomieniami. Zbiór testowy musi jednak z czasem obejmować nowe generatory i domeny. Model v1 nie ma progów, kalibracji ani raportu ewaluacji (U-26).

## Decyzja
1. **Podział hashem grupy (WF-T-03):** `h = hash(group_id, sól) mod 100`; `h ∈ [0, 10)` — validation, `h ∈ [10, 15)` — rezerwa testowa, reszta — train. Przypisanie jest stabilne między uruchomieniami (`core.sample.split_bucket`, U-27).
2. **Wersja początkowa `test-2026-11`** to połowa holdoutu modelu v1 (20 % korpusu bazowego odtworzone tym samym podziałem co w `train.py`: stratyfikacja, seed 42, kontrola `data_sha256` z `metadata.json` v1). Druga połowa, wybrana hashem grupy, jest zbiorem walidacyjnym artefaktu v1.1 (progi, kalibracja Platta, parametr `m` reguły OOD) — U-26.
3. **Rezerwa testowa:** grupy z nowymi próbkami ludzkimi z przedziału `[10, 15)` nie trafiają do treningu; pipeline generuje dla nich próbki AI jak dla pozostałych, więc rezerwa ma obie klasy i bieżące generatory.
4. **Nowa wersja zbioru** = poprzednia wersja + rezerwa; tworzy ją administrator (wpis w audycie), najwyżej raz w miesiącu. Poprzednia wersja dostaje `retired_at`; aktualna jest dokładnie jedna. W prototypie tworzenie nowej wersji z panelu jest **poza zakresem** (U-13).
5. **Wycinki:** holdout nie ma etykiet domen i generatorów, więc wycinki per domena i generator raportujemy, gdy mają dane (U-13); bramką jest wycinek o liczności ≥ 100 (ADR-0021).
6. **Zbiór testowy służy tylko do porównania:** progi, kalibracja, hiperparametry i wczesne zatrzymanie używają wyłącznie zbioru validation.
7. Oba modele są zawsze oceniane na tej samej wersji zbioru w tym samym zadaniu; nie porównujemy wyników między wersjami zbioru.

## Uzasadnienie
- Holdout v1 jest od razu dostępny, nie był użyty do treningu v1 i nie wymaga przetrenowania championa.
- Rezerwa z hasha jest stabilna i nie przecieka: grupa trafia do niej przy przyjęciu i nigdy nie jest trenowana.

## Konsekwencje / trade-offy
- 5 % nowych próbek ludzkich nie trafia do treningu; próg N<sub>min</sub> (ADR-0018) ich nie liczy.
- `test-2026-11` jest mniejszy niż cały holdout v1 (połowa przypada na validation); w raporcie podajemy jego liczność.
- Karta championa pokazuje wersję zbioru przy każdej metryce.

## Rozważone alternatywy
| Opcja | Powód odrzucenia |
|---|---|
| Nowy losowy podział testowy w każdym uruchomieniu | Porównania tracą sens; próbki testowe trafiają do treningu |
| Ocena także na nowych próbkach z bieżącego uruchomienia | Challenger je widział, champion nie |
| Cały holdout v1 jako zbiór testowy | Brak niezależnego zbioru walidacyjnego dla progów i kalibracji v1.1 (U-26) |
| Jeden zbiór na zawsze | Nie obejmie nowych generatorów i domen |
