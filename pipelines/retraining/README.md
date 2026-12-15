# Trening modelu i eksport artefaktu

`train.py` — liczy cechy pakietem `detector_features` (schemat v2), trenuje XGBoost z najlepszymi hiperparametrami z `ai-text-recognition` (Optuna) i zapisuje **kompletny artefakt modelu** do wdrożenia na Lambdzie (ADR-0012).

Na razie uruchamiany ręcznie (lokalnie). Docelowo ten sam kod będzie krokiem treningu w AWS Batch (ADR-0003, ADR-0010) — zakres opisuje `docs/design/retraining-pipeline-brief.md`.

## Uruchomienie (PowerShell, z katalogu głównego repo)
```powershell
python -m venv .venv
.venv\Scripts\Activate.ps1
pip install -r pipelines/retraining/requirements.txt

python pipelines/retraining/train.py `
  --data   "G:\...\ai-text-recognition\2025-smigiel\data\train\data.tsv" `
  --labels "G:\...\ai-text-recognition\2025-smigiel\data\train\labels.tsv" `
  --out    artifacts\model-v1
```
Szybki test na pierwszych 200 próbkach: dodaj `--limit 200 --out artifacts\test`.

Liczenie cech jest najdłuższym krokiem. Wynik trafia do `features.csv` w katalogu `--out` i jest używany ponownie przy kolejnym uruchomieniu z tym samym `--out` (np. po zmianie hiperparametrów). Przyspieszenie: `--n-process 4` (równoległe przetwarzanie spaCy).

## Artefakt (`--out`)
| Plik | Zawartość | Do S3? |
|---|---|---|
| `model.ubj` | model XGBoost (natywny format binarny) | tak |
| `feature_profile.json` | percentyle p1–p99, min/max, średnia per cecha na zbiorze treningowym — flaga OOD (ADR-0007) | tak |
| `metadata.json` | schemat i lista cech, wersje (spaCy, model językowy, xgboost, pakiet cech), hiperparametry, podział danych, metryki holdout, **ranking ważności cech wg średniego \|SHAP\| na holdoucie** (flaga OOD — ADR-0007, ADR-0016), hashe danych wejściowych, commit | tak |
| `checksums.json` | SHA-256 trzech plików powyżej — Lambda weryfikuje je przy starcie (ADR-0012) | tak |
| `features.csv` | cache cech dla wszystkich próbek, z poprawnym nagłówkiem (38 cech + `label`) | **nie** |

Katalog `artifacts/` jest w `.gitignore` (AGENTS.md, zasada 3).

## Wysłanie artefaktu do S3
Każda wersja trafia do nowego prefiksu `models/<wersja>/` i nie jest później nadpisywana (ADR-0012). `features.csv` zostaje lokalnie.

Polityka bucketa (ADR-0023, U-22) **wymusza** to w `models/`: zapis przechodzi tylko z nagłówkiem `If-None-Match: *` („utwórz, jeśli nie istnieje”), a usuwanie jest zabronione. `aws s3 cp` nie wysyła tego nagłówka, więc pliki wysyłamy pojedynczo przez `s3api` (AWS CLI v2):
```powershell
$bucket = terraform -chdir=infra\terraform\envs\dev output -raw artifacts_bucket_name
$version = "v2"
foreach ($f in "model.ubj", "feature_profile.json", "metadata.json", "checksums.json") {
  aws s3api put-object --bucket $bucket --key "models/$version/$f" --body "artifacts\model-$version\$f" --if-none-match "*"
}
aws s3 ls "s3://$bucket/models/$version/"     # oczekiwane 4 pliki
```
Błąd `PreconditionFailed` (412) = plik pod tym kluczem już istnieje — wersji nie nadpisujemy, użyj nowej. `AccessDenied` = brak nagłówka `--if-none-match`. Kod zapisujący do `models/` (worker treningu) ustawia ten sam nagłówek: `IfNoneMatch="*"` w boto3; ponowienie po przerwaniu (Spot) traktuje 412 jako sukces tylko wtedy, gdy suma SHA-256 istniejącego pliku się zgadza. Wysyłka w częściach (multipart) jest dziś w `models/` zablokowana: `CreateMultipartUpload` i `UploadPart` nie przyjmują nagłówków warunkowych, więc reguła polityki odrzuca je jako zapis bez `If-None-Match`. Pliki modelu są małe i idą jednym `PutObject`; gdyby worker treningu wysyłał w częściach, polityka potrzebuje wyjątku dla tych operacji (klucz warunku `s3:ObjectCreationOperation`, dokumentacja S3 „Enforce conditional writes”). Z tego samego powodu w `models/` nie działa `CopyObject` bez nagłówka.

## Punkt pracy i metryki ewaluacji (`evaluation.py`)
Biblioteka wspólna dla artefaktu v1.1 (R04) i workerów TRAIN / EVALUATE (R06): kalibracja Platta, progi `ai_min` i `human_max`, parametr `m` reguły OOD (ADR-0028) oraz metryki raportu (ADR-0021: TPR przy ustalonym FPR, ROC-AUC, PR-AUC, ECE z 10 przedziałów, Brier, F1-macro, MCC). Operuje wyłącznie na tablicach numpy, a wynik ma nazwy pól z kontraktów `model-metadata.v1` i `evaluation-report.v1`; test integracyjny wstawia go do fikstury kontraktu i sprawdza schemat oraz niezmienniki z `contracts/tests/`.

Testy (dane syntetyczne, bez spaCy i XGBoosta; w CI krok „Pipeline douczania” joba „Testy Pythona”):
```bash
cd pipelines/retraining
pip install -r requirements-dev.txt   # plus pakiet cech albo samo numpy
pytest -q
```

## Metryki
Stratyfikowany podział 80/20 (`--test-size`, `--seed`), metryki na holdout: accuracy, F1 macro, MCC, ROC-AUC — zapisane w `metadata.json`. Protokół porównania champion vs challenger (stały zbiór testowy, próg promocji) — do ustalenia w briefie retrainingu (pytania 18–22).
