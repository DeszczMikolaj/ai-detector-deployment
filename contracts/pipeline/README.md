# Kontrakty pipeline'u douczania (R01)

Schematy JSON (Draft 2020-12), fikstury i niezmienniki danych przekraczających granicę Java–Python w pipelinie douczania (OGR-05, ADR-0011, AGENTS.md zasada 8). Źródło projektu: etap IV, podrozdz. 7.3, tab. 22. Właściciel: R. Rubaszek; zmiany przegląda M. Deszcz (workery GENERATE, VALIDATE i EXTRACT).

Katalog obejmuje też log ocen usługi oceny (`inference-log`, etap IV, tab. 24). Nie należy do pipeline'u, ale przekracza tę samą granicę i korzysta z tych samych testów; jego producentem jest usługa oceny (M04, M. Deszcz). Podobnie metadane artefaktu modelu (`model-metadata`, etap IV, tab. 15): powstają w etapie TRAIN, a czyta je usługa oceny i admin-api.

Reguła normalizacji tekstu, `text_sha256` i kubełka podziału jest osobnym kontraktem: [`../text/normalization.v1.md`](../text/normalization.v1.md).

## Mapa

| Kontrakt | Producent → konsument | Miejsce | Schemat |
|---|---|---|---|
| job-params.v1 | admin-api (pipeline-io) → worker etapu | `runs/{run_id}/steps/{step}/params.json`; job dostaje tylko parametry Batch `params_uri` i `run_id` (patrz „Uruchomienie etapu w AWS Batch”) | [`job-params.v1.schema.json`](job-params.v1.schema.json) |
| sample-record.v1 | admin-api (pipeline-io) → workery VALIDATE, GENERATE, EXTRACT | wiersz pliku JSON Lines z `inputs.samples`, np. `runs/{run_id}/input/human.jsonl` | [`sample-record.v1.schema.json`](sample-record.v1.schema.json) |
| generated-text.v1 | worker GENERATE → admin-api (ingest) i worker GENERATE przy ponowieniu | `{cache_prefix}{sample_id}.json`, czyli `generated/{generator}/{szablon}-v{n}/{sample_id}.json` | [`generated-text.v1.schema.json`](generated-text.v1.schema.json) |
| step-result.v1 | worker → admin-api (pipeline-io, ingest) | `{output_prefix}result-{chunk_index}.json`, czyli `runs/{run_id}/steps/{step}/result-{chunk_index}.json` (ponowienie porcji: patrz niżej) | [`step-result.v1.schema.json`](step-result.v1.schema.json) |
| job-event.v1 | worker → SQS `job-events` → admin-api (event-consumers) | wiadomość SQS | [`job-event.v1.schema.json`](job-event.v1.schema.json) |
| dataset-manifest.v1 | admin-api (pipeline-io) → workery TRAIN i EVALUATE | `datasets/{train\|test}/{snapshot}/manifest.json` i `features.csv` obok; EVALUATE czyta też manifest treningowy challengera (`evaluate.train_manifest`, od `job-params` 1.2) | [`dataset-manifest.v1.schema.json`](dataset-manifest.v1.schema.json) |
| evaluation-report.v1 | worker EVALUATE → admin-api (ingest, karta modelu) | `runs/{run_id}/evaluate/report.json` | [`evaluation-report.v1.schema.json`](evaluation-report.v1.schema.json) |
| inference-log.v1 | usługa oceny → SQS `inference-log` → admin-api (event-consumers) | wiadomość SQS, wiersz `obs.inference_log` | [`inference-log.v1.schema.json`](inference-log.v1.schema.json) |
| model-metadata.v1 | worker TRAIN (R06), jednorazowo skrypt artefaktu v1.1 (R04) → usługa oceny (M04), admin-api, worker EVALUATE | `models/{model_version}/metadata.json`, przypięty przez `checksums.json` | [`model-metadata.v1.schema.json`](model-metadata.v1.schema.json) |

`{step}` w ścieżkach S3 to kod etapu małymi literami (`validate`, `generate`, `extract`, `train`, `evaluate`). `sample-record.v1` nie występuje w tab. 22 etapu IV, ale plik z tekstami próbek też przekracza granicę Java–Python, więc ma własny schemat.

## Zasady

1. **Wersja główna w nazwie pliku**, pełna w polu `schema_version` (`1.0`). Wersje 1.x są addytywne: wolno dodać pole opcjonalne, kod błędu albo wartość wyliczenia; nie wolno usunąć pola ani zmienić jego typu i znaczenia. Zmiana łamiąca to nowy plik `*.v2.schema.json`.
2. **Schematy są otwarte** (bez `additionalProperties: false`), więc konsument ignoruje nieznane pola. Fikstury testujemy wersją zamkniętą, żeby literówka w fiksturze nie przeszła.
3. **Schematy są samodzielne:** każdy plik ma własne `$defs` i nie odwołuje się do innych plików. Konsumenci w Javie, Pythonie i TypeScripcie nie potrzebują więc rozwiązywania odwołań między plikami. Ceną jest powtórzenie wspólnych definicji (`sha256`, `s3Uri`, `modelRef` itd.); test pilnuje, żeby były identyczne we wszystkich plikach.
4. **Czas w UTC** z literą `Z` (RFC 3339), hashe SHA-256 szesnastkowo małymi literami — tak samo jak w bazie (`char(64)`) i w `checksums.json`.
5. **Najpierw kontrakt, potem kod:** PR zmieniający schemat i fikstury jest scalany przed PR-ami producenta i konsumenta.

## Najważniejsze decyzje w kontraktach

- **Koniec etapu wyznacza Batch, nie worker.** Etap jest zakończony, gdy Batch zgłosi SUCCEEDED i istnieje plik `step-result`. Zdarzenia `job-event` są informacyjne (postęp w panelu), bo worker może zginąć bez wysłania wiadomości (przerwanie Spot, OOM; ADR-0013).
- **Jedna kolejka, dwa formaty.** Kolejka `job-events` niesie zdarzenia workerów (`source = "worker"`, ten schemat) i zdarzenia „Batch Job State Change” z EventBridge (`source = "aws.batch"`, format AWS). Konsument rozpoznaje je po polu `source`; przykład zdarzenia Batch: [`fixtures/job-event/external/`](fixtures/job-event/external/).
- **`status` pozycji wyniku to powodzenie przetwarzania, a nie werdykt.** W VALIDATE próbka z nieudaną kontrolą `TOKEN_RANGE` ma `status = ok` i kontrolę `failed` w `checks`; `status = failed` oznacza, że próbki nie udało się sprawdzić.
- **Błąd całej porcji** (np. bramka schematu cech w TRAIN) to pole `failure` zamiast wyniku etapu; worker kończy się wtedy kodem różnym od 0, a admin-api ustawia `FAILED (SCHEMA_GATE)`.
- **Raport bez championa.** Raport artefaktu v1.1 (import, U-26) ma `run_id = null`, `champion = null` i nie ma bramek porównawczych G1 i G3; pola championa w metrykach są `null`.
- **Log ocen ma jeden kształt dla oceny i odrzucenia.** Wszystkie pola `inference-log` są zawsze obecne: przy ocenie `error_code` jest `null`, przy odrzuceniu pola wyniku są `null`, a listy cech puste — tak jak ograniczenie `inference_log_outcome` w bazie. Do logu trafiają oceny i odrzucenia przypisane tekstowi klienta (`TEXT_TOO_LONG`, `TEXT_TOO_SHORT`, `TEXT_NOT_POLISH`). Nie trafiają: `INVALID_BODY` i `ORIGIN_NOT_ALLOWED` (nie ma tekstu do oceny), tekst pusty po normalizacji (nie ma hasha) ani `INTERNAL` (błędy usługi widać w metrykach i logach CloudWatch, a wiersz bez wyniku zaburzałby agregaty dryfu; decyzja M. Deszcza w #75). `text_sha256` i `char_count` dotyczą tekstu znormalizowanego (`normalization.v1`), więc log da się porównać z `core.sample`.
- **Log ocen nie zawiera tekstu klienta** (ADR-0006), tylko `text_sha256`. Schemat zostaje otwarty jak pozostałe (zasada 2), a przed doklejeniem tekstu chronią dwa miejsca: testy producenta (M04) sprawdzają wysyłane wiadomości wersją zamkniętą schematu, tak jak fikstury, a konsument zapisuje w `obs.inference_log` tylko znane kolumny, więc dodatkowe pole nie trafi do bazy.
- **Ponowienie wysyłki nie dubluje wiersza:** producent wysyła ponownie tę samą wiadomość, z tym samym `request_id` i `created_at`, a konsument pomija duplikat z SQS dzięki kluczowi głównemu `(created_at, request_id)` w `obs.inference_log`.
- **Progi, kalibracja i reguła OOD w `metadata.json`** (ADR-0028). Kalibracja Platta: `p = 1 / (1 + exp(a · margines + b))`, gdzie margines to surowy wynik boostera; bez kalibracji `p = 1 / (1 + exp(−margines))`. Progi `human_max < ai_min` dotyczą skalibrowanego `p`, czyli `ai_probability` z odpowiedzi API. Flaga OOD zapala się od `ood_min_features` cech poza p1–p99 `feature_profile.json`. Wynik etapu TRAIN (od `step-result` 1.1) niesie te same wartości co `metadata.json`, a parametry reguł (`max_fnr`, `max_ood_flag_rate`, od `job-params` 1.1) przychodzą z ustawień; brak pola oznacza wartość startową 0,05. Schemat obejmuje artefakty od v1.1; `metadata.json` modelu v1 ma starszy kształt.
- **Manifest treningowy w EVALUATE** (od `job-params` 1.2). Sekcja `dataset` raportu ewaluacji opisuje zbiór treningowy challengera, czyli liczności klas i udziały generatorów, a parametry EVALUATE wskazywały dotąd tylko zbiór testowy. Pole `evaluate.train_manifest` podaje manifest snapshotu, z którego powstał challenger, wraz z SHA-256. Worker sprawdza, że skrót jest równy `data.manifest_sha256` z `metadata.json` challengera, więc raport nie opisze innego zbioru niż ten, na którym model trenowano. Pole jest w schemacie opcjonalne, bo wersje 1.x są addytywne, ale admin-api od 1.2 zawsze je podaje, a worker EVALUATE go wymaga.
- **Szablon `topic` w GENERATE** (od `job-params` 1.3, ADR-0030). Worker najpierw wywołuje model z `params.summary_prompt` (pole `{tekst}` = próbka ludzka) i dostaje temat i gatunek, a potem z `template.text` generuje samodzielny tekst (`{temat}`, `{gatunek}`, `{liczba_slow}` = liczba słów próbki × `params.length_factor`). Oba polecenia są w szablonie, więc wersjonuje je `template.version`. `template.params` jest obiektem otwartym także w fiksturach, bo zestaw parametrów losowania zależy od runtime'u.
- **Usuwanie Markdown i tytułu nie jest odrzuceniem próby.** Worker czyści tekst przed kontrolą jakości, a skrót i liczniki dotyczą tekstu po czyszczeniu.
- **Klucz grupy** w manifeście to `text_sha256` próbki ludzkiej grupy (ADR-0026); służy do podziału i do bootstrapu grupowego (ADR-0021).

## Uruchomienie etapu w AWS Batch

- **Etap to jedno zlecenie `SubmitJob`.** Etap z kilkoma porcjami jest zadaniem tablicowym o rozmiarze `chunks.length` (ADR-0010), a porcję wyznacza indeks dziecka: `chunk_index` = `AWS_BATCH_JOB_ARRAY_INDEX`. AWS Batch przyjmuje zadanie tablicowe dopiero od 2 elementów, więc etap z jedną porcją (zawsze VALIDATE) jest zwykłym jobem; worker bez zmiennej `AWS_BATCH_JOB_ARRAY_INDEX` przetwarza porcję 0.
- **Parametry joba.** admin-api podaje w `SubmitJob` parametry Batch `params_uri` i `run_id`, a definicja zadania wstawia je do polecenia kontenera przez `Ref::params_uri` i `Ref::run_id` (`infra/terraform/envs/dev/batch_jobs.tf`). Trzeci parametr, `mode`, ma domyślnie wartość `run`; `self-test` służy tylko do testu dymnego workera. Etap wynika z definicji zadania, bo każdy etap ma własną. Zmiennych środowiskowych joba (`containerOverrides`) nie nadpisujemy.
- **`aws_job_id`** w `job-event` to identyfikator joba, który wysłał zdarzenie: w zadaniu tablicowym dziecka, z sufiksem `:{indeks}`, w zwykłym jobie bez sufiksu.
- **Dwa rodzaje ponowień.** `attempt` w `job-event` to próba Batch (`AWS_BATCH_JOB_ATTEMPT`): ponowienie tej samej porcji po przerwaniu instancji Spot, bez nowego pliku params. `step_attempt` w `job-params` i `step-result` to ponowienie porcji zlecone przez admin-api (R05): nowy plik params i nowe zlecenie.
- **Ponowienie porcji zlecone przez admin-api** (`step_attempt` ≥ 2, WF-P-08) to nowe zlecenie `SubmitJob` z własnym plikiem params i własnym prefiksem wyników: `runs/{run_id}/steps/{step}/attempt-{step_attempt}/params.json` i `output_prefix` = `runs/{run_id}/steps/{step}/attempt-{step_attempt}/`. Pierwsza próba (`step_attempt` = 1) zostaje bez podkatalogu. Worker nie zna tej reguły: zawsze zapisuje `{output_prefix}result-{chunk_index}.json`, więc wyniki wcześniejszej próby zostają nienaruszone (P3). Ponowienie obejmuje tylko próbki, które nie mają jeszcze wyniku. Porcje ponowienia są numerowane od 0 (to indeksy nowego zadania tablicowego), a próbki wskazuje `sample_ids`, więc `inputs.samples` może wskazywać ten sam plik wejściowy co pierwsza próba. Ponowienie dostaje inny `seed` niż wcześniejsza próba, wyznaczany deterministycznie z ziarna uruchomienia i `step_attempt`, żeby nie powtórzyć tych samych odrzuconych prób kontroli jakości. Przykład: fikstury `generate-retry.json` w `job-params` i `step-result`.
- **Pamięć podręczna GENERATE** (`generate.cache_prefix`, prefiks `generated/{generator}/{szablon}/`) jest niezmienna: worker zapisuje każdy klucz raz, z nagłówkiem `If-None-Match: *`, i pomija klucze, które już istnieją. Tekst raz użyty w snapshocie nie zmieni się więc po cichu przy kolejnym uruchomieniu.

## Kody błędów

Zbiór kodów jest otwarty (wzorzec `^[A-Z][A-Z0-9_]*$`), więc nowy kod nie łamie starszego konsumenta. Kody uruchomienia `BELOW_THRESHOLD`, `GENERATION_INCOMPLETE` i `TIMEOUT` ustawia admin-api w `ml.pipeline_run.failure_code`; nie występują w kontraktach workerów.

| Kod | Etap | Gdzie | Znaczenie |
|---|---|---|---|
| `INPUT_INTEGRITY` | każdy | `job-event`, `failure` | SHA-256 pliku wejściowego niezgodny z `job-params` |
| `HASH_MISMATCH` | VALIDATE, GENERATE, EXTRACT | pozycja wyniku | tekst z `sample-record` nie daje zapisanego `text_sha256` |
| `INTERNAL` | każdy | wszędzie | nieobsłużony wyjątek workera |
| `QC_EMPTY`, `QC_TOO_SHORT`, `QC_TRUNCATED`, `QC_REPETITION`, `QC_META_PHRASE`, `QC_LANGUAGE` | GENERATE | `rejected_attempts[].reason` | odrzucona próba według kontroli jakości (WF-P-05) |
| `QC_FOREIGN_SCRIPT` | GENERATE | `rejected_attempts[].reason` | znaki spoza alfabetu łacińskiego (np. cyrylica, chińskie), których wykrywanie języka nie łapie |
| `QC_PLACEHOLDER` | GENERATE | `rejected_attempts[].reason` | pole do uzupełnienia w nawiasach kwadratowych, np. `[data]` |
| `QC_DUPLICATE_SENTENCE` | GENERATE | `rejected_attempts[].reason` | dosłownie powtórzone zdanie |
| `QC_LENGTH_RATIO` | GENERATE | `rejected_attempts[].reason` | liczba słów względem próbki ludzkiej poza `min_length_ratio`–`max_length_ratio` |
| `QC_ATTEMPTS_EXHAUSTED` | GENERATE | pozycja wyniku | wszystkie próby odrzucone przez kontrolę jakości |
| `GENERATION_ERROR` | GENERATE | pozycja wyniku | błąd modelu językowego, a nie kontroli jakości |
| `WEIGHTS_INTEGRITY` | GENERATE | `job-event`, `failure` | wagi z lustra niezgodne z SHA-256 katalogu (ADR-0014) |
| `EXTRACTION_ERROR` | EXTRACT | pozycja wyniku | błąd ekstrakcji cech |
| `NON_FINITE_FEATURES` | EXTRACT | pozycja wyniku | NaN albo ±∞ w wektorze cech |
| `SCHEMA_GATE` | TRAIN | `failure` | bramka schematu cech: kolumny, kolejność, typy, NaN, kolumny stałe, hash pliku |
| `TARGET_PREFIX_NOT_EMPTY` | TRAIN | `failure` | prefiks `models/vN/` nie jest pusty (zapis raz, ADR-0012) |
| `ARTIFACT_INTEGRITY` | EVALUATE | `failure` | sumy kontrolne artefaktu championa albo challengera niezgodne |
| `TEXT_TOO_LONG`, `TEXT_TOO_SHORT`, `TEXT_NOT_POLISH` | usługa oceny | `inference-log` | odrzucenie tekstu klienta; te same kody co w odpowiedzi API (kontrakt usługi oceny 1.1). Przy `TEXT_TOO_LONG` `token_count` jest `null`, bo limit działa przed tokenizacją |

## Niezmienniki poza JSON Schema

[`../tests/pipeline_invariants.py`](../tests/pipeline_invariants.py) sprawdza reguły, których schemat nie wyraża. Producenci w Pythonie wywołują te funkcje w swoich testach na prawdziwych dokumentach; admin-api pilnuje ich w kodzie ingestu (R05, R07).

| Kontrakt | Reguły |
|---|---|
| job-params | `output_prefix` kończy się na `/runs/{run_id}/steps/{step}/`, a przy `step_attempt` ≥ 2 na `/runs/{run_id}/steps/{step}/attempt-{step_attempt}/`; porcje numerowane od 0 i rozłączne; `model_prefix` = `…/models/{model_version}/`; champion ≠ challenger; `evaluate.train_manifest` wskazuje `datasets/train/{snapshot}/manifest.json`, a nie manifest zbioru testowego; szablon `topic` ma pola `{temat}`, `{gatunek}`, `{liczba_slow}`, a `summary_prompt` pole `{tekst}`; `min_length_ratio` < `max_length_ratio` |
| generated-text | `text_sha256` jest skrótem pola `text`; `char_count` = liczba punktów kodowych; `rejected_attempts` obejmuje wszystkie próby przed przyjętą |
| step-result | `counts` zgodne z `items`; wektor cech ma tyle wartości, ile `FEATURE_NAMES`, i tylko liczby skończone; `failure` wyklucza wynik etapu; `model_sha256` = SHA-256 `model.ubj`; w TRAIN `human_max < ai_min` |
| dataset-manifest | `feature_names` = `FEATURE_NAMES` pakietu cech; `split_bucket` wynika z `group_key` (ADR-0026); w snapshocie treningowym brak rezerwy testowej, a `split` wynika z kubełka; grupa w jednej części; liczniki zgodne z członkami |
| evaluation-report | `promotable` = zaliczone wszystkie bramki blokujące; G6 zawsze blokująca; `delta` = challenger − champion; bez championa brak G1 i G3 i pól porównania; macierze pomyłek dokładnie dla ocenianych modeli |
| sample-record | `text_sha256` jest skrótem pola `text`; `char_count` = liczba punktów kodowych; kluczem próbki ludzkiej jest jej hash |
| model-metadata | `feature_names` = `FEATURE_NAMES`; ranking ważności jest permutacją cech, malejącą według `mean_abs_shap`; `human_max < ai_min`; `ood_min_features` nie większe niż liczba cech; `validation.n` = `n_human + n_ai`; metryki walidacyjne w granicach `policy_parameters`; `base_model` wtedy i tylko wtedy, gdy `run_id` = `null` |
| inference-log | wektor cech ma tyle wartości, ile `FEATURE_NAMES`, i tylko liczby skończone; `ood_features` i `top_features` tylko z `FEATURE_NAMES`; `token_count` jest `null` wtedy i tylko wtedy, gdy `error_code` = `TEXT_TOO_LONG` |

## Fikstury

`fixtures/{kontrakt}/*.json` są poprawne (schemat zamknięty i niezmienniki), `fixtures/{kontrakt}/invalid/*.json` schemat musi odrzucić, każdą z jednego, opisanego nazwą powodu. Hashe i kubełki w fiksturach są prawdziwe; liczby metryk, progi i nazwy w S3 są ilustracyjne. Fikstury `job-params` i `step-result` obejmują każdy etap, `evaluation-report` — porównanie z championem i import v1.1 bez championa, `inference-log` — ocenę całego tekstu, ocenę oknami i każdy kod odrzucenia, a `model-metadata` — artefakt v1.1 bez ponownego treningu i artefakt z etapu TRAIN zgodny z fiksturą wyniku TRAIN. Liczby tokenów i okien w `inference-log` są przybliżone, ale zgodne z regułami usługi (próg 300 tokenów, tryb okien powyżej 800).

## Uruchomienie

```bash
pip install -r contracts/requirements-test.txt
pytest -q -c contracts/pytest.ini contracts/tests
```

Ta sama walidacja po stronie Javy: `services/admin-api/src/test/java/detector/admin/contracts/PipelineContractFixturesTest.java` (`./mvnw verify`, walidator `com.networknt:json-schema-validator`). W CI: job `contracts` i job `admin-api` w `.github/workflows/ci.yml`.
