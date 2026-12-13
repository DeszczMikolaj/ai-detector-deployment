# ADR-0018: Trigger douczania — ręcznie, od progu N nowych próbek

- **Status:** przyjęta
- **Data:** 2026-11-24
- **Dotyczy:** `kontekst-projektu.md` (sekcja 2: „dodanie próbek uruchamia pipeline”), ADR-0003, ADR-0010, ADR-0020; projekt prototypu (etap IV): U-01, WF-P-01, WF-P-02
- **Źródło:** „Pula treningowa, zbiór testowy i reguła promocji — propozycje ADR (część 3/3)”, Confluence (propozycja ADR-0017, numer zmieniony zgodnie z U-02)

## Kontekst
Kontekst projektu zakłada, że dodanie próbek uruchamia pipeline. Jedno uruchomienie douczania to godziny pracy workerów (generacja ok. 2 min na próbkę na CPU, ADR-0010), a trening na kilku nowych próbkach nie zmienia modelu w mierzalny sposób. Specyfikacja etapu III wymaga uruchomienia ręcznego od N<sub>min</sub> = 50 nowych próbek (WF-P-01, Must) i automatycznego po N = 200 (WF-P-02, Should). Robocze dokumenty zespołu zakładały N = 100.

## Decyzja
1. Próbki po dodaniu i weryfikacji czekają w stanie `validated`. Uruchomienie douczania zleca administrator ręcznie, gdy liczba **nowych** zweryfikowanych próbek ludzkich ≥ N<sub>min</sub>.
2. N<sub>min</sub> = **50** (WF-P-01). Wartość leży w `core.app_setting` (`retrain.min_new_samples`) i trafia do raportu uruchomienia; zmiana nie wymaga kodu.
3. Próbki z rezerwy testowej (ADR-0020) nie liczą się jako nowe.
4. Automatyczny start po N = 200 (WF-P-02) jest **poza prototypem**. Brak harmonogramu.

## Uzasadnienie
- Administrator kontroluje koszt i moment treningu (np. kolejka on-demand przed prezentacją, ADR-0010).
- Próg chroni przed treningami, które i tak nie przejdą bramki poprawy (ADR-0021).

## Konsekwencje / trade-offy
- Panel administratora pokazuje postęp do N<sub>min</sub> i blokuje formularz uruchomienia poniżej progu (`Precondition`).
- Przy rzadkim dodawaniu próbek model może się starzeć; sygnałem jest monitoring driftu (ADR-0007), a nie automatyczny trening.
- Zamyka odstępstwo „Trigger retrainingu” w `docs/adr/README.md`.

## Rozważone alternatywy
| Opcja | Powód odrzucenia |
|---|---|
| Start po każdym dodaniu (kontekst projektu) | Koszt bez efektu przy małych paczkach |
| Sam harmonogram | Trening na tych samych danych albo zaległości przy szybkim dodawaniu |
| Automatyczny start po N = 200 w prototypie | Should; administrator traci kontrolę nad kosztem i kolejką; do kolejnego wydania |
