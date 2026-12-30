# Decyzje architektoniczne (ADR)

Format: decyzja → uzasadnienie → konsekwencje / trade-offy. Przyjętych ADR nie edytujemy — zastępujemy nowym.

| Nr | Tytuł | Status |
|----|-------|--------|
| [0001](0001-generator-lokalne-llm.md) | Generator próbek AI — lokalne LLM-y | przyjęta (konsekwencja „wymaga GPU” zastąpiona przez 0010; wybór modelu i szablonu — 0030) |
| [0002](0002-detektor-xgboost-cpu.md) | Detektor — XGBoost na cechach stylometrycznych, CPU-only | przyjęta (model spaCy `lg` zastąpiony `md` przez 0015) |
| [0003](0003-efemeryczny-pipeline.md) | Ciężki pipeline na efemerycznych zasobach | przyjęta co do zasady (doprecyzowana przez 0010) |
| [0004](0004-inference-lambda.md) | Inference — Lambda (container image) za API Gateway | przyjęta („model w obrazie” zastąpiony przez 0012) |
| [0005](0005-admin-ec2-compose.md) | Panel admina — EC2 + Docker Compose | przyjęta (wybór FastAPI zastąpiony przez 0011; typ i tryb instancji — przez 0024) |
| [0006](0006-logowanie-sqs.md) | Logowanie zapytań przez SQS, bez surowego tekstu | przyjęta (retencja przez usuwanie partycji miesięcznych zamiast codziennego czyszczenia — projekt etapu IV, D6) |
| [0007](0007-drift-ood.md) | Monitoring driftu i flaga OOD | przyjęta (reguła flagi OOD per zapytanie zastąpiona przez 0028) |
| [0008](0008-konto-koszty-aws.md) | Konto, region (`eu-north-1`) i koszty AWS | przyjęta |
| [0009](0009-monorepo-repo-prywatne.md) | Monorepo na prywatnym koncie GitHub | przyjęta |
| [0010](0010-workery-cpu-spot.md) | Workery pipeline'u — CPU na Spot, GPU opcjonalne, On-Demand jako tryb awaryjny | przyjęta |
| [0011](0011-backend-admina-spring.md) | Backend admina w Spring Boot + Spring Security; Python tylko w części ML | przyjęta |
| [0012](0012-model-championa-z-s3.md) | Model championa ładowany z S3; obraz Lambdy zawiera tylko kod i spaCy | przyjęta (publikacja wersji — 0023) |
| [0013](0013-status-jobow-eventbridge-sqs.md) | Status jobów przez EventBridge i SQS (publisher–subscriber) | przyjęta |
| [0014](0014-lustro-wag-llm-s3.md) | Lustro wag lokalnych LLM w S3 z przypiętymi wersjami | przyjęta |
| [0015](0015-model-spacy-md-dla-inference.md) | Model spaCy `pl_core_news_md` zamiast `lg` — inference zostaje na Lambdzie | przyjęta |
| [0016](0016-wyjasnienie-wyniku-shap.md) | Wyjaśnienie wyniku: top 5 cech wg SHAP w odpowiedzi API | przyjęta |
| [0017](0017-ci-dostep-do-aws-przez-oidc.md) | GitHub Actions: dostęp do AWS przez OIDC, bez stałych kluczy | przyjęta |
| [0018](0018-trigger-douczania-reczny.md) | Trigger douczania — ręcznie, od progu N nowych próbek | przyjęta |
| [0019](0019-pula-treningowa.md) | Pula treningowa — limit, kwoty warstw i deterministyczna selekcja | przyjęta (pkt 7: klucz rozstrzygania remisów zastąpiony przez 0026) |
| [0020](0020-zamrozony-zbior-testowy.md) | Zamrożony zbiór testowy — wersjonowany, z rezerwą z nowych próbek | przyjęta (pkt 1: klucz hasha grupy zastąpiony przez 0026; pkt 2: reguła podziału holdoutu v1 w 0028) |
| [0021](0021-protokol-ewaluacji-i-promocji.md) | Protokół ewaluacji i reguła promocji | przyjęta (uzupełniona przez 0028: `human_max`, wzór Platta, `m` reguły OOD) |
| [0022](0022-renderowanie-hybrydowe-paneli.md) | Renderowanie hybrydowe — panel klienta w Cloudflare Workers, panel administratora jako SSR w admin-api | przyjęta |
| [0023](0023-procedura-wydania-uslugi-oceny.md) | Jedna procedura wydania usługi oceny (CI i admin-api); Terraform nie publikuje wersji Lambdy | przyjęta (częściowo zastępuje konsekwencję 0012; pkt 5 „dwie implementacje” zastąpiony przez 0025) |
| [0024](0024-ec2-panelu-na-zadanie.md) | EC2 panelu administratora (t3.medium) uruchamiane na żądanie | przyjęta (częściowo zastępuje 0005: typ i tryb instancji; pkt 2 i 5 — po przyjęciu 0027) |
| [0025](0025-procedura-wydania-jedna-implementacja.md) | Procedura wydania usługi oceny — jedna implementacja w admin-api | przyjęta (częściowo zastępuje 0023: pkt 5) |
| [0026](0026-klucz-podzialu-grupowego.md) | Klucz podziału grupowego — hash treści próbki ludzkiej zamiast identyfikatora z bazy | przyjęta (częściowo zastępuje 0020: pkt 1 i 0019: pkt 7) |
| [0027](0027-hosting-cloudflare-workers-free.md) | Hosting paneli na darmowym planie Cloudflare Workers (`workers.dev`); wejście do panelu administratora przez Workers VPC i Cloudflare Tunnel | proponowana (częściowo zastępuje 0022: hosty i wejście; 0024: pkt 2 i 5) |
| [0028](0028-progi-kategorii-kalibracja-i-regula-ood.md) | Progi kategorii, kalibracja Platta i reguła OOD wyznaczane na zbiorze walidacyjnym | przyjęta (częściowo zastępuje 0007: reguła flagi OOD) |
| [0029](0029-wydania-z-panelu-i-awaryjny-rollback.md) | Wydania kodu i konfiguracji z panelu; skrypt tylko jako awaryjny rollback | proponowana (rozstrzyga 0025, pkt 4) |
| [0030](0030-generator-bielik-i-szablon-tematu.md) | Generator Bielik-11B-v3, szablon „temat + gatunek + długość” i porcje GENERATE | proponowana (zmienia tab. 25 etapu IV) |

Lustro do przeglądania: Confluence, przestrzeń TAI-DETEKTOR → Architektura → Decyzje architektoniczne (ADR). **Źródłem prawdy jest to repozytorium.**

## Odstępstwa od `kontekst-projektu.md`
- Dodanie próbek nie uruchamia automatycznie douczania: uruchamia je administrator ręcznie od N<sub>min</sub> = 50 nowych zweryfikowanych próbek ludzkich (ADR-0018). Start automatyczny (WF-P-02) jest poza prototypem.

## Backlog (must have)
- ~~Przenieść pipeline cech do `packages/features/` i podłączyć model XGBoost z S3 w Lambdzie~~ — gotowe (PR #9, #11).
- ~~Zmierzyć cold start z pełnym pipeline'em cech~~ — 3,6 s po bezczynności, timeout tylko przy pierwszym starcie nowego obrazu (spike, pomiar 2).
- ~~Wdrożenie nowej wersji Lambdy bez przełączania aliasu → rozgrzanie i test dymny → przełączenie `champion`~~ — gotowe: procedura wydania w admin-api (#36, #57, ADR-0025), kod i konfiguracja wydawane z panelu; skrypt tylko jako awaryjny rollback (ADR-0029).
- ~~Timeout Lambdy z powrotem do 30 s~~ — zmienione na 60 s domyślnie: dłuższy timeout pozwala dokończyć powtórzony init po timeoucie fazy init (~34 s), klient i tak czeka maks. 29 s (API Gateway).
- Słownik 38 cech po polsku (krótki opis każdej cechy) do prezentacji wyjaśnień w UI (ADR-0016). Koszt SHAP w Lambdzie zweryfikowany: ~29 ms (`services/inference/README.md`).
- Członkowie zespołu: zaproszenia e-mailem w AWS Settings (IAM Identity Center niedostępne w new AWS experience) (ADR-0008).
- MFA na root (min. dwa urządzenia) zaraz po zakończeniu upgrade'u do planu Paid (ADR-0008).
- Bramka walidacji schematu cech w pipeline retrainingu (liczba, kolejność, typy, zakresy kolumn) przed porównaniem champion vs challenger.
- Włączenie ochrony gałęzi `main` (ADR-0009) — w harmonogramie etapu V: zadanie M11.
- Schematy kontraktów Java ↔ Python (parametry jobów Batch, wiadomości SQS, artefakty w S3) jako JSON Schema w `contracts/` + testy kontraktowe (ADR-0011) — etap V: R01; kontrakt usługi oceny 1.1 — P02.
- ~~Decyzja t3.small vs t3.medium~~ — t3.medium na żądanie (ADR-0024). Zostaje: pomiar pamięci admin-api z PostgreSQL po wdrożeniu (etap V: M06).
- ~~Limit zapytań per IP dla anonimowego endpointu oceny: Cloudflare vs AWS WAF~~ — Cloudflare Workers Rate Limiting, 10 ocen / 60 s / IP (ADR-0022, U-10).
- ~~Bucket S3 na modele~~ — gotowe (`infra/terraform/envs/dev/artifacts.tf`). Zostaje: polityka retencji starych wersji Lambdy (ADR-0012).
- Reguła EventBridge (Batch → SQS `job-events`), DLQ z alarmem, schemat wiadomości postępu; idempotentny consumer w admin-api (ADR-0013).
- Lustro wag LLM w S3 + katalog modeli w Postgresie (źródło, wersja, SHA-256, licencja); pomiar czasu pobierania przy pierwszym uruchomieniu (ADR-0014).
- Pipeline generacji idempotentny i podzielny na porcje; dwie kolejki Batch (`spot`, `ondemand`) i przełącznik trybu awaryjnego w panelu admina (ADR-0010).
