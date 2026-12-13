# ADR-0019: Pula treningowa — limit, kwoty warstw i deterministyczna selekcja

- **Status:** przyjęta
- **Data:** 2026-11-24
- **Dotyczy:** `kontekst-projektu.md` (sekcja 3), ADR-0012, ADR-0020; projekt prototypu (etap IV): podrozdz. 7.7, U-14, WF-T-04…07
- **Źródło:** „Pula treningowa, zbiór testowy i reguła promocji — propozycje ADR (część 3/3)”, Confluence (propozycja ADR-0018, numer zmieniony zgodnie z U-02)

## Kontekst
Zbiór treningowy nie może rosnąć bez ograniczeń, a korpus bazowy (Śmigiel) ma 35 763 dokumenty. Przy XGBoost na 38 cechach koszt treningu długo nie jest problemem; problemem jest **skład** puli: przewaga korpusu bazowego nad nowymi próbkami, przewaga jednego generatora, nierównowaga klas i utrata zdolności wykrywania starszych generatorów.

## Decyzja
1. **Pula jest wynikiem zasady selekcji, a nie osobnym zbiorem.** Próbek nie usuwamy z bazy; „wypadnięcie z puli” oznacza tylko, że zasada nie wybrała próbki do kolejnego snapshotu. Nazwa, wersja i parametry zasady trafiają do `ml.dataset_snapshot.pool_policy`.
2. **Kandydaci:** próbki `validated` z cechami w bieżącej wersji schematu, bez grup ze zbioru testowego i z rezerwy testowej (ADR-0020).
3. **Jednostka selekcji = grupa** (próbka ludzka ze swoimi próbkami AI; próbka korpusu bazowego jako grupa jednoelementowa). Para człowiek–AI wchodzi albo wypada w całości.
4. **Limit:** P<sub>max</sub> = 20 000 (`pool.max_samples`) działa **od pierwszego treningu** (U-14). Wartość do rewizji po pomiarze: trening na workerze < 30 min.
5. **Warstwy:** klasa × pochodzenie. Pochodzenie próbki AI = rodzina generatora z katalogu LLM albo `seed`; pochodzenie próbki ludzkiej = `admin` albo `seed`.
6. **Kwoty:**
   - klasy 50/50;
   - minimum warstwy pochodzenia AI według WF-T-05 (U-14), żeby starsze generatory i korpus bazowy zostawały w puli;
   - żadne pochodzenie AI nie przekracza 50 % klasy AI, chyba że jest jedynym dostępnym (`pool.origin_cap_pct`);
   - nowe próbki ludzkie `admin` wchodzą w całości przed `seed`.
7. **Kolejność w warstwie przy przekroczeniu kwoty:** najpierw nowsze grupy; remis rozstrzyga `hash(group_id, sól zasady)`. Te same dane i parametry dają ten sam snapshot.
8. **Domeny:** bez kwot (korpus bazowy nie ma etykiet domen); skład per domena raportowany w snapshocie i raporcie ewaluacji.
9. **Wycofanie pochodzenia z puli** jest jawną decyzją administratora (`pool.excluded_origins`, wpis w audycie). Brak automatycznego zapominania.
10. **Reprodukowalność (WF-T-07):** każdy model da się wytrenować ponownie z jego snapshotu (manifest z hashami próbek, `features.csv`, parametry i commit w `metadata.json`). Raz, przy wdrożeniu pipeline'u, sprawdzamy, że dwa treningi z tego samego snapshotu dają identyczny hash `model.ubj`. Wyjątek: usunięcie danych na żądanie (RODO) — modele ze snapshotem zawierającym usuniętą próbkę oznaczamy jako nieodtwarzalne.

## Uzasadnienie
- Minimum warstw adresuje zapominanie starszych generatorów; sufit chroni przed uczeniem się stylu jednego generatora.
- Pierwszeństwo nowych próbek ludzkich sprawia, że praca administratora realnie wpływa na model mimo dużego korpusu bazowego.
- Determinizm i zapis zasady w snapshocie dają powtarzalność bez kopiowania danych.

## Konsekwencje / trade-offy
- Kwoty mogą zostawić część limitu niewykorzystaną; snapshot to pokazuje.
- Implementacja w admin-api jako czysta funkcja (kandydaci + parametry → lista grup) z testami jednostkowymi.
- Ten sam hash grupy liczony w Javie, Pythonie i SQL (`core.sample.split_bucket`, U-27) — wspólne wektory testowe w `contracts/`.

## Rozważone alternatywy
| Opcja | Powód odrzucenia |
|---|---|
| Retencja FIFO | Zapomina starsze generatory i korpus bazowy |
| Losowe podpróbkowanie | Nie kontroluje składu; nowe próbki giną w korpusie bazowym |
| Selekcja reprezentatywna (klastrowanie cech) | Cięższa i trudniejsza do wyjaśnienia; kandydat na wersję 2 zasady |
| Selekcja najbardziej informatywnych próbek | Sprzężenie zwrotne z bieżącym modelem, faworyzuje szum |
