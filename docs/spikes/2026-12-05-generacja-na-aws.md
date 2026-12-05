# Spike: generacja próbek AI na AWS Batch (PO-05)

- **Data:** 2026-12-05
- **Wykonał:** Mikołaj Deszcz (z pomocą Claude)
- **Dotyczy:** ADR-0001 (lokalne LLM), ADR-0010 (workery CPU na Spot), ADR-0014 (lustro wag), etap IV podrozdz. 6.5 i 7.6
  (tab. 25, WF-P-05), issue #44
- **Kod:** `scripts/mirror_llm.sh`, `services/generator/` (tryb `measure`), definicja zadania `ai-text-detector-generate`

## Pytanie
Etap IV szacuje uruchomienie douczania na 2,5–3 h przy 300 próbkach na podstawie pomiaru na komputerze zespołu
(ok. 2 min na próbkę). Ile naprawdę trwa generacja na instancjach Batch, który model daje teksty nadające się do
treningu detektora i jakie ograniczenia musi uwzględnić etap GENERATE (M09)?

## Warunki pomiaru
- Instancja `m7i.2xlarge` (8 vCPU, Intel Xeon Platinum 8488C), kolejka Spot, `llama-server` z llama.cpp (obraz
  `server-b9603`), 8 wątków, kontekst 4096, jedna sekwencja naraz.
- Wagi z lustra `llm/` (SHA-256 sprawdzany przed startem): **Qwen3-8B Q4_K_M** (5,0 GB, `Qwen/Qwen3-8B-GGUF`) i
  **Bielik-11B-v3.0-Instruct Q4_K_M** (6,7 GB, `speakleash/Bielik-11B-v3.0-Instruct-GGUF`), obie Apache-2.0.
- Losowanie: `temperature 0.7`, `top_p 0.8`, `top_k 20`, `min_p 0`; Qwen z wyłączonym rozumowaniem
  (`enable_thinking=false`). 10 próbek na przebieg, stałe seedy.
- Teksty wejściowe syntetyczne (`detector_generator/prompts.py`), bez danych z korpusu.

| Przebieg | Model | Szablon | `presence_penalty` |
|---|---|---|---|
| A | Qwen3-8B | kontynuacja akapitu („Kontynuuj poniższy tekst…”) | 1,5 (zalecenie Qwen3) |
| B | Qwen3-8B | temat + gatunek + ok. 400 słów | 0 |
| C | Bielik-11B-v3 | temat + gatunek + ok. 400 słów | 0 |

## Wyniki

### Wydajność

| | A | B | C |
|---|---|---|---|
| Pobranie i weryfikacja wag | 23,5 s | 23,7 s | 37,8 s |
| Ładowanie modelu | 2 s | 2 s | 2 s |
| Generowanie | 8,1 tok/s | 8,0 tok/s | **5,2 tok/s** |
| Przetwarzanie polecenia | ~65 tok/s | ~70 tok/s | ~46 tok/s |
| Czas na próbkę (średnia / maks.) | 30 / 39 s | 80 / 83 s | **197 / 283 s** |
| Tokeny / słowa na próbkę | 230 / ~130 | 627 / 262 | 1013 / 336 |
| Tokenów na słowo | — | ~2,4 | ~3,0 |
| Próbki w ±30 % od 400 słów | — | 1/10 | **9/10** |
| Ucięte (`finish_reason = length`) | 0 | 0 | 0 |

Narzut startu joba (ok. 25–40 s) jest pomijalny: job nie musi utrzymywać modelu między porcjami.

### Jakość

**A — kontynuacja (Qwen).** W 6/10 próbek model powtórzył dosłownie podany ludzki początek (mieszane autorstwo =
błędna etykieta). Teksty ok. 130 słów — poniżej zakresu VALIDATE (300–800 tokenów spaCy), kontrola jakości odrzuciłaby
wszystkie. Błędy odmiany prawie w każdej próbce („z dużą poparciem”, „implementacja rozpoczął się”, „nasze
obecność”), słowa nieistniejące („suchie”, „nadszczęśliwe”).

**B — Qwen bez `presence_penalty`.** Kara nie była główną przyczyną błędów — zostały: „bardziej poważny rozmowę”,
„lepsze widoczność”, „dalsze optymalizację”, „ekspertzy”, „smogo”. Nowe: **wtrącenia z innych alfabetów** (chińskie
znaki „rozbudził广泛关注”, cyrylica „z dна”), dosłownie powtórzone zdanie, zmiana płci narratora w środku tekstu,
zmyślone szczegóły. Długość systematycznie ok. 35 % poniżej zadanej.

**C — Bielik.** Poprawna, naturalna polszczyzna (pojedyncze usterki, np. „pod starym jabłonią”), trzymanie gatunku
(dialogi we wspomnieniu, wypowiedzi w artykule, lista składników w przepisie) i długości. Problemy:
- **Markdown w 5/10 próbek** — śródtytuły `**…**`, nagłówki `###`, listy; ludzkie próbki to czysty tekst,
- **szablonowe wypełniacze** `[data rozpoczęcia]`, `[adres]` (komunikat biblioteki),
- **tytuły** mimo zakazu w poleceniu, typowe imiona („Jan Kowalski”).

## Wnioski

1. **Generator: Bielik-11B-v3 Q4_K_M.** Błędy gramatyczne i obce alfabety Qwen3-8B to cechy, których detektor
   nauczyłby się zamiast stylu — na tekstach mocnych modeli (piszących poprawnie po polsku) zawiódłby. Bielik daje
   realistyczny tekst AI. Qwen3-8B nie wchodzi do katalogu generatorów; drugi generator (różnorodność rodzin, WF-T-05)
   — dopiero model o porównywalnej polszczyźnie.
2. **Szablon „temat + gatunek + długość” zamiast kontynuacji.** Samodzielny tekst AI w parze z próbką ludzką (grupa,
   podrozdz. 7.7), bez kopiowania ludzkiego tekstu. W M09 temat i gatunek ze streszczenia próbki ludzkiej (osobne
   krótkie wywołanie), cel ok. **1,2× liczby słów** próbki ludzkiej (Bielik pisze średnio 84 % zadanej długości).
   W poleceniu jawny zakaz Markdown i wypełniaczy.
3. **Kontrola jakości GENERATE (WF-P-05) — nowe reguły**, poza istniejącymi (długość, urwana fraza, pętle n-gramów,
   frazy meta, inny język):
   - znaki spoza alfabetu łacińskiego z polskimi literami (pojedyncze wtrącenie z innego alfabetu nie uruchamia
     wykrywania języka),
   - wypełniacze w nawiasach kwadratowych `[…]` → odrzucenie i ponowna próba,
   - Markdown → usunięcie składni (`#`, `**`, `*`, znaczniki list), treść zostaje,
   - pierwsza linia wyglądająca na tytuł → usunięcie,
   - dosłownie powtórzone zdanie (pętla n-gramów 8+ słów ×3 go nie łapie),
   - zakres długości względem próbki ludzkiej.
4. **Czas generacji to główne ryzyko harmonogramu.** Próbki ludzkie mają 260–700 słów → przy Bieliku ok. 150–420 s
   na próbkę. **Porcja 25 próbek (1–3 h) nie mieści się w limicie 120 min z tab. 25** → limit definicji `generate`
   podniesiony do 3 h (10 800 s). Równoległość ogranicza limit konta: **40 vCPU** Spot i On-Demand w eu-north-1
   (`batch_max_vcpus`, dziś 16), czyli najwyżej 5 jobów po 8 vCPU. 300 próbek przy 5 jobach to 7–12 h — powyżej
   celu 3 h (WN-08) i limitu 8 h.
   **Wariant awaryjny z etapu V (podrozdz. 2.7, wynik > 2 min/próbkę):** pierwszy przebieg z **Nmin = 50** próbkami —
   2 porcje po 25 równolegle, 1–3 h, w obecnym limicie 16 vCPU — oraz instancje **c7i**. Uwaga: `c7i` ma ten sam
   procesor co zmierzony `m7i` (Xeon 8488C), więc nie przyspieszy generacji (ograniczenie przepustowością pamięci);
   zysk to niższa cena. `c7i` jest już na liście `batch_instance_types`; listy nie zawężamy (kilka rodzin = większa
   szansa na pojemność Spot). `c7i.2xlarge` (16 GiB) mieści job `generate` (14 GiB) bez dużego zapasu.
   Koszt Spot: rzędu kilku USD na uruchomienie (do potwierdzenia w cenniku przy M09).
5. **Do sprawdzenia w M09 (nice to have):** kwantyzacja `Q4_K_S`/`IQ4_XS` (mniej pamięci, kilka–kilkanaście %
   szybciej), instancja 16 vCPU (generacja na CPU jest ograniczona przepustowością pamięci, zysk nieliniowy), kilka
   sekwencji naraz w jednym `llama-server` (`-np 2…4`).

## Otwarte decyzje
- **ADR:** generator Bielik-11B-v3, szablon „temat + gatunek + długość”, limit porcji 3 h i Nmin = 50 w pierwszym
  przebiegu (zmiana tab. 25 etapu IV).
- **Kontrakt `job-params.v1` (#60, R. Rubaszek):** fikstura szablonu „kontynuacja-akapitu” → nowy szablon.
- **Przebiegi z 300 próbkami:** wymagają podniesienia limitu konta (wniosek do AWS o quota > 40 vCPU) albo
  podziału na kilka uruchomień — decyzja po pierwszym przebiegu (Z03).
- **Zasoby `generate`:** obecne 8 vCPU / 14 GB wystarczają (Bielik: 6,7 GB wag); limit czasu 3 h — zrobione (#44).

## Dane
Pełne raporty (parametry, czasy, teksty próbek): `s3://ai-text-detector-artifacts-366366122547-eu-north-1/runs/`
`measure-qwen3-8b-1/`, `measure-qwen3-8b-2/`, `measure-bielik-11b-v3-1/` → `steps/generate/measurement.json`.
