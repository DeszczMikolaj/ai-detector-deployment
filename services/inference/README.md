# Inference (Lambda)

`POST /evaluate` → cechy z `detector_features` → XGBoost → ocena „AI vs człowiek” + flaga OOD + wyjaśnienie wyniku (top 5 cech wg SHAP, ADR-0016).

- **Obraz** zawiera kod, zależności (`xgboost-cpu`, spaCy) i model spaCy `pl_core_news_md` (ADR-0015).
- **Model XGBoost** jest pobierany z S3 przy cold starcie (`MODEL_URI`, ADR-0012). Faza init sprawdza:
  - sumy SHA-256 z `checksums.json`,
  - wersję schematu cech i listę cech z `metadata.json` względem `detector_features` w obrazie,
  - nazwę i wersję modelu spaCy względem tego, na którym trenowano.

  Przy niezgodności init kończy się błędem i wersja nie przyjmuje ruchu.

## Kontrakt API
Zapytanie:
```json
{"text": "Tekst do oceny…"}
```
Odpowiedź `200`:
```json
{
  "label": "ai",
  "ai_probability": 0.9132,
  "threshold": 0.5,
  "out_of_distribution": false,
  "ood_features": ["Zipf_Slope"],
  "explanation": {
    "method": "shap_exact",
    "base_value": 0.0412,
    "top_features": [
      {"feature": "Avg_Sent_Len", "value": 21.5, "shap": 0.8123, "towards": "ai"},
      {"feature": "Zipf_Slope", "value": -1.02, "shap": -0.3311, "towards": "human"}
    ]
  },
  "model_version": "v1",
  "feature_schema_version": "2",
  "timing": {"cold_start": false, "init_seconds": null, "processing_ms": 85.3}
}
```

| Pole | Znaczenie |
|---|---|
| `label` | `ai` albo `human`. Wynik porównania `ai_probability` z progiem `threshold` z `metadata.json` |
| `ood_features` | cechy poza zakresem p1–p99 ze zbioru treningowego |
| `out_of_distribution` | `true`, gdy w `ood_features` są ≥ 3 cechy albo co najmniej jedna z 5 najważniejszych cech modelu (ADR-0007) |
| `explanation.top_features` | 5 cech o największym wpływie na wynik tej próbki, malejąco wg \|`shap`\|. `value` = wartość cechy, `shap` = wpływ w skali log-odds, `towards` = klasa, w stronę której cecha przesuwa wynik (`null`, gdy wpływ = 0) |
| `explanation.base_value` | wynik „średni” modelu (log-odds); `base_value` + suma wszystkich 38 wartości SHAP = logit wyniku |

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

**Najważniejsze cechy dla OOD:** ranking wg średniego |SHAP| z `metadata.json` (`feature_importance`, zapisuje go `train.py`). Artefakt `v1` go nie ma — wtedy ranking `total_gain` z modelu (log `init` → `ood_top_features_source`). Progi: `OOD_MIN_FEATURES`, `OOD_TOP_K`.

**Koszt wyjaśnienia (pomiar w Lambdzie, 2026-11-11, obraz `e044a90`, 3008 MB):** `shap_ms` 28,5–29,2 ms, `processing_ms` (cechy + predykcja + SHAP) ~48–50 ms warm. Kryterium ADR-0016 (< 50 ms na SHAP) spełnione — zostaje `SHAP_METHOD=exact`.

**Prezentacja w UI (ADR-0016):** nazwy cech i log-odds są nieczytelne dla użytkownika — UI potrzebuje słownika cech po polsku i powinno pokazywać kierunek („w stronę AI / człowieka”), nie surowe liczby. SHAP wyjaśnia, na co patrzy model, a nie dowodzi, że tekst jest AI.

## Zmienne środowiskowe
| Zmienna | Domyślnie | Opis |
|---|---|---|
| `MODEL_URI` | — (wymagana) | `s3://<bucket>/models/<wersja>/` albo katalog lokalny |
| `MODEL_WORKDIR` | `/tmp/model` | dokąd pobrać artefakt z S3 |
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
$env:ORIGIN_VERIFY_PARAM = "/ai-text-detector/inference/origin-verify"   # init czyta parametr z SSM (aws login)
$env:PYTHONPATH = "services\inference"
python -c "import json, pathlib; from app.handler import handler; t = pathlib.Path('contracts/inference/smoke-text.txt').read_text(encoding='utf-8'); print(handler({'body': json.dumps({'text': t})}, None)['body'])"
```

## Budowanie i wdrożenie
Patrz `infra/terraform/envs/dev/README.md`. Obraz budujemy **z katalogu głównego repo**, bo kontekst musi zawierać `packages/features`:
```powershell
docker build --platform linux/amd64 --provenance=false -f services/inference/Dockerfile -t "${repo}:$tag" .
```
