# worker — etapy pipeline'u douczania w AWS Batch

Obraz dla etapów **VALIDATE, EXTRACT, TRAIN, EVALUATE** (GENERATE z llama.cpp ma osobny obraz — M09). Każdy etap to
osobna definicja zadania Batch (`ai-text-detector-<etap>`) z własną rolą IAM: etap czyta i pisze tylko swoje prefiksy
S3 i nie ma poświadczeń bazy (zasada P1). Kontrakty wejścia i wyjścia: `contracts/pipeline/` (R01).

Stan: **infrastruktura i tryb `self-test` (#39)**. Logika etapów: VALIDATE i EXTRACT — M10, GENERATE — M09,
TRAIN i EVALUATE — R. Rubaszek. W trybie `run` etap kończy się dziś kodem 3 („nie zaimplementowano”).

## Wywołanie

Definicja zadania uruchamia `python -m detector_worker --step <etap> --mode Ref::mode --params-uri Ref::params_uri
--run-id Ref::run_id`; wartości przychodzą z parametrów `SubmitJob` (admin-api, `BatchJobPort`).

| Tryb | Co robi | Kod wyjścia |
|---|---|---|
| `run` | etap pipeline'u według `params.json` (`job-params.v1`) | 0 — sukces; 2 — brak `--params-uri`/`--run-id`; 3 — etap niezaimplementowany |
| `self-test` | zapis `runs/<run_id>/steps/<etap>/selftest.json` (musi się udać), zapis do prefiksu innego etapu (musi dać `AccessDenied`); dostęp do IMDS tylko raportowany (`selftest_imds_reachable_warning`) | 0 — izolacja S3 zgodna z oczekiwaniem, 1 — nie |

Logi: jedna linia JSON na zdarzenie, w CloudWatch w grupie `/ai-text-detector/batch`. Bez treści tekstów.

Środowisko joba: `ARTIFACTS_BUCKET`, `JOB_EVENTS_QUEUE_URL` i `IMAGE_DIGEST` (digest obrazu z ECR) z definicji zadania
oraz `GIT_COMMIT` wbudowany w obraz argumentem buildu. Dwie ostatnie wartości worker zapisuje w `step-result.v1`
(`image_digest`, `git_commit`). Obraz zbudowany lokalnie bez `--build-arg GIT_COMMIT=…` ma pustą zmienną.

**IMDS (świadomy skrót).** Batch uruchamia kontenery na EC2 w sieci hosta, więc limit przeskoków 1 w launch template
nie odcina kontenera od metadanych instancji (sprawdzone na dev 05.12). Kontener mógłby pobrać klucze roli instancji
(`AmazonEC2ContainerServiceforEC2Role`: ECR, rejestracja w ECS, logi — bez S3 i bazy); boto3 i tak używa roli etapu,
bo zmienna `AWS_CONTAINER_CREDENTIALS_RELATIVE_URI` ma pierwszeństwo przed IMDS. Produkcyjnie: reguła `iptables`
w skrypcie startowym instancji, wpuszczająca do `169.254.169.254` tylko roota (agent ECS), przy workerach działających
bez roota.

## Self-test na dev

```bash
for step in validate extract train evaluate; do
  aws batch submit-job --job-name "selftest-$step" --job-queue ai-text-detector-spot \
    --job-definition "ai-text-detector-$step" --parameters mode=self-test
done
aws batch list-jobs --job-queue ai-text-detector-spot --filters name=JOB_NAME,values=selftest-*
```

Pierwszy job czeka kilka minut na start instancji Spot (skalowanie od zera). GENERATE ma definicję zadania na tym
samym obrazie do czasu M09 — self-test działa także dla niego.

## Testy

```bash
cd services/worker
pip install -r requirements.txt -r requirements-dev.txt
pytest -q
```
