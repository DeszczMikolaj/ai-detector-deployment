# Kontrakty między komponentami

Schematy JSON (Draft 2020-12), fikstury i testy kontraktów przekraczających granice komponentów i języków (ADR-0011, AGENTS.md zasada 8). Jedno źródło prawdy dla producenta i konsumenta: obie strony testują się względem tych samych plików.

## Mapa

| Nr | Kontrakt | Producent → konsument | Pliki | Właściciel schematu |
|---|---|---|---|---|
| C1 | `POST /evaluate` — żądanie i odpowiedź 200, wersja **1.1** | Worker `web` ↔ Lambda inference | `inference/evaluate-request.v1.schema.json`, `inference/evaluate-response.v1.schema.json` | M. Deszcz (producent), zatwierdza zmiany razem z P. Stangretem (konsument) |
| C2 | Błędy `/evaluate` (RFC 9457, `application/problem+json`) | Lambda → Worker `web` | `inference/problem.v1.schema.json` | jak C1 |
| — | Lista cech schematu v2 (eksport z `packages/features`) | `packages/features` → Worker `web` (słownik cech), testy | `features/feature-schema.v2.json` | zespół ML |
| C6, C7, … | Kontrakty pipeline'u (`job-params`, `sample-record`, `step-result`, `job-event`, `dataset-manifest`, `evaluation-report`, `inference-log`, `model-metadata`, `generated-text`) | admin-api ↔ workery, Lambda → admin-api | `pipeline/*.v1.schema.json`, mapa i kody błędów w [`pipeline/README.md`](pipeline/README.md) | R. Rubaszek, zmiany przegląda M. Deszcz |
| — | Normalizacja tekstu, `text_sha256` i kubełek podziału (reguła v1, ADR-0026) | admin-api (Java) ↔ workery i import korpusu (Python) | `text/normalization.v1.md`, `text/vectors.v1.json` | R. Rubaszek |

Specyfikacja procedury wydania usługi oceny i wspólne scenariusze testowe (ADR-0023) trafią do `inference/` w zadaniu M02. Wspólny tekst kontrolny testów dymnych (polski, > 300 tokenów): `inference/smoke-text.txt` — używają go `scripts/deploy_inference.py`, `deploy.yml` i (kopia) `LambdaSmokeTest` w admin-api.

## Zasady wersjonowania

1. **Wersja główna w nazwie pliku** (`*.v1.schema.json`), pełna wersja w polu `schema_version` odpowiedzi (`1.1`).
2. **Wersje 1.x są addytywne:** wolno dodać pole opcjonalne albo nową wartość wyliczenia, nie wolno usunąć pola, zmienić typu ani znaczenia. Schematy są otwarte (bez `additionalProperties: false`) — konsument ignoruje nieznane pola (*tolerant reader*), więc nowa wersja producenta nie psuje starszego konsumenta.
3. **Zmiana łamiąca** = nowy plik `*.v2.schema.json`, okres przejściowy, w którym konsument obsługuje obie wersje, i osobny PR z akceptacją obu stron.
4. **Najpierw kontrakt, potem kod:** PR zmieniający kontrakt (schemat + fikstury) jest scalany przed PR-ami producenta i konsumenta.
5. Fikstury są ścisłe: test sprawdza je wersją schematu bez dodatkowych pól, więc literówka w fiksturze nie przejdzie.

## Fikstury `inference/fixtures/`

| Plik | Przypadek |
|---|---|
| `request-ok.json` | poprawne żądanie |
| `ok-whole-human.json` | tekst ≤ 800 tokenów, `human_style`, model skalibrowany |
| `ok-whole-ai.json` | `ai_style`, zimny start (`timing.cold_start = true`) |
| `ok-whole-ambiguous.json` | `ambiguous`, tekst blisko dolnej granicy 300 tokenów |
| `ok-windows-ai-ood.json` | tekst > 800 tokenów (`mode = windows`), flaga OOD z 3 cechami |
| `ok-uncalibrated.json` | model bez kalibracji (`method = none`) — UI pisze „wynik modelu” (U-19) |
| `problem-*.json` | każdy kod błędu handlera: `INVALID_BODY`, `ORIGIN_NOT_ALLOWED`, `TEXT_TOO_LONG`, `TEXT_TOO_SHORT`, `TEXT_NOT_POLISH`, `INTERNAL` |
| `invalid/*.json` | odpowiedzi, które schemat **musi odrzucić** (test obsługi naruszenia kontraktu po stronie Workera → 502) |

Progi i liczby w fiksturach są **ilustracyjne**. Docelowe wartości (`ai_min`, `human_max`, `ood_min_features`, kalibracja) pochodzą z artefaktu modelu v1.1 (zadanie R04, ADR-0020, ADR-0021, ADR-0028).

## Niezmienniki (poza JSON Schema)

`tests/invariants.py` sprawdza dla każdej odpowiedzi 200:

| Nr | Reguła |
|---|---|
| I5 | `category` wynika z `ai_probability` i progów: ≤ `human_max` → `human_style`, ≥ `ai_min` → `ai_style`, inaczej `ambiguous` |
| I7 | `top_features` malejąco według \|shap\|; `base_value + Σ shap + rest_shap_sum = logit` (±1e-4) |
| I8 | nazwy cech należą do schematu `feature_schema_version` |
| tryb | `mode = whole` ⇔ `token_count ≤ 800` (WF-C-05) |
| OOD | w trybie `whole`: flaga ⇔ liczba cech poza p1–p99 ≥ `ood_min_features`; w trybie `windows` bez cech długości (U-31) |
| U-19 | bez kalibracji `ai_probability = sigmoid(logit)` |

I9 (zakres percentyla) wymusza schemat; I10 (determinizm) sprawdzają testy usługi oceny na prawdziwych tekstach.

## Uruchomienie

```bash
pip install -r contracts/requirements-test.txt
pytest -q -c contracts/pytest.ini contracts/tests
```

W CI: job `contracts` w `.github/workflows/ci.yml` (bez dostępu do AWS, bez spaCy).

## Jak używają tego konsumenci i producenci

- **Lambda inference (M04):** testy `services/inference` walidują prawdziwe odpowiedzi schematem `evaluate-response.v1` i wywołują `check_response()` z `contracts/tests/invariants.py`.
- **Worker web (P07, P11):** schemat jest kompilowany do walidatora (`@cfworker/json-schema`), każda fikstura `ok-*` renderuje się bez błędu, każda z `invalid/` daje 502; typy TypeScript generowane ze schematu.
- **Słownik cech (P12):** test pokrycia porównuje słownik z `features/feature-schema.v2.json`.
