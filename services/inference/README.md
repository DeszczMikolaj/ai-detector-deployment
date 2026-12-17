# Inference (Lambda)

`POST /evaluate` → cechy z `detector_features` → XGBoost → skalibrowane prawdopodobieństwo, kategoria z progów artefaktu, flaga OOD i wyjaśnienie wyniku (top 5 cech wg SHAP, ADR-0016). Odpowiedź według kontraktu **1.1** (`contracts/inference`).

- **Obraz** zawiera kod, zależności (`xgboost-cpu`, spaCy, `py3langid`) i model spaCy `pl_core_news_md` (ADR-0015).
- **Model XGBoost** jest pobierany z S3 przy cold starcie (`MODEL_URI`, ADR-0012). Faza init sprawdza:
  - skrót `checksums.json` względem `MODEL_SHA256` z konfiguracji wersji (ADR-0023) — wersja Lambdy jest przypięta do wydanego artefaktu,
  - sumy SHA-256 plików z `checksums.json`,
  - wersję schematu cech i listę cech z `metadata.json` względem `detector_features` w obrazie,
  - nazwę i wersję modelu spaCy względem tego, na którym trenowano,
  - kalibrację, progi i `ood_min_features` z `metadata.json` (`contracts/pipeline/model-metadata.v1.schema.json`): `0 ≤ human_max < ai_min ≤ 1`, `a < 0` dla Platta, `1 ≤ m ≤ 38`, profil z p1 i p99.

  Przy niezgodności init kończy się błędem i wersja nie przyjmuje ruchu.

## Kontrakt API
Żądanie: `{"text": "…"}` (`contracts/inference/evaluate-request.v1.schema.json`). Odpowiedź `200`: `contracts/inference/evaluate-response.v1.schema.json`, przykłady w `contracts/inference/fixtures/ok-*.json`. Testy usługi walidują prawdziwe odpowiedzi tym schematem i niezmiennikami z `contracts/tests/invariants.py` (I5, I7, I8, tryb, OOD, U-19).

| Pole | Skąd |
|---|---|
| `document.logit` | surowy margines XGBoosta (log-szanse przed kalibracją) |
| `document.ai_probability` | Platt (ADR-0028 pkt 1): `p = 1 / (1 + exp(a · logit + b))`; `method: none` → `sigmoid(logit)` |
| `document.category` | z `p` i progów artefaktu (I5): `p ≤ human_max` → `human_style`, `p ≥ ai_min` → `ai_style`, inaczej `ambiguous` |
| `document.out_of_distribution`, `ood_features` | ≥ m = `ood_min_features` cech poza p1–p99 profilu treningu (WF-C-09, U-09); każda cecha z wartością, p1 i p99 |
| `document.token_count`, `char_count`, `sentence_count` | `count_tokens`, długość tekstu po normalizacji v1, zdania z tej samej (jedynej) analizy spaCy |
| `explanation.top_features` | 5 cech o największym \|SHAP\| (log-szanse, dodatni = w stronę AI); `percentile` — interpolacja liniowa między percentylami profilu (1, 5, 25, 50, 75, 95, 99), poza p1–p99 → 0 albo 100 |
| `explanation.rest_shap_sum` | suma SHAP pozostałych 33 cech: `base_value + Σ shap + rest_shap_sum = logit` (I7) |
| `model` | wersja z `MODEL_URI`, kalibracja, progi z `policy`, m — z artefaktu |
| `timing.init_seconds` | pole spoza schematu (tolerant reader): czas init przy zimnym starcie, do pomiarów |

Liczby są zaokrąglone do 6 miejsc; kategoria i `rest_shap_sum` są liczone z wartości po zaokrągleniu, więc I5 i I7 zachodzą dokładnie.

**Artefakt v1 (sprzed ADR-0028)** nie ma kalibracji, progów ani m. Usługa obsługuje go jako model bez kalibracji (`method: none`, U-19: UI pisze „wynik modelu”): `p = sigmoid(logit)` jak dotąd, `human_max = 0.5`, `ai_min` = najmniejsza liczba większa od 0,5 (kontrakt wymaga `human_max < ai_min`), czyli kategorie dokładnie jak przy jednym progu 0,5, bez `ambiguous`; m = 3 (ADR-0007).

### Tryb okien (> 800 tokenów; WF-C-05, WF-C-09, U-30, U-31)
Tekst do 800 tokenów jest oceniany w całości (`mode: whole`), dłuższy — oknami (`mode: windows`). Okna to wycinki **jednej** analizy spaCy (`detector_features.windows`), więc żądanie nigdy nie uruchamia spaCy drugi raz. Okna są potrzebne, bo cechy dynamiki (RQA, CRQA, NVG) są liczone na pierwszych 300 tokenach (U-08).

- **Podział:** okno zaczyna się na początku zdania i dobiera całe zdania do co najmniej 300 tokenów (zdanie dłuższe niż 300 tokenów jest oknem samo); następne okno zaczyna się od pierwszego zdania leżącego co najmniej 150 tokenów za początkiem poprzedniego; ostatnie okno to najkrótszy koniec tekstu z ≥ 300 tokenami, więc zawsze kończy się na końcu tekstu. Gdy zaczyna się mniej niż 150 tokenów za poprzednim, zastępuje je (o ile nie zostaje dziura).
- **Wynik:** cechy wszystkich okien w jednej macierzy, jedno wywołanie XGBoosta i SHAP. `logit` = średnia marginesów okien ważona liczbą tokenów; wektory SHAP uśredniane tak samo, więc `base_value + Σ shap + rest_shap_sum = logit` (I7). Kalibracja i kategoria — z uśrednionego logitu. `value` i `percentile` cech wyjaśnienia to średnie ważone okien.
- **OOD:** okno spełnia regułę, gdy ma co najmniej m cech poza p1–p99 **bez cech długości** (`Token_Count`, `Char_Length` — `LENGTH_FEATURES`); flaga dokumentu, gdy regułę spełnia co najmniej połowa okien (reguła „którekolwiek okno” zapalałaby flagę tym częściej, im dłuższy tekst). Lista: cechy poza zakresem w tych oknach, każda z najbardziej skrajną wartością (średnia mogłaby wrócić do zakresu); przy zgaszonej fladze lista jest pusta.
- **Koszt (pomiar lokalny, 2 vCPU, 2026-12-17):** tekst 20 000 znaków = 3372 tokeny, 19 okien, `processing_ms` ≈ 5,7–6,0 s. Prawie cały czas to `NVG_Avg_Path_Length` (networkx, czysty Python) — ok. 0,3 s na okno; analiza spaCy ≈ 0,3 s, SHAP < 1 ms. Mieści się w limicie Workera 28 s; pomiar w Lambdzie po wdrożeniu.

### Kontrole wejścia i błędy (#41, etap IV 6.2 kroki 1–4)
Kontrole są ułożone od najtańszej (`app/checks.py`), więc odrzucone żądanie **nie uruchamia pełnej analizy spaCy**. Błędy mają format RFC 9457 (`application/problem+json`) zgodny z `contracts/inference/problem.v1.schema.json` i fiksturami `problem-*.json`.

| Kolejność | Kontrola | Status, `code` | Pola rozszerzenia |
|---|---|---|---|
| 1 | nagłówek `X-Origin-Verify` (sekret Workera `web`) | `403 ORIGIN_NOT_ALLOWED` | — |
| 1 | treść: obiekt JSON z jednym polem `text` (niepusty string; inne pola → błąd, jak `additionalProperties: false`), tekst niepusty po normalizacji v1 | `400 INVALID_BODY` | — |
| 2 | długość surowego tekstu > `MAX_TEXT_CHARS` (punkty kodowe, jak `len()`), przed normalizacją | `413 TEXT_TOO_LONG` | `char_count`, `max_chars` |
| 3 | < 300 tokenów — `detector_features.count_tokens`, sam tokenizator (`make_doc`) | `422 TEXT_TOO_SHORT` | `token_count` (dokładna liczba), `min_tokens` |
| 4 | język inny niż polski | `422 TEXT_NOT_POLISH` | `detected_language` |
| — | błąd liczenia cech lub modelu | `500 INTERNAL` | — |

Każdy problem ma `request_id`: echo nagłówka `X-Request-Id` od Workera (UUID), a bez niego — identyfikator wywołania Lambdy. Analiza działa na tekście znormalizowanym regułą v1 (ADR-0026), więc `text_sha256` w logach to ten sam skrót co w pipeline'ie. Log odrzucenia (`event: reject`) zawiera kod, status, pola rozszerzenia i `request_id` — nigdy tekstu ani sekretu.

**Sekret `X-Origin-Verify`** jest czytany w fazie init z SSM (`ORIGIN_VERIFY_PARAM`, SecureString), nie ze zmiennej środowiskowej: konfigurację funkcji odczyta każda rola z uprawnieniem tylko do odczytu. Porównanie w stałym czasie (`hmac.compare_digest`). Parametr może mieć dwie wartości w osobnych liniach — na czas rotacji (`docs/runbooks/cloudflare.md`, krok 7); sekret jest czytany tylko przy init, więc ciepłe środowiska znają starą listę — zanim Worker przejdzie na nową wartość, trzeba wydać nową wersję Lambdy (nowe środowiska wykonawcze). Brak parametru albo zła liczba linii = błąd init (wersja nie przyjmie ruchu).

**Wywołanie bezpośrednie (IAM) nie sprawdza nagłówka.** Test dymny wydania (ADR-0023: `scripts/deploy_inference.py`, `LambdaSmokeTest` w admin-api) woła wersję Lambdy przez API Lambdy, z pominięciem API Gateway. Takie zdarzenie nie ma `requestContext`; każdy wyzwalacz HTTP (API Gateway, Function URL) go dodaje, a klient nie może go usunąć. Wywołującego uwierzytelnił już IAM (`lambda:InvokeFunction`), a nagłówek chroni publiczną ścieżkę przez bramę. Alternatywa — sekret Workera także dla roli admin-api — poszerzałaby jego ekspozycję.

**Wykrywanie języka: `py3langid`** (97 języków, model ~4 MB, ok. 2 ms na 20 000 znaków, ok. 0,4 s przy init). Lingua, której używa admin-api (U-05), ma w Pythonie paczkę 170 MB z modelami 75 języków — obraz Lambdy urósłby o kilkaset MB, co wydłuża zimny start i build. Koszt: dwa różne detektory w systemie; na polskich tekstach > 300 tokenów dają ten sam wynik, mogą się różnić na tekstach mieszanych. Ścieżka klienta używa wyłącznie tej usługi, a w admin-api kontrola języka przy przyjęciu próbki jest tylko ostrzeżeniem.

**Tekst kontrolny testów dymnych:** `contracts/inference/smoke-text.txt` (polski, 342 tokeny). Używają go `scripts/deploy_inference.py`, `deploy.yml` i — jako kopia — `LambdaSmokeTest` w admin-api.

**Koszt wyjaśnienia (pomiar w Lambdzie, 2026-11-11, obraz `e044a90`, 3008 MB):** `shap_ms` 28,5–29,2 ms, `processing_ms` (cechy + predykcja + SHAP) ~48–50 ms warm. Kryterium ADR-0016 (< 50 ms na SHAP) spełnione — zostaje `SHAP_METHOD=exact`.

**Prezentacja w UI (ADR-0016):** nazwy cech i log-odds są nieczytelne dla użytkownika — UI potrzebuje słownika cech po polsku i powinno pokazywać kierunek („w stronę AI / człowieka”), nie surowe liczby. SHAP wyjaśnia, na co patrzy model, a nie dowodzi, że tekst jest AI.

### Log ocen do SQS `inference-log` (#48; WF-C-16, WN-10)
Każda ocena i każde odrzucenie tekstu klienta (`TEXT_TOO_LONG`, `TEXT_TOO_SHORT`, `TEXT_NOT_POLISH`) daje jedną wiadomość w kolejce `inference-log` (`app/inference_log.py`, kontrakt `contracts/pipeline/inference-log.v1.schema.json`). Konsumentem jest admin-api (R07).

- **Bez tekstu klienta** (ADR-0006, WN-10): `text_sha256` i `char_count` tekstu znormalizowanego (normalization.v1 — da się porównać z `core.sample`), wynik i kategoria jak w odpowiedzi API, nazwy cech OOD i wyjaśnienia, wektor 38 cech (w trybie okien średnia ważona okien), `window_count`. Test znacznika: unikalny ciąg w tekście nie pojawia się ani w logach, ani w wiadomości.
- **Nie trafiają do logu:** `INVALID_BODY` i `ORIGIN_NOT_ALLOWED` (nie ma tekstu do oceny), tekst pusty po normalizacji (nie ma hasha), `INTERNAL` (zaburzałby agregaty dryfu, #75) i **wywołania bezpośrednie** — testy dymne wydania to nie ruch klientów.
- **`TEXT_TOO_LONG`:** limit długości działa przed normalizacją, więc tekst jest normalizowany dopiero po decyzji o 413, tylko na potrzeby hasha i `char_count`; `token_count` = `null`.
- **`mixed_content_flag` = `false`** przy każdej ocenie: kontrakt wymaga wartości logicznej, a wykrywanie treści mieszanej jest poza prototypem (U-24).
- **Wysyłka synchroniczna** (Lambda zamraża środowisko po odpowiedzi): limity 1 s połączenie, 2 s odczyt, 2 próby; ponowienie wysyła tę samą treść, z tym samym `created_at` (czas przyjęcia żądania), więc konsument odrzuci duplikat po `(created_at, request_id)`. **Błąd wysyłki nie psuje odpowiedzi** — trafia do logu CloudWatch jako `event: inference_log_failed` (kod błędu, `request_id`, bez tekstu).

## Zmienne środowiskowe
| Zmienna | Domyślnie | Opis |
|---|---|---|
| `MODEL_URI` | — (wymagana) | `s3://<bucket>/models/<wersja>/` albo katalog lokalny |
| `MODEL_SHA256` | — (wymagana) | SHA-256 `checksums.json` artefaktu (ADR-0023); ustawia procedura wydania (`scripts/deploy_inference.py`, admin-api), Terraform go nie zmienia |
| `MODEL_WORKDIR` | `/tmp/model` | dokąd pobrać artefakt z S3 |
| `INFERENCE_LOG_QUEUE_URL` | — (wymagana) | URL kolejki SQS `inference-log` (Terraform: `aws_sqs_queue.inference_log`) |
| `ORIGIN_VERIFY_PARAM` | — (wymagana) | nazwa parametru SSM z sekretem `X-Origin-Verify` (nie sam sekret); Terraform: `/ai-text-detector/inference/origin-verify` |
| `MAX_TEXT_CHARS` | `20000` | limit długości tekstu |
| `SHAP_METHOD` | `exact` | `exact` (TreeSHAP) albo `approx` (Saabas, ~5× szybsza) — ADR-0016 |
| `SPACY_MODEL` | `pl_core_news_md` | ustawiana w obrazie |

## Testy (z katalogu `services/inference`)
```powershell
pip install -r requirements.txt -r requirements-dev.txt ..\..\packages\features
pytest -q
```
Testy budują mały artefakt na losowych danych, a sekret z SSM podmieniają atrapą klienta boto3. Testy handlera są pomijane, jeśli nie ma modelu `pl_core_news_md`; testy problemów RFC 9457 (`tests/test_checks.py`) działają bez niego.

## Test z prawdziwym modelem, przed budowaniem obrazu
Uruchom w środowisku treningowym, z katalogu głównego repo. Sprawdza, czy artefakt z `train.py` przechodzi weryfikację w handlerze:
```powershell
pip install xgboost-cpu==3.4.1 py3langid==0.4.0   # lub zostaw xgboost z treningu
$env:MODEL_URI = "artifacts\model-v1"
$env:MODEL_SHA256 = (Get-FileHash artifacts\model-v1\checksums.json -Algorithm SHA256).Hash.ToLower()
$env:ORIGIN_VERIFY_PARAM = "/ai-text-detector/inference/origin-verify"   # init czyta parametr z SSM (aws login)
$env:INFERENCE_LOG_QUEUE_URL = "https://sqs.eu-north-1.amazonaws.com/0/lokalnie"  # wysyłka się nie uda — tylko log inference_log_failed
$env:PYTHONPATH = "services\inference"
python -c "import json, pathlib; from app.handler import handler; t = pathlib.Path('contracts/inference/smoke-text.txt').read_text(encoding='utf-8'); print(handler({'body': json.dumps({'text': t})}, None)['body'])"
```

## Budowanie i wdrożenie
Patrz `infra/terraform/envs/dev/README.md`. Obraz budujemy **z katalogu głównego repo**, bo kontekst musi zawierać `packages/features`:
```powershell
docker build --platform linux/amd64 --provenance=false -f services/inference/Dockerfile -t "${repo}:$tag" .
```
