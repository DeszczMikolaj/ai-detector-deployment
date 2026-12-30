# ADR-0030: Generator Bielik-11B-v3, szablon „temat + gatunek + długość” i porcje GENERATE

- **Status:** proponowana
- **Data:** 2026-12-30
- **Dotyczy:** ADR-0001, ADR-0010, ADR-0014; projekt prototypu (etap IV): podrozdz. 7.6, tab. 25, WF-P-05, U-12; harmonogram (etap V): M09, R05, Z03
- **Źródło:** pomiar `docs/spikes/2026-12-05-generacja-na-aws.md` (#44)

## Kontekst
ADR-0001 wybiera lokalne modele językowe, ale nie wskazuje modelu ani szablonu polecenia. Etap IV i fikstury kontraktu zakładały kontynuację akapitu i porcję 25 próbek w limicie 120 min, przy ok. 2 min na próbkę.

Pomiar na AWS Batch pokazał co innego:
1. Przy kontynuacji (Qwen3-8B) model w 6 z 10 próbek przepisał podany ludzki początek, więc etykieta „AI” byłaby błędna. Teksty miały ok. 130 słów, czyli poniżej progu 300 tokenów.
2. Qwen3-8B robi błędy odmiany i wtrąca znaki z innych alfabetów. Detektor uczyłby się tych błędów zamiast stylu. Bielik-11B-v3 pisze poprawnie, ale w połowie próbek dodaje Markdown, a czasem wypełniacze `[adres]`.
3. Bielik potrzebuje 150–420 s na próbkę długości naszych tekstów ludzkich. Osobne wywołanie dla tematu i gatunku doda ok. 30–60 s (szacunek z ~46 tok/s przetwarzania polecenia).

AWS Batch nie ponawia joba przerwanego przez limit czasu, niezależnie od liczby prób w definicji. Porcja 25 najdłuższych próbek po 480 s to 3 h 20 min bez ani jednej powtórzonej próby, czyli więcej niż limit 3 h.

## Decyzja
1. **Generator:** Bielik-11B-v3.0-Instruct, kwantyzacja Q4_K_M, llama.cpp. Qwen3-8B nie wchodzi do katalogu.
2. **Szablon `topic`:** osobne krótkie wywołanie wyznacza temat i gatunek próbki ludzkiej, a drugie pisze samodzielny tekst o zadanej długości, 1,2 × liczba słów próbki. Tekst próbki nie trafia do drugiego polecenia.
3. **Kontrola jakości** dostaje cztery nowe powody odrzucenia: znaki z innego alfabetu, wypełniacz w nawiasach, powtórzone zdanie i długość poza zakresem 0,7–1,5 długości próbki. Składnię Markdown i tytuł worker usuwa bez odrzucania próby.
4. **Limit porcji: 3 h** (definicja zadania ma go od #44), a **porcja: 15 próbek** zamiast 25.
5. **Pierwsze uruchomienie na 50 próbkach** (`retrain.min_new_samples`). Większe przebiegi po pomiarze Z03.
6. Plik w pamięci podręcznej ma kształt `generated-text.v1` i niesie ziarno oraz odrzucone próby.

## Uzasadnienie
- Poprawna polszczyzna w klasie AI jest ważniejsza niż szybkość: model uczony na tekstach z błędami zawiódłby na tekstach mocnych modeli.
- Samodzielny tekst na ten sam temat zmniejsza różnicę tematu w parze człowiek–AI, a nie kopiuje ludzkich zdań.
- 15 najdłuższych próbek po 480 s to 2 h, więc w limicie mieści się ok. 8 dodatkowych prób. Przerwana porcja nie traci gotowych tekstów, bo są w pamięci podręcznej.

## Konsekwencje / trade-offy
- **Jeden generator w klasie AI.** Detektor może nauczyć się stylu Bielika zamiast stylu AI w ogóle. Łagodzi to pula z ADR-0019, w której zostają teksty z korpusu bazowego. Drugi model o porównywalnej polszczyźnie to dalsza praca.
- 50 próbek to 4 porcje, a limit 16 vCPU mieści dwie naraz, więc przy najdłuższych próbkach generacja trwa ok. 4 h bez powtórek. To powyżej celu 3 h (WN-08), ale poniżej limitu 8 h na uruchomienie.
- Czas dodatkowego wywołania jest szacunkiem; sprawdza go próbny przebieg M09.
- Temat ustala ten sam model, więc błędne streszczenie daje tekst na inny temat. Etykieta pozostaje poprawna.
- Zakres 0,7–1,5 to wartość startowa. Koryguje ją próbny przebieg M09.
- Baza: tryb `topic` w `ml.prompt_template.mode`, `generate.chunk_size` = 15 i `timeout.generate_chunk_minutes` = 180 ustawia migracja w osobnym PR.

## Rozważone alternatywy
| Opcja | Powód odrzucenia |
|---|---|
| Kontynuacja akapitu | Kopiowanie ludzkiego początku psuje etykietę; teksty za krótkie |
| Qwen3-8B (2,5 raza szybszy na próbkę) | Błędy odmiany i obce alfabety stałyby się cechą klasy AI |
| Porcja 25 próbek i limit 3 h | Długie próbki i jedna powtórka przekraczają limit, a Batch nie ponawia joba po limicie czasu |
| Limit porcji 6 h | Dłuższa strata przy zawieszonym jobie i większe ryzyko przerwania Spot |
| API komercyjne | Odrzucone w ADR-0001 |
