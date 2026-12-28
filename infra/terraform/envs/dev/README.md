# Środowisko `dev`

Infrastruktura projektu w regionie `eu-north-1`. Stan w buckecie z `../../bootstrap`.

Obecnie:
- **inference** (ADR-0004, ADR-0012) — ECR + Lambda (spaCy + XGBoost, model championa z S3 `models/<inference_model_version>/`) + API Gateway (HTTP API) z aliasem `champion`; kontrakt API: `services/inference/README.md`; sekret `X-Origin-Verify` w SSM `/ai-text-detector/inference/origin-verify` (SecureString, wartość *write-only* generowana przez Terraform, odczyt tylko dla roli Lambdy i administratorów),
- **bucket artefaktów ML** (`artifacts.tf`, ADR-0012, ADR-0014) — modele, zbiory danych, wagi LLM, backupy.
- **log ocen** (`inference_log.tf`, #48) — SQS `ai-text-detector-inference-log` (retencja 14 dni, long polling, SSE) z DLQ `ai-text-detector-inference-log-dlq` (po 5 nieudanych odbiorach, alarm `ai-text-detector-inference-log-dlq-not-empty`). Producent: Lambda inference (tylko `sqs:SendMessage`, zmienna `INFERENCE_LOG_QUEUE_URL`), format `contracts/pipeline/inference-log.v1.schema.json`; konsument: admin-api (R07, zapis do `obs.inference_log`), uprawnienia do odbioru w polityce roli panelu (`admin_api.tf`, `ConsumeInferenceLog`).

## Zmienne przy każdym `plan` (ważne)
Terraform nie pamięta wartości `-var` z poprzednich uruchomień. Dopóki tag obrazu nie przychodzi z CI, **każdy** `plan` musi podawać aktualne wartości:
```powershell
terraform plan -var "inference_image_tag=<obecny tag>" -out dev.tfplan
```
Bez tego `inference_image_tag` wraca do `null`, a plan **usuwa** Lambdę i API Gateway. Obecny tag: `aws lambda get-function --function-name ai-text-detector-inference --qualifier champion --query Code.ImageUri --output text`.
Zasada: przy zmianie niezwiązanej z inference oczekujemy `0 to change, 0 to destroy`; inaczej nie robimy `apply`.

## Wdrożenie przez CI (domyślne)
Merge do `main` zmieniający `services/inference/**`, `packages/features/**` lub `infra/terraform/envs/**` uruchamia workflow **Deploy** (`.github/workflows/deploy.yml`, ADR-0017):

1. job czeka na zatwierdzenie w Environment `dev`: **Actions → Deploy → Review deployments → Approve**,
2. obraz jest budowany tylko wtedy, gdy zmienił się kod obrazu (tag = 7 znaków SHA commita); w przeciwnym razie zostaje obraz obecnego championa,
3. `terraform plan` → **bezpiecznik**: plan usuwający jakikolwiek zasób przerywa wdrożenie; usunięcie przechodzi tylko przy ręcznym uruchomieniu (**Actions → Deploy → Run workflow**) z `allow_destroy` — po przeglądzie planu w komentarzu PR; lista usuniętych zasobów trafia do podsumowania → `apply`,
4. **tylko gdy `apply` opublikował nową wersję Lambdy:** `scripts/deploy_inference.py`, czyli rozgrzanie, test dymny i przełączenie aliasu `champion`,
5. **zawsze:** test publicznego `POST /evaluate` przez API Gateway z nagłówkiem `X-Origin-Verify` (sekret z SSM) i tekstem kontrolnym `contracts/inference/smoke-text.txt`: HTTP 200 w kształcie kontraktu 1.1 (`schema_version` 1.x, `document.category`, `document.ai_probability`, 5 cech w `explanation`, oczekiwany `model.version`); dla pustego tekstu 400, a bez nagłówka 403. Wykrywa też zmiany, które psują inference bez nowej wersji Lambdy, np. IAM, throttling czy integrację API Gateway. Po rollbacku do wersji sprzed #41 (bez kontroli nagłówka) test 403 nie przejdzie — to celowy alarm.

Podsumowanie (obraz, wynik planu, wersja aliasu przed → po, komenda rollbacku) jest w zakładce *Summary* uruchomienia.
Ponowne wdrożenie bez commita: **Actions → Deploy → Run workflow** (opcja „Zbuduj obraz” buduje obraz z bieżącego `main`).
Rollback: lokalnie `python scripts/deploy_inference.py --version <poprzednia>` (numer jest w podsumowaniu).

Kroki ręczne poniżej zostają na pierwsze wdrożenie i sytuacje awaryjne.

## Kolejność pierwszego wdrożenia (PowerShell, z katalogu głównego repo)

### 1. Repozytorium ECR
```powershell
cd infra\terraform\envs\dev
terraform init
terraform plan -out dev.tfplan      # oczekiwane: 3 zasoby ECR (repo, lifecycle, policy)
terraform apply dev.tfplan
$repo = terraform output -raw inference_repository_url
cd ..\..\..\..
```

### 2. Obraz → ECR
```powershell
$region = "eu-north-1"
$registry = $repo.Split("/")[0]
aws ecr get-login-password --region $region | docker login --username AWS --password-stdin $registry
$tag = git rev-parse --short HEAD
docker build --platform linux/amd64 --provenance=false -f services\inference\Dockerfile -t "${repo}:$tag" .
docker push "${repo}:$tag"
docker images "${repo}"             # rozmiar obrazu
```
`--provenance=false` jest wymagane — Lambda nie przyjmuje indeksów obrazów z atestacjami budowanymi domyślnie przez buildx.
Kontekst budowania to katalog główny repo (obraz potrzebuje `packages/features`); co do niego trafia, określa `services/inference/Dockerfile.dockerignore`.

### 3. Lambda + API Gateway (konfiguracja)
Model championa musi już leżeć w S3 pod `models/<inference_model_version>/` (domyślnie `v1`; wysyłka: `pipelines/retraining/README.md`).
```powershell
cd infra\terraform\envs\dev
terraform plan -var "inference_image_tag=$tag" -out dev.tfplan
terraform apply dev.tfplan
```
**Terraform nie wydaje wersji (ADR-0023).** Obraz (`image_uri`) i model (`MODEL_URI`, `MODEL_SHA256`) ustawia tylko przy tworzeniu funkcji — potem są w `ignore_changes`; wersji nie publikuje (`publish = false`), a aliasu `champion` nie przełącza. `apply` zmienia jedynie konfigurację `$LATEST` (pamięć, timeout, pozostałe zmienne), której klienci nie widzą, dopóki krok 4 nie opublikuje z niej wersji.

`-var inference_image_tag` trzeba podawać przy każdym planie (bez niego plan chce usunąć Lambdę); nowy tag nie daje diffu. Źródłem prawdy o obrazie, modelu i wersji championa jest AWS:
```powershell
aws lambda get-alias --function-name ai-text-detector-inference --name champion --query FunctionVersion
aws lambda get-function --function-name ai-text-detector-inference --qualifier champion --query Code.ImageUri
```

### 4. Wydanie: publikacja wersji, test dymny, alias
Procedurę wydania docelowo wykonuje admin-api (#36); do tego czasu — przejściowo — skrypt (w CI robi to `deploy.yml`):
```powershell
cd ..\..\..\..
uv pip install "boto3[crt]"   # jednorazowo; [crt] jest potrzebne do logowania przez `aws login`
python scripts/deploy_inference.py --image-tag $tag
```
Skrypt:
1. ustawia obraz w `$LATEST` (`UpdateFunctionCode` z `RevisionId`), wpisuje `MODEL_SHA256` = SHA-256 `checksums.json` spod `MODEL_URI` (usługa oceny bez niego nie startuje, ADR-0023) i publikuje wersję (`PublishVersion` z `CodeSha256` i `RevisionId`); ten sam tag co champion = wydanie samej konfiguracji zmienionej w kroku 3,
2. rozgrzewa nową wersję bezpośrednio, z pominięciem API Gateway (do 6 prób, aż odpowie `200`) — pierwsze uruchomienia świeżego obrazu mogą przekroczyć limit init 10 s i dać klientom **503** (spike `docs/spikes/2026-11-03-inference-lambda-cold-start.md`, pomiar 2),
3. robi test dymny — 3 oceny tekstu kontrolnego (`contracts/inference/smoke-text.txt`; kontrakt 1.1: kategoria, prawdopodobieństwo, 5 cech w `explanation`, `model.version` z `MODEL_URI` tej wersji) i odrzucenie pustego tekstu (`400`),
4. przełącza alias `champion` (z `RevisionId` — nie nadpisze równoległej zmiany),
5. nadaje obrazowi wersji tag `champion-N` w ECR. Reguła cyklu życia o najwyższym priorytecie zachowuje 10 ostatnich obrazów `champion-*`, a pozostałe reguły („10 ostatnich obrazów”, „nieotagowane po 1 dniu”) ich nie usuwają — rollback do jednej z 10 ostatnich wersji championa zawsze ma obraz (ADR-0023, U-22). Jeśli tagowanie się nie uda, skrypt kończy się kodem 2 (alias już przełączony) — wtedy powtórz go z `--version N`.

Przy błędzie alias zostaje bez zmian. **Rollback:** `python scripts/deploy_inference.py --version N` (skrypt na końcu każdego wydania wypisuje komendę powrotu). `--no-switch` — tylko test.

### 5. Sprawdzenie przez API
```powershell
cd infra\terraform\envs\dev
$url = terraform output -raw evaluate_url
# sekret X-Origin-Verify (bez niego 403) i tekst > 300 tokenów (krótszy → 422); sekretu nie zapisuj do pliku
$secret = (aws ssm get-parameter --name /ai-text-detector/inference/origin-verify --with-decryption --query Parameter.Value --output text).Split("`n")[0]
$text = Get-Content -Raw -Encoding UTF8 ..\..\..\..\contracts\inference\smoke-text.txt
$body = @{ text = $text } | ConvertTo-Json -Compress
Invoke-RestMethod -Method Post -Uri $url -Headers @{ "X-Origin-Verify" = $secret } -ContentType "application/json; charset=utf-8" -Body ([Text.Encoding]::UTF8.GetBytes($body)) | ConvertTo-Json -Depth 6
```
Szczegóły z CloudWatch (linie `REPORT`: `Init Duration`, `Duration`, `Max Memory Used`; logi `evaluate`: `processing_ms`, `shap_ms`):
```powershell
aws logs tail /aws/lambda/ai-text-detector-inference --since 15m --format short | Select-String "REPORT|shap_ms"
```

## Bucket artefaktów
Nazwa: `terraform output -raw artifacts_bucket_name` (`ai-text-detector-artifacts-<konto>-eu-north-1`).

Konwencja prefiksów:

| Prefiks | Zawartość | Zasada |
|---|---|---|
| `models/<wersja>/` | `model.ubj`, `feature_profile.json`, `metadata.json`, `checksums.json` | zapis tylko z `If-None-Match: *`, bez usuwania — **wymuszane polityką** |
| `datasets/<nazwa>/<wersja>/` | `data.tsv`, `labels.tsv`, `manifest.json` | zapis raz; bez usuwania (polityka); najpierw sprawdzić licencję zbioru |
| `llm/<rodzina>/<wersja>/` | wagi lokalnych LLM (ADR-0014) | zapis raz; bez usuwania (polityka) |
| `runs/<id>/` | dane robocze przebiegów douczania (eksport, wyniki etapów) — zapisuje admin-api i workery | nadpisywalne |
| `generated/<generator>/<szablon>/` | pamięć podręczna tekstów GENERATE (worker pomija gotowe klucze po przerwaniu Spot) | zapisuje tylko worker GENERATE |
| `backups/` | `pg_dump` bazy (ADR-0005) | — |

Zabezpieczenia: brak dostępu publicznego, wersjonowanie (poprzednie wersje znikają po 90 dniach — `artifacts_noncurrent_retention_days`), szyfrowanie SSE-S3, tylko HTTPS, `prevent_destroy`.

Niezmienność (ADR-0023, U-22): polityka bucketa zabrania usuwania obiektów w `models/`, `datasets/`, `llm/` — każdemu, także administratorom i CI — oraz zapisu w `models/` bez `If-None-Match: *` (procedura wysyłki: `pipelines/retraining/README.md`). Integralność `datasets/` i `llm/` chronią ich `manifest.json` i SHA-256 w katalogu wag (ADR-0014). **Wyjątek awaryjny:** `-var artifacts_allow_delete=true` zdejmuje zakaz usuwania na czas jednej świadomej operacji; potem apply z domyślnym `false`.

## AWS Batch (ścieżka administracyjna)
`batch.tf` (ADR-0003, ADR-0010): workery generacji próbek AI, treningu i ewaluacji. Nie dotyczy oceny tekstu przez klienta (Lambda).

| Kolejka | Compute environment | Kiedy |
|---|---|---|
| `ai-text-detector-spot` | EC2 Spot, `SPOT_CAPACITY_OPTIMIZED` | domyślnie |
| `ai-text-detector-ondemand` | EC2 On-Demand, `BEST_FIT_PROGRESSIVE` | tryb awaryjny (przełącznik w panelu admina), prezentacja |

- `min_vcpus = 0`: bez zadań nie działa żadna instancja i nic nie kosztuje. Pojemność: `batch_max_vcpus` (domyślnie 16, quota konta 40).
- Rodziny instancji: `batch_instance_types` (`m7i`, `m7a`, `m6i`, `c7i`) z szybką pamięcią. Tylko rodziny dostępne w Batch w `eu-north-1`: przy niedostępnej rodzinie `apply` kończy się błędem `Instance type can only be one of [...]`.
- Zadanie zablokowane w `RUNNABLE` (brak pojemności, błędna konfiguracja) jest anulowane po `batch_runnable_timeout_s` (15 min).
- Sieć: domyślny VPC, publiczne podsieci, security group tylko z wyjściem HTTPS, bez ruchu przychodzącego. **Świadomy skrót:** pozwala uniknąć NAT Gateway. Produkcyjnie: prywatne podsieci i VPC endpoints.
- Instancje startują z launch template `ai-text-detector-batch-workers`: **IMDSv2** (tylko z tokenem), limit przeskoków 1 i szyfrowany dysk gp3 `batch_root_volume_gb` (50 GB: obrazy, wagi LLM, pliki robocze). **Świadomy skrót:** Batch uruchamia kontenery w sieci hosta, więc limit przeskoków nie odcina ich od IMDS (rola instancji ma tylko uprawnienia agenta ECS, bez S3 i bazy) — szczegóły w `services/worker/README.md`.

### Etapy pipeline'u (`batch_jobs.tf`, #39)
Definicja zadania `ai-text-detector-<etap>` i rola `ai-text-detector-worker-<etap>` na etap; obraz `ai-text-detector/worker` (`services/worker`). Workery nie mają poświadczeń bazy (zasada P1). Rola etapu pisze tylko do `runs/*/steps/<etap>/*`; wyjątki to `models/*` dla TRAIN i `runs/*/evaluate/*` dla EVALUATE, czyli miejsce raportu ewaluacji z kontraktu `evaluation-report.v1`. Definicja zadania przekazuje workerowi zmienną `IMAGE_DIGEST`, czyli digest obrazu wskazanego tagiem, odczytany przez Terraform z ECR (tagi są niezmienne), a obraz zawiera zmienną `GIT_COMMIT` z argumentu buildu w `deploy.yml`. Obie wartości trafiają do `step-result.v1`. Logi: `/ai-text-detector/batch` (30 dni).

| Etap | vCPU / pamięć | Limit (próba) | Próby | Odczyt S3 | Zapis S3 |
|---|---|---|---|---|---|
| validate | 2 / 4 GiB | 20 min | 2 | `runs/*/input/`, `runs/*/steps/validate/` | `runs/*/steps/validate/` |
| generate | 8 / 14 GiB | 120 min | 5 | jw. dla generate + `llm/`, `generated/` | `runs/*/steps/generate/`, `generated/` |
| extract | 4 / 8 GiB | 60 min | 2 | `runs/*/input/`, `runs/*/steps/extract/` | `runs/*/steps/extract/` |
| train | 4 / 8 GiB | `batch_train_timeout_s` | 2 | `datasets/`, `runs/*/steps/train/` | `runs/*/steps/train/`, `models/` |
| evaluate | 2 / 4 GiB | `batch_evaluate_timeout_s` | 2 | `models/`, `datasets/`, `runs/*/steps/evaluate/` | `runs/*/steps/evaluate/` |

Ponowienie tylko po przerwaniu instancji Spot (`Host EC2*`); błąd kodu kończy job (tab. 26). Parametry `SubmitJob`: `mode` (`run`/`self-test`), `params_uri`, `run_id`. Zasoby GENERATE do korekty po pomiarze PO-05 (M05); GENERATE dostanie własny obraz z llama.cpp (M09).

**Wdrożenie dwuetapowe:** pierwszy apply tworzy repozytorium ECR, role, launch template i grupę logów; definicje zadań powstają dopiero przy `worker_image_tag`. Potem: Actions → Deploy → Run workflow z `build_worker=true` (build, push, definicje zadań). Kolejne zmiany w `services/worker` lub `packages/features` budują obraz automatycznie, a Terraform rejestruje nowe rewizje definicji.

**Obraz GENERATE (#44):** etap `generate` ma własny obraz z llama.cpp (`services/generator`, repozytorium `ai-text-detector/generator`, zmienna `generator_image_tag`). Dopóki tagu nie ma, definicja `generate` używa obrazu workera. Pierwszy deploy tworzy repozytorium; potem Run workflow z `build_generator=true` — Terraform przełącza definicję `generate` na obraz generatora (nowa rewizja). Wagi modeli nie są w obrazie: lustro `llm/` (`scripts/mirror_llm.sh`), SHA-256 sprawdzany przed startem.

**Self-test** (rola pisze tylko do swojego prefiksu; dostęp do IMDS tylko raportowany) — polecenia w `services/worker/README.md`. Oczekiwany wynik: job `SUCCEEDED`, w logu `selftest_passed` (i `selftest_imds_reachable_warning`), w S3 tylko `runs/selftest/steps/<etap>/selftest.json`.

### Zdarzenia jobów (`events.tf`, #40)
- **SQS `ai-text-detector-job-events`** (retencja 14 dni, long polling 20 s, SSE): zmiany stanu jobów z naszych kolejek (reguła EventBridge `ai-text-detector-batch-job-state`, surowe zdarzenie `source = aws.batch`) i postęp workerów (`source = worker`, `JOB_EVENTS_QUEUE_URL` w definicjach zadań). Format: `contracts/pipeline/job-event.v1.schema.json`. Konsument: admin-api (R. Rubaszek), deduplikacja po `event_id`.
- **DLQ `ai-text-detector-job-events-dlq`**: po 5 nieudanych przetworzeniach albo gdy EventBridge nie dostarczy zdarzenia.
- **Alarmy** (bez powiadomień — stan w konsoli CloudWatch → Alarms):
  - `ai-text-detector-job-events-dlq-not-empty` — wiadomości w DLQ,
  - `ai-text-detector-batch-job-stuck` — job anulowany po 15 min w `RUNNABLE` (`statusReason` zaczyna się od `Canceled by JobStateTimeLimit action`, powód `CAPACITY:…`/`MISCONFIGURATION:…`); szczegóły w logu `/aws/events/ai-text-detector-batch-job-stuck`.

Podgląd zdarzeń (bez usuwania — wiadomość wraca do kolejki po 60 s):
```powershell
$q = terraform -chdir=infra\terraform\envs\dev output -raw job_events_queue_url
aws sqs receive-message --queue-url $q --max-number-of-messages 10 --wait-time-seconds 10 --query "Messages[].Body" --output text
```

Sprawdzenie po wdrożeniu (oba środowiska `VALID`, kolejki `ENABLED`, zero instancji):
```powershell
aws batch describe-compute-environments --query "computeEnvironments[].[computeEnvironmentName,status,state,computeResources.desiredvCpus]" --output table
aws batch describe-job-queues --query "jobQueues[].[jobQueueName,status,state]" --output table
```

## Panel administratora (`admin_ec2.tf`, #45)
EC2 `t3.medium` na żądanie (ADR-0024) z Docker Compose: `api` (admin-api z ECR `ai-text-detector/admin-api`, na hoście tylko `127.0.0.1:8080`), `db` (PostgreSQL `16.16`, bez publikowanego portu), `cloudflared` (Cloudflare Tunnel do Workers VPC, ADR-0027). Pliki Compose: `services/admin-api/deploy/` → S3 `deploy/admin/` (Terraform).

- **Dane bazy** na osobnym wolumenie EBS (`ai-text-detector-admin-data`, gp3, szyfrowany, `prevent_destroy`), zamontowanym w `/data`. Przetrwa wymianę instancji.
- **Parametry SSM** `/ai-text-detector/admin/`: `api-image` (obraz) i hasła bazy (SecureString): `db-password` — superużytkownik `postgres`, `db-migrator-password`, `db-app-password`, `db-readonly-password` — role `tai_migrator`, `tai_app`, `tai_readonly` (etap IV, tab. 29). Hasła generuje Terraform jako wartości *write-only* — nie trafiają do stanu.
- **Role bazy (M06):** skrypt `services/admin-api/db/init/01-roles.sh` → S3 `deploy/admin/db-init/` → `/opt/admin/db/init` → `/docker-entrypoint-initdb.d`. Postgres wykonuje go **tylko przy pierwszym starcie na pustym katalogu danych**. Flyway łączy się jako `tai_migrator` (`SET ROLE tai_owner`), aplikacja jako `tai_app`; `postgres` służy tylko do administracji i kopii.
- **Rola instancji:** polityka `admin_api` (`admin_api.tf`) + odczyt parametrów panelu, pobieranie obrazów admin-api, `AmazonSSMManagedInstanceCore`. IMDSv2, limit przeskoków 2 (kontener w sieci bridge pobiera poświadczenia roli).
- **Sieć:** security group bez ruchu przychodzącego; wychodzące tylko TCP 443 (AWS, Docker Hub, dnf, API Cloudflare) i TCP/UDP 7844 (tunel). Bez Elastic IP (ADR-0027, #46): instancja dostaje zwykły publiczny adres przy starcie — tylko do połączeń wychodzących.
- **Usługa systemd `admin`:** przy starcie i przeładowaniu pobiera Compose z S3, obraz, hasła, sekret bramy i token tunelu z SSM, identyfikator instancji z IMDS, loguje się do ECR i uruchamia `docker compose up -d`.
- **Pliki hosta** (`services/admin-api/deploy/host/`: `prepare.sh`, `backup.sh`, jednostki systemd, `enable.list`) → S3 `deploy/admin/host/`. Instaluje je `sync-host.sh` (usługa `admin-host-sync`) przy każdym starcie i przy wdrożeniu — ich zmiany nie wymagają wymiany instancji. Bootstrap (`templates/admin-user-data.sh.tftpl`) robi tylko Dockera, Compose, wolumen i `sync-host.sh`; działa raz, a nowe AMI i jego zmiany nie wymieniają instancji same (`ignore_changes`).

### Zatrzymywanie instancji (#47, U-29)
| Kiedy | Kto | Warunek |
|---|---|---|
| 20:00, potem co 30 min do 01:30 | admin-api (`NightlyStopService`, `ec2:StopInstances` tylko na tę instancję) | nie trwa uruchomienie douczania ani promocja; instancja działa ≥ 60 min |
| 02:00 | EventBridge Scheduler `ai-text-detector-admin-stop` (poza instancją) | bezwarunkowo — bezpiecznik kosztu |

Godziny w strefie Europe/Warsaw. Zatrzymanie = zwykłe wyłączenie systemu: `docker compose down`, łagodne zamknięcie aplikacji i bazy. Odroczenia i błędy w logu admin-api: zdarzenia `instance_stop_deferred`, `instance_stop_failed`, `instance_stop_requested`. Do czasu R05 (stany uruchomień w bazie) admin-api zakłada, że nic nie trwa.

### Kopie bazy (#47, U-28)
`admin-backup.timer` codziennie o 19:30 (Europe/Warsaw); `Persistent=true` — gdy instancja była wtedy wyłączona, kopia powstaje zaraz po najbliższym starcie (raz na dzień pracy). `backup.sh`: `pg_dump -Fc` do pliku, sprawdzenie spisu treści (`pg_restore --list`), wysyłka do `s3://…/backups/db/<czas UTC>.dump`. Wygasanie po 30 dniach (`backups_retention_days`). Stan: `systemctl status admin-backup.service`, `journalctl -u admin-backup`.

**Test odtworzenia (raz w miesiącu)** — w sesji SSM na instancji, do osobnej bazy (produkcyjna bez zmian):
```bash
sudo -i
. /opt/admin/host.env && cd /opt/admin
key=$(aws s3 ls "s3://$BUCKET/backups/db/" | sort | tail -1 | awk '{print $4}')
aws s3 cp "s3://$BUCKET/backups/db/$key" /var/tmp/restore.dump
docker compose exec -T db createdb -U postgres restore_test
docker compose exec -T db pg_restore -U postgres -d restore_test --no-owner < /var/tmp/restore.dump
docker compose exec -T db psql -U postgres -d restore_test -c "select version, description from flyway_schema_history order by installed_rank desc limit 3"
docker compose exec -T db dropdb -U postgres restore_test && rm /var/tmp/restore.dump
```
**Odtworzenie właściwe** (awaria danych): `docker compose stop api`, potem jako `postgres`: `dropdb detector`, `createdb -O tai_owner detector` i `pg_restore -d detector` **bez** `--no-owner` (kopia zawiera właściciela `tai_owner` i uprawnienia ról), na końcu `docker compose start api`. Role muszą istnieć — tworzy je `01-roles.sh` przy inicjalizacji katalogu danych.

### Wejście przez bramę Cloudflare (#46, ADR-0027)
- **Tunel:** usługa Compose `cloudflared` (wersja przypięta) łączy instancję z Cloudflare tylko połączeniami wychodzącymi; token z SSM `/ai-text-detector/admin/cloudflared-token` (wkleja człowiek, runbook krok 9). Usługa VPC `admin-api` w Cloudflare wskazuje `api:8080` w sieci Compose. Stan: `docker compose logs cloudflared` (oczekiwane `Registered tunnel connection`).
- **Sekret bramy:** parametr SSM `/ai-text-detector/admin/gateway-verify` (SecureString, *write-only*, tworzy Terraform). `prepare.sh` przekazuje go do admin-api, które odrzuca (403) każde żądanie bez nagłówka `X-Gateway-Verify` — poza `GET /actuator/health`. **Przekierowanie portu SSM nie wystarcza już do pracy w panelu**; diagnostyka: `curl -H "X-Gateway-Verify: <wartość z SSM>" http://127.0.0.1:8080/...` na instancji. Worker `admin` dostaje tę samą wartość (runbook Cloudflare, krok 8).
- **Uruchomienie zatrzymanej instancji:** Actions → **Admin start** → Run workflow (gałąź `main`) — rola `github-actions-ai-text-detector-admin-start` ze stacku `ci` (tylko `ec2:StartInstances` tej instancji). Link do workflowu jest na stronie 503 bramy.

### Konta administratorów (M08, WF-A-02)
Panel wymaga logowania (Spring Security, `services/admin-api/README.md` → „Bezpieczeństwo”). Konto zakłada się poleceniem w kontenerze aplikacji — bez rejestracji w panelu; polecenie nie uruchamia aplikacji (schedulerów, konsumentów, wieczornego zatrzymania). W sesji SSM na instancji:
```bash
sudo -i
cd /opt/admin
docker compose run --rm --no-deps api create-user <login>    # hasło 12–256 znaków, dwa razy, bez echa
docker compose run --rm --no-deps api set-password <login>   # zmiana zapomnianego hasła
```
Blokada po 5 nieudanych próbach dotyczy pary (login, IP) i mija po 15 minutach; ręcznie: `DELETE FROM core.login_attempt WHERE username_lower = '<login>';` (`docker compose exec db psql -U postgres -d detector`).

### Jednorazowe przejście na role bazy (M06, dev, przed merge'em #61)
Katalog danych sprzed M06 powstał z użytkownikiem `detector_app` i bez ról, a `01-roles.sh` działa tylko na pustym katalogu. Baza jest pusta (przed R02 nie ma migracji), więc katalog czyścimy. W sesji SSM na instancji (`sudo -i`):
```bash
systemctl start admin-backup.service && journalctl -u admin-backup --no-pager | tail -1   # kopia na wszelki wypadek
systemctl stop admin
rm -rf /data/postgres/pgdata
shutdown -h now        # instancja się zatrzymuje; deploy po merge'u pominie przeładowanie
```
Potem merge PR M06 i deploy, następnie start instancji (`aws ec2 start-instances --instance-ids <id>`). Przy starcie Postgres zakłada role, a admin-api łączy się jako `tai_app`. Sprawdzenie: `docker compose exec -T db psql -U postgres -d detector -c '\du'` (role `tai_*`) i `curl -s localhost/actuator/health`.

**Wdrożenie dwuetapowe:** pierwszy apply tworzy repozytorium ECR. Potem Actions → Deploy → Run workflow z `build_admin_api=true` — build, push, instancja, wolumen, parametry. Kolejne zmiany w `services/admin-api` budują obraz automatycznie; deploy zmienia parametr `api-image` i robi `systemctl reload admin` przez SSM Run Command (baza działa dalej), potem sprawdza `/actuator/health`.

**Dostęp** (wymaga [Session Manager plugin](https://docs.aws.amazon.com/systems-manager/latest/userguide/session-manager-working-with-install-plugin.html)):
```powershell
$id = aws ec2 describe-instances --filters "Name=tag:Name,Values=ai-text-detector-admin" "Name=instance-state-name,Values=running" --query "Reservations[0].Instances[0].InstanceId" --output text
# panel: https://admin.plai-detektor.workers.dev (brama Cloudflare). Przekierowanie portu (tylko diagnostyka —
# bez nagłówka X-Gateway-Verify admin-api odpowiada 403 poza /actuator/health):
aws ssm start-session --target $id --document-name AWS-StartPortForwardingSession --parameters "portNumber=8080,localPortNumber=8080"
# powłoka na instancji (np. sudo docker compose -f /opt/admin/docker-compose.yml ps)
aws ssm start-session --target $id
```

## Sprzątanie
Lambda i API Gateway nie kosztują nic bez ruchu. Aby usunąć tylko je: `terraform apply` bez `inference_image_tag`.
`terraform destroy` zatrzyma się na buckecie artefaktów (`prevent_destroy`) — to celowe; jego usunięcie wymaga świadomej zmiany kodu i opróżnienia bucketa razem z wersjami.
