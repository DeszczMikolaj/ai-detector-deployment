# ADR-0028: Progi kategorii, kalibracja i reguła OOD wyznaczane na zbiorze walidacyjnym

- **Status:** przyjęta
- **Data:** 2026-12-15
- **Dotyczy:** ADR-0007, ADR-0020, ADR-0021, ADR-0026; projekt prototypu (etap IV): podrozdz. 6.1, 7.7, tab. 15, U-04, U-09, U-19, U-26, U-31; harmonogram (etap V): R04, R06, M04; WF-M-01, WF-C-09
- **Zastępuje częściowo:** ADR-0007, „Decyzja”, punkt „Per zapytanie” — tylko reguła zapalania flagi OOD. Profil cech, lista `ood_features` i monitoring zbiorczy obowiązują bez zmian.

## Kontekst
Kontrakt usługi oceny 1.1 wymaga od artefaktu modelu dwóch progów kategorii (`human_max`, `ai_min`), parametrów kalibracji i liczby `m` cech poza zakresem, od której zapala się flaga OOD (`ood_min_features`). Etap IV (tab. 15, U-26) każe wyznaczyć je na zbiorze walidacyjnym, ale reguły podaje tylko dla części z nich:

1. `ai_min` ma regułę (ADR-0021, pkt 1: FPR ≤ 4 %), a `human_max` nie ma jej w żadnym dokumencie. Opis doboru występuje tylko w ilustracyjnej fiksturze kontraktu usługi oceny (P02).
2. U-09 przyjmuje regułę WF-C-09 („co najmniej m cech poza p1–p99, m z walidacji”), ale nie mówi, jak dobrać `m`. ADR-0007 i obecny kod usługi oceny stosują inną regułę: co najmniej 3 dowolne cechy albo co najmniej jedna z najważniejszych cech.
3. ADR-0021 (pkt 2) wybiera kalibrację Platta, ale żaden dokument nie ustala postaci wzoru, czyli znaku parametrów i tego, czy wejściem jest margines, czy prawdopodobieństwo. Usługa oceny (M04), worker TRAIN (R06) i artefakt v1.1 (R04) muszą liczyć to samo.
4. ADR-0020 (pkt 2) dzieli holdout modelu v1 na zbiór walidacyjny artefaktu v1.1 i `test-2026-11` „hashem grupy”, a ADR-0026 zostawia regułę wyboru połowy jako otwartą dla R04.

## Decyzja
1. **Kalibracja Platta:** `p = 1 / (1 + exp(a · margines + b))`, gdzie `margines` to surowy wynik boostera XGBoost (`output_margin`), czyli logit przed kalibracją. Parametry `a` i `b` pochodzą z dopasowania metodą największej wiarygodności na zbiorze validation, z poprawką etykiet Platta. Model bez kalibracji ma `p = 1 / (1 + exp(−margines))`. W trybie okien usługa kalibruje margines dokumentu, czyli średnią marginesów okien ważoną liczbą tokenów.
2. **Progi liczymy na skalibrowanym prawdopodobieństwie `p`**, czyli na wartości `ai_probability` z odpowiedzi API, bo do niej porównuje je usługa oceny. Kandydatami na próg są wartości `p` próbek walidacyjnych.
3. **`ai_min`** = najmniejszy kandydat `t`, dla którego odsetek próbek ludzkich z `p ≥ t` jest nie większy niż `max_fpr` (bez zmian względem ADR-0021, pkt 1; wartość 0,04).
4. **`human_max`** = największy kandydat `t` mniejszy od `ai_min`, dla którego odsetek próbek AI z `p ≤ t` jest nie większy niż `max_fnr`; wartość startowa 0,05. Gdy takiego kandydata nie ma, `human_max = 0`. Warunek `human_max < ai_min` gwarantuje, że kategorie się nie nakładają (niezmiennik I5).
5. **Reguła OOD (WF-C-09, U-09):** flaga zapala się, gdy co najmniej `m` z 38 cech wypada poza przedział p1–p99 profilu treningowego. **`m`** = najmniejsza liczba od 1 do 38, przy której flaga zapala się dla nie więcej niż `max_ood_flag_rate` próbek walidacyjnych; wartość startowa 0,05. Do doboru `m` liczą się wszystkie cechy dokumentu; wyłączenie cech długości i regułę „co najmniej połowa okien” w trybie okien określa U-31 i ten ADR ich nie zmienia.
6. **Parametry reguł** (`max_fpr`, `max_fnr`, `max_ood_flag_rate`) są ustawieniami, tak jak `eval.max_fpr_threshold` (ADR-0021): trafiają do parametrów etapu TRAIN (`job-params.v1`) i do `metadata.json` artefaktu, razem z metrykami osiągniętymi na zbiorze validation.
7. **Holdout modelu v1 (U-26, ADR-0020 pkt 2):** próbka holdoutu z `split_bucket < 50` (ADR-0026, każda próbka korpusu bazowego jest grupą jednoelementową) należy do zbioru walidacyjnego artefaktu v1.1, a próbka z `split_bucket ≥ 50` — do `test-2026-11`.
8. **Te same reguły stosuje etap TRAIN pipeline'u** (R06) na zbiorze validation snapshotu, czyli na kubełkach `[0, 10)` (ADR-0020, pkt 1).

## Uzasadnienie
- Progi na skalibrowanym `p` zgadzają się z tym, co widzi użytkownik i co sprawdza niezmiennik I5. Platt jest funkcją rosnącą, więc kolejność próbek i krzywa ROC się nie zmieniają.
- `human_max` z ograniczeniem FNR jest lustrzanym odbiciem reguły dla `ai_min`: kategoria „styl ludzki” przepuszcza najwyżej 5 % tekstów AI, a „styl AI” fałszywie oskarża najwyżej 4 % ludzi. Pośrodku zostaje pas „niejednoznaczny”.
- `m` dobrane do dopuszczalnego odsetka flag na danych z rozkładu treningowego daje mierzalny odsetek fałszywych alarmów OOD. Stałe „3 cechy albo jedna z najważniejszych” nie mają takiej interpretacji, a człon z najważniejszymi cechami zapalałby flagę na pojedynczej skrajnej wartości.
- Kubełek z ADR-0026 jest już policzony dla każdej próbki, więc podział holdoutu nie wprowadza nowej soli ani nowego wzoru. Próbka holdoutu ma w bazie ten sam kubełek, którym ją tu przypisano.
- Wzór Platta z marginesem na wejściu jest postacią z pracy Platta i z fikstury wyniku TRAIN (`a < 0`), więc nie zmienia istniejących kontraktów.

## Konsekwencje / trade-offy
- Usługa oceny (M04) zmienia regułę OOD: bez członu z najważniejszymi cechami, z `m` z artefaktu zamiast zmiennej `OOD_MIN_FEATURES`. Ranking cech w `metadata.json` zostaje do raportów i wyjaśnień.
- Kontrakty: `metadata.json` dostaje schemat `model-metadata.v1` (R04); `job-params.v1` i `step-result.v1` dostają w wersji 1.1 pola `max_fnr`, `max_ood_flag_rate`, `human_max` i `ood_min_features` (zmiany addytywne).
- Ustawienia `eval.max_fnr_human_max` i `eval.max_ood_flag_rate` w `core.app_setting` dodaje migracja razem z eksportem parametrów etapu TRAIN (R05). Do tego czasu obowiązują wartości startowe z tego ADR.
- Progi wyznaczamy na ocenach całych tekstów; dla tekstów dłuższych niż 800 tokenów usługa ocenia okna. Pomiar trybu okien (PO-01, M07) pokaże, czy progi trzeba wyznaczać osobno.
- Podział holdoutu kubełkiem nie jest stratyfikowany, więc połowy mogą różnić się licznością i proporcją klas o kilka punktów procentowych. Raport ewaluacji i `metadata.json` podają liczności obu klas.

## Rozważone alternatywy
| Opcja | Powód odrzucenia |
|---|---|
| Reguła OOD z ADR-0007 (≥ 3 cechy albo jedna z najważniejszych) | U-09 przyjął regułę WF-C-09 z `m` z walidacji; stała reguła nie ma interpretacji odsetka fałszywych alarmów |
| `human_max` symetryczny do `ai_min` (`1 − ai_min`) | Nie wynika z danych; przy niesymetrycznym rozkładzie wyników pas „niejednoznaczny” byłby przypadkowy |
| Progi na marginesie zamiast na `p` | Usługa porównuje progi z `ai_probability`; dwie skale progów w jednym artefakcie łatwo pomylić |
| Osobna sól dla podziału holdoutu (`holdout-v1:`) | Drugi wzór do utrzymania w Javie i Pythonie bez korzyści; kubełek z ADR-0026 już istnieje |
| Kalibracja izotoniczna | Wymaga więcej danych walidacyjnych i daje funkcję schodkową; kontrakt TRAIN przewiduje tylko Platta |
