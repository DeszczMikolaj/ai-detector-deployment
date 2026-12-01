# ADR-0021: Protokół ewaluacji i reguła promocji

- **Status:** przyjęta
- **Data:** 2026-11-24
- **Dotyczy:** ADR-0012, ADR-0020, ADR-0023; projekt prototypu (etap IV): podrozdz. 7.7–7.8, tab. 27, U-03, U-04, U-19; WF-M-01…07
- **Źródło:** „Pula treningowa, zbiór testowy i reguła promocji — propozycje ADR (część 3/3)”, Confluence (propozycja ADR-0020, numer zmieniony zgodnie z U-02); wartości bramek według WF-M-03 (U-03), próg `ai_min` według WF-M-01 (U-04)

## Kontekst
Klasą pozytywną jest AI. Fałszywe oskarżenie człowieka (fałszywy alarm, FP) jest poważniejsze niż przepuszczenie tekstu AI. Promocja zmienia model produkcyjny, więc nie może zależeć od szumu pomiarowego.

## Decyzja
1. **Punkt pracy:** `ai_min` = najmniejszy próg z FPR ≤ **4 %** na zbiorze **validation**, wyznaczany w etapie TRAIN (`eval.max_fpr_threshold = 0.04`, WF-M-01, U-04) i zapisywany w `metadata.json`.
2. **Kalibracja:** Platt na zbiorze validation w etapie TRAIN, parametry w `metadata.json` (U-19). Dla artefaktu bez kalibracji UI podpisuje wynik „wynik modelu”, nie „prawdopodobieństwo”.
3. **Metryka główna:** TPR przy ustalonym FPR na zbiorze testowym (z krzywej ROC, niezależna od progu). Metryki dodatkowe: ROC-AUC, PR-AUC, FPR i TPR przy `ai_min`, ECE (10 przedziałów), Brier; F1-macro, MCC i test McNemara tylko informacyjnie.
4. **Niepewność:** sparowany bootstrap grupowy po `group_id` (te same losowania dla obu modeli), B = 2000, stały seed, 95 % przedział percentylowy różnicy Δ = challenger − champion.
5. **Bramki** liczy worker EVALUATE; `promotable` = zaliczone wszystkie bramki blokujące. Wartości startowe według WF-M-03 (U-03), w `core.app_setting`, zapisywane w raporcie:

| Bramka | Reguła | Wartość startowa | Blokująca |
|---|---|---|---|
| G1 poprawa | Δ metryki głównej ≥ minimum **i** dolna granica 95 % CI Δ > 0 | +1 p.p. | tak |
| G2 punkt pracy | FPR challengera przy jego `ai_min` na zbiorze testowym | ≤ 5 % | tak |
| G3 wycinki | brak regresji w wycinkach domen i generatorów od minimalnej liczności | n ≥ 100, pogorszenie ≤ 2 p.p. | tak |
| G4 kalibracja | ECE challengera | ≤ 0,05 | gdy oba artefakty mają kalibrację (od v1.1) |
| G5 niefunkcjonalne | rozmiar `model.ubj`, czas predykcji (test kontrolny), zgodność schematu cech z kodem oceny | test kontrolny ≤ 20 % wolniej | tak |
| G6 integralność | sumy kontrolne artefaktu, raport zgodny z `evaluation-report.v1` | — | zawsze |

6. **Decyzja (WF-M-05):** `promotable = false` → automatyczne odrzucenie; `true` → promocja po akceptacji administratora. Administrator nie może pominąć bramki blokującej; admin-api sprawdza `promotable` i championa ponownie przy promocji (409 / 422).
7. **Raport:** pełny JSON w S3 obok artefaktów challengera (bramki z wartościami i CI, metryki, wycinki, kalibracja obu modeli, macierze pomyłek przy `ai_min`, globalna ważność cech wg średniego |SHAP|, podsumowanie zbioru, sekcja metodyki); podsumowanie w PostgreSQL.

## Uzasadnienie
- TPR przy ustalonym FPR mierzy to, na czym nam zależy: ile tekstów AI wykrywamy bez oskarżania więcej niż ustalonego odsetka ludzi. ROC-AUC uśrednia też obszary wysokiego FPR, których nie używamy.
- Bootstrap grupowy uwzględnia zależność próbki ludzkiej i jej wersji AI; sparowanie zmniejsza wariancję różnicy.
- Minimalna poprawa ogranicza promocje o znikomym zysku; bramka wycinków nie pozwala średniej ukryć regresji.

## Konsekwencje / trade-offy
- Worker EVALUATE potrzebuje `group_id` i metadanych wycinków w manifeście zbioru testowego (`dataset-manifest.v1`).
- Bramki wycinków są ochroną przed dużą regresją, a nie testem statystycznym równoważności.
- Progi są ustawieniami, więc ich zmiana jest audytowalna i nie wymaga kodu.

## Rozważone alternatywy
| Opcja | Powód odrzucenia |
|---|---|
| Accuracy / F1 przy progu 0,5 | Ignorują asymetrię kosztów błędów |
| ROC-AUC jako metryka główna | Niewrażliwa na obszar niskiego FPR |
| Test McNemara jako bramka | Wymaga ustalonych progów; zostaje jako informacja |
| Wartości z części 3/3 (FPR 6 %, wycinki od 200, ≤ 1,5×) | Rozbieżne z zaliczoną specyfikacją (WF-M-03); obowiązuje specyfikacja (U-03) |
| Promocja automatyczna | Decyzja o zmianie modelu produkcyjnego zostaje u człowieka |
