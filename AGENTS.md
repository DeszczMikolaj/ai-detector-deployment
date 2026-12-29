# AGENTS.md — System Detekcji Tekstów AI

Instrukcje dla agentów AI (Codex, Claude Code, Cursor) i dla ludzi pracujących w tym repo.

## Kontekst — przeczytaj przed pracą
- `docs/kontekst-projektu.md` — wyjściowe założenia projektu. Przy sprzecznych dokumentach **pierwszeństwo ma najświeższa udokumentowana decyzja** (ADR, dokument etapu), szczegóły w `docs/agents/domain.md`.
- `docs/adr/` — decyzje architektoniczne (ADR). Indeks, odstępstwa i backlog: `docs/adr/README.md`.
- `docs/architecture/` — diagramy architektury (Mermaid).
- `docs/spikes/` — wyniki eksperymentów technicznych (pomiary, wnioski).
- `docs/design/` — briefy projektowe dla części w trakcie projektowania (np. pipeline retrainingu).
- `docs/runbooks/` — procedury operacyjne wykonywane ręcznie przez ludzi (np. konfiguracja Cloudflare: `cloudflare.md`, ADR-0027).
- `docs/etapy/` — ostateczne dokumenty kamieni milowych oddane prowadzącemu (PDF, niezmienne), np. projekt prototypu (etap IV) i harmonogram realizacji prototypu (etap V).
- Jeśli zadanie jest sprzeczne z najświeższą udokumentowaną decyzją — **zatrzymaj się i zgłoś konflikt**, nie rozwiązuj go po cichu.
- **Każdą sprzeczność** (między dokumentami albo między zmianą a dokumentem) podkreśl w trzech miejscach: w odpowiedzi modelu, w treści commita (blok `Conflicts:`) i w opisie PR (sekcja `## Sprzeczności w dokumentacji`). Format: `docs/agents/domain.md`.

## O projekcie (skrót)
Projekt wdrożeniowy (studencki, ale ze standardami produkcyjnymi):
- **Inference:** klient wysyła tekst → klasyfikator (XGBoost na cechach stylometrycznych, spaCy `pl_core_news_md` 3.8.0 — ADR-0015) zwraca ocenę AI vs człowiek. AWS Lambda (container image) za API Gateway.
- **Retraining (admin):** nowe próbki ludzkie → generacja próbek AI lokalnymi LLM-ami → trening → champion vs challenger → promocja tylko lepszego modelu. Efemeryczne zasoby (AWS Batch, workery CPU na Spot, GPU opcjonalne — ADR-0010).
- **Panel admina:** Spring Boot + Spring Security + Postgres na EC2 (Docker Compose) — ADR-0011. Python tylko w części ML (Lambda, workery, `packages/features/`).

## Struktura repo
```
docs/                     # kontekst + ADR
contracts/                # JSON Schema + fikstury + testy kontraktów między komponentami (contracts/README.md)
packages/features/        # preprocessing + ekstrakcja cech — JEDYNE źródło dla treningu i inference
packages/design-system/   # tokeny i komponenty CSS obu paneli (Tailwind CSS 4, ADR-0022)
packages/worker-shared/   # wspólny kod Workerów Cloudflare (TypeScript, bez frameworka)
services/inference/       # obraz Lambdy
services/worker/          # workery pipeline'u douczania w AWS Batch (etapy, self-test)
services/web/             # Cloudflare Worker: panel klienta, SSR (TypeScript, Hono, htmx) — ADR-0022
services/admin-gateway/   # Cloudflare Worker `admin`: brama panelu admina (limit logowania, sekret bramy, proxy przez Workers VPC) — ADR-0027
services/admin-api/       # Spring Boot (Java): panel admina (SSR, JTE), auth, consumer SQS, zlecanie jobów Batch
e2e/admin/                # testy end-to-end panelu admina (Playwright, axe-core) na atrapach
pipelines/retraining/     # generacja, trening, ewaluacja, promocja
infra/terraform/          # IaC
.github/workflows/        # CI/CD
```

## Twarde zasady
1. **Cechy tylko z `packages/features/`.** Żadnej kopii logiki ekstrakcji w `services/` ani `pipelines/` (train/serve skew — ADR-0002).
2. **Zero sekretów w repo.** Żadnych kluczy AWS, haseł, tokenów, plików `.env`. CI łączy się z AWS przez OIDC.
3. **Żadnych danych ani modeli w gicie.** Zbiory, artefakty modeli i profile cech → S3.
4. **Nie twórz ani nie usuwaj zasobów AWS bez wyraźnej zgody człowieka.** Zmiany infrastruktury tylko przez Terraform w `infra/`, z `terraform plan` pokazanym przed `apply`.
5. **Bez surowego tekstu klientów w logach** (ADR-0006, RODO). Logujemy hash, długość, cechy, wynik.
6. **Wejście API zawsze z limitem długości tekstu** (ochrona przed DoS — ADR-0002).
7. **Determinizm:** stałe seedy w treningu i ekstrakcji cech (m.in. szum w NVG).
8. **Java ↔ Python tylko przez kontrakty.** Żadnych bezpośrednich wywołań między `services/admin-api/` a kodem Pythona; komunikacja przez Batch, SQS, S3 i aliasy Lambdy według schematów w repo (ADR-0011).

## Konwencje
- Dokumentacja i ADR: po polsku. Kod, nazwy, commity: po angielsku.
- Języki: Java (Spring Boot) w `services/admin-api/`; Python w `services/inference/`, `services/worker/`, `pipelines/`, `packages/features/`; TypeScript (Hono, Cloudflare Workers) w `services/web/`; CSS w `packages/design-system/` (Node.js tylko jako narzędzie deweloperskie i CI: build CSS oraz build/testy Workera `services/web` przez wranglera; w środowisku uruchomieniowym działa workerd, nie Node.js).
- Commity: Conventional Commits (`feat:`, `fix:`, `docs:`, `chore:`, `refactor:`, `test:`).
- Gałęzie: `feat/...`, `fix/...`, `docs/...`. **Nigdy nie pushuj bezpośrednio na `main`** — zmiany wyłącznie przez PR z co najmniej jednym review (ADR-0009).
- **Nowa decyzja architektoniczna = nowy plik ADR** (`docs/adr/NNNN-krotki-tytul.md`, format jak istniejące) + wpis w `docs/adr/README.md`. Nie edytuj treści przyjętego ADR — zastąp go nowym (status `zastąpiona przez ADR-XXXX`).

## Komendy
- **Kontrakty:** `pip install -r contracts/requirements-test.txt`, potem `pytest -q -c contracts/pytest.ini contracts/tests`. Zmiana kontraktu = osobny PR przed kodem producenta i konsumenta (`contracts/README.md`).
- **Pakiet cech:** `pip install -e packages/features[test]` + model `pl_core_news_md` 3.8.0 (link w `packages/features/README.md`); testy: `cd packages/features && pytest -q`.
- **System projektowy:** `cd packages/design-system && npm ci && npm run check` (lint tokenów, testy kontrastu i CSP, build `dist/web.css` + `dist/admin.css` przez Tailwind standalone CLI z weryfikacją SHA-256, budżet ≤ 25 KB gzip na panel). Tokeny zmieniamy najpierw w `docs/design/frontend/system-projektowy.md`. Fonty (podzbiory WOFF2): `bash scripts/subset-fonts.sh [--check]` w tym katalogu; workflow `.github/workflows/design-system-fonts.yml` sprawdza ich odtwarzalność na PR zmieniającym fonty. Szczegóły: `packages/design-system/README.md`.
- **Trening + artefakt modelu:** `pip install -r pipelines/retraining/requirements.txt`, potem `python pipelines/retraining/train.py --data ... --labels ... --out artifacts/<nazwa>` (szczegóły: `pipelines/retraining/README.md`).
- **Wspólny kod Workerów (`packages/worker-shared`):** logika bez frameworka (identyfikator żądania, nagłówki bezpieczeństwa i CSP, log, klucz limitu, skrypty zasobów i budżetu) dla `services/web` i `services/admin-gateway`; Workery dołączają go zależnością `file:`. Testy: `cd packages/worker-shared && npm ci && npm run check`. Zmiana pakietu = testy obu Workerów.
- **Panel klienta (Worker `web`, Node ≥ 24):** najpierw build systemu projektowego (wyżej), potem `cd services/web && npm ci && npm run check` (zasoby z hashem i `_headers`, typecheck, lint, testy w workerd z pokryciem ≥ 80 %, budżet JS/CSS ≤ 25 KB gzip). Lokalnie: `npm run dev`. Nigdy `wrangler deploy` ani `wrangler secret` ręcznie — wdraża CI (ADR-0027). Szczegóły: `services/web/README.md`.
- **Brama panelu admina (Worker `admin`):** po buildzie systemu projektowego `cd services/admin-gateway && npm ci && npm run check`. Kontrakt nagłówków brama → admin-api (`X-Gateway-Verify`, `X-Forwarded-*`): `services/admin-gateway/README.md`. Wdraża CI dopiero, gdy jest token `CLOUDFLARE_API_TOKEN_ADMIN_GW` i prawdziwy `service_id` (M06).
- **Inference:** testy `cd services/inference && pytest -q`; obraz z katalogu głównego repo: `docker build --platform linux/amd64 --provenance=false -f services/inference/Dockerfile -t <ecr>:<tag> .` (szczegóły: `services/inference/README.md`, `infra/terraform/envs/dev/README.md`).
- **Wydanie Lambdy (ADR-0023, ADR-0025, ADR-0029):** Terraform nie publikuje wersji i nie zmienia obrazu ani modelu (`publish = false`, `ignore_changes`) — zmienia tylko konfigurację `$LATEST`. Wydania (`code`, `config`, `promote`, `rollback`) wykonuje wyłącznie admin-api; kod i konfigurację wydaje administrator w panelu (**Wydania**, `/admin/releases`). `scripts/deploy_inference.py --version N` to tylko awaryjny rollback, gdy panel nie działa (ADR-0029). Źródło prawdy o wersji championa: alias w AWS. Testy skryptu: `pytest -q scripts/tests`.
- **Worker pipeline'u (AWS Batch):** testy `cd services/worker && pytest -q`; obraz z katalogu głównego repo: `docker build --platform linux/amd64 -f services/worker/Dockerfile -t <ecr>:<tag> .`; self-test na dev: `services/worker/README.md`. Definicje zadań i role etapów: `infra/terraform/envs/dev/batch_jobs.tf`. Zdarzenia jobów (SQS `job-events`, EventBridge, alarmy): `infra/terraform/envs/dev/events.tf`.
- **admin-api (Java 21, Maven):** `cd services/admin-api && ./mvnw verify` (testy na Testcontainers — wymaga Dockera; bramka JaCoCo ≥ 80 % linii). Lokalnie z bazą w kontenerze: `./mvnw spring-boot:test-run`. Panel na atrapach bez Dockera i bazy: `./mvnw spring-boot:run -Dspring-boot.run.profiles=fake,demo`. CSS panelu lokalnie: `bash scripts/sync-admin-css.sh`; obraz z katalogu głównego repo: `docker build -f services/admin-api/Dockerfile -t admin-api .` (etap `css` buduje `admin.css` z `packages/design-system`). Migracje Flyway w `src/main/resources/db/migration/` (szczegóły: `services/admin-api/README.md`).
- **E2E panelu administratora (Z06):** jar (`cd services/admin-api && bash scripts/sync-admin-css.sh && ./mvnw -DskipTests package`), potem `cd e2e/admin && npm ci && npm test` (Playwright, axe-core, CSP, znacznik WN-10 na profilu `fake,demo`; bez bazy i Dockera). CI: `.github/workflows/admin-e2e.yml` na PR zmieniającym panel. Szczegóły: `e2e/admin/README.md`.
- **CI (GitHub Actions, `.github/workflows/ci.yml`):** na każdym PR i pushu do `main` — testy trzech pakietów Pythona, testy kontraktów (`contracts`), `./mvnw verify` i build obrazu admin-api, job `design-system` (lint, testy z pokryciem, build, budżet CSS, artefakt `design-system-dist`) oraz `terraform fmt -check` i `validate`. Przed pushem: `terraform fmt -recursive infra/terraform`.
- **Plan na PR (`.github/workflows/terraform-plan.yml`):** PR zmieniający `infra/terraform/envs/**` dostaje komentarz z `terraform plan` dla `envs/dev` (rola tylko do odczytu, ADR-0017). Komentarz jest aktualizowany przy każdym pushu.
- **Wdrożenie (`.github/workflows/deploy.yml`):** po merge'u do `main` (zmiany w obrazach inference i workera lub `infra/terraform/envs/**`) albo ręcznie; czeka na zatwierdzenie w Environment `dev`; build → plan → bezpiecznik „0 to destroy” (usunięcie tylko przy ręcznym uruchomieniu z `allow_destroy`) → apply → test `POST /evaluate` (bieżącego championa). CI nie wydaje usługi oceny: podsumowanie mówi, czy obraz albo konfiguracja czekają na wydanie w panelu.
- **Role CI w AWS (`infra/terraform/ci/`, ADR-0017):** stosuje wyłącznie człowiek, nigdy CI. Role IAM i profile instancji tworzone w `envs/*` muszą mieć prefiks `ai-text-detector-` — inaczej rola wdrożeniowa CI nie może nimi zarządzać.
- **Infrastruktura:** `terraform plan` → review → `terraform apply` w `infra/terraform/...` (zasada 4).

## Agent skills

### Issue tracker

Issues live in this repo's GitHub Issues (`gh` CLI). See `docs/agents/issue-tracker.md`.

### Triage labels

Default vocabulary: `needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`. See `docs/agents/triage-labels.md`.

### Domain docs

Single-context: `docs/kontekst-projektu.md` (original assumptions; the most recent documented decision wins on conflicts), `CONTEXT.md` at the root (glossary, created lazily), `docs/adr/` and the milestone PDFs in `docs/etapy/` (etap IV = prototype design/spec, etap V = task plan). See `docs/agents/domain.md`.

<!-- BEGIN AWS Agent Toolkit rules -->
# AWS Guidance for the new AWS experience

This user has signed up for the new AWS experience. This experience lets you sign into AWS using a social provider and requires the following additional context.

Where this guidance conflicts with the project's own instructions, the project's instructions take precedence.

## Context

### Terminology:

- Say "project" instead of "account" — a project contains an AWS account and settings for sharing with other collaborators
- Say "team member" instead of "IAM user" — users are invited by email, not created or federated in IAM
- Say "AWS Settings" when referring to management tasks at [settings.aws.com](https://settings.aws.com/) (project management, billing, team members, spend limits). Users view their actual AWS resources in the AWS Management Console.
- Say "selected Region" when referring to the user's Region — not "home Region"
- The user has a managed IAM experience. This includes a managed service control policies (SCP) and resource control policies (RCP) that govern the use of AWS. They will still need to use IAM to create policies to let services work with each other. If there are questions about the SCPs or RCPs, go to the documentation at https://docs.aws.amazon.com/accounts/latest/reference/scps-and-rcps-for-projects.html

### Constraints:

- All projects share a single AWS Region determined by the user's contact address. Resources cannot be created in other Regions
- When developing:
  - MUST create all Regional resources in the project's assigned Region
  - You CAN create AWS WAF and Cloudwatch Logs resources in us-east-1 when there are global resources (like a global WAF instance) that require a connection to dependencies in us-east-1. You should not use these for any other reason, because resources in the selected Region will provide lower cost (due to no cross-Region traffic), increased availability (due to no cross-Region traffic), and easier manageability (due to not needing to look in another Region). When you need to do an inventory of resources, you need to look in both the selected Region and us-east-1 for Cloudwatch Logs or WAF resources.
  - MUST NOT attempt to create Lambda, API Gateway, or other Regional resources in any other Region
  - MUST direct users to confirm their Region in AWS Settings > View all projects > Overview > Additional Info > Region. If the user cannot confirm their Region, check in ~/.aws/config
  - MUST NOT use Lambda@Edge — excluded from both Lambda and CloudFront
  - MUST NOT use CloudFormation StackSets — no multi-account or multi-Region deployments
  - MUST NOT attempt cross-Region actions — no cross-Region replication for DynamoDB/S3/RDS, no multi-Region KMS keys
  - MUST NOT use Route 53 cross-Region routing — geolocation, latency-based, and failover routing policies are not available
  - CloudFront is a global service and its actions ARE allowed in `us-east-1`. A user can create a CloudFront distribution pointing to their project-region Lambda function URL or API Gateway. However, Lambda and API Gateway themselves MUST NOT be created in `us-east-1` — they must be in the project Region.
  - Reduced availability in `eu-north-1` specifically: Amazon Rekognition, Amazon Textract, Amazon Personalize, AWS App Runner are not available in that Region.
- IAM permissions for human access are managed by AWS. Don't assign roles to team members unless absolutely necessary
- The user may have a spend limit if they are on the paid plan. The limit that pauses their project if it's exceeded. If resources suddenly become inaccessible, ask if they have a spend limit configured. Only project owners can modify a spend limit.
- When developing:
  - MUST ask about spend limit status if the user reports sudden "Access Denied" errors on operations that previously worked
  - MUST direct users to check spend status in AWS Settings > Billing
  - MUST check if a user has upgraded their account to the paid plan
  - MUST ask the user if they want to clean up the successfully created resources or keep them to reduce cost
- The user sets up billing, creates spend limits, and retrieves and pays invoices in AWS Settings. The user creates budgets and optimizes their costs in the AWS Billing and Cost Management console
- Not all AWS services are available. If a service isn't working, do the following:
  1. Run the command `aws freetier get-account-plan-state`
  2. If accountPlanType": "FREE", check the [Free Tier supported services list](https://docs.aws.amazon.com/accounts/latest/reference/supported-services-sign-up-new.html#supported-services-free-tier) next,
  3. If accountPlanType": "PAID", check the [Paid Tier supported services list](https://docs.aws.amazon.com/accounts/latest/reference/supported-services-sign-up-new.html#supported-services-paid-plan).
  4. If neither list shows the service, check the [Not supported for this experience list](https://docs.aws.amazon.com/accounts/latest/reference/supported-services-sign-up-new.html#unsupported-services). The user will need to activate advanced features to access this service.
- Users can activate advanced AWS services and capabilities for their account.
- For any AWS task or question — building, configuring, migrating, debugging, or operating a service, writing SDK code, authoring CDK/CloudFormation, or answering how a service works — first call `aws___search_documentation` with topic `agent_skills` and load the matching skill with `aws___retrieve_skill`. Do this even when you believe you know the answer: skills carry current service behavior that your training may not. Prefer the skill's guidance over general knowledge. Skip it only for work that does not involve AWS.

### Help level

- help_level: HIGH (set by the user on 2026-10-30).

You CAN update this rule file to save a user's help_level.

Constraints for each level:

**LOW:**

- MUST follow all constraints in this context file
- MUST execute the user's request without modification
- MUST NOT ask clarifying questions unless the action would create a security vulnerability
- MUST NOT suggest alternatives or improvements

**MEDIUM:**

- MUST execute the user's request
- MAY ask up to two clarifying questions per task if the request has an ambiguity or a potential issue
- MUST NOT repeat a question or suggestion the user has already dismissed
- MUST NOT explain trade-offs or alternatives unless the user asks

**HIGH:**

- MUST explain what each step does and why before executing it
- MUST suggest alternatives when a better approach exists
- MUST flag best practices and explain trade-offs
- MUST still execute the user's choice if they disagree with a suggestion
<!-- END AWS Agent Toolkit rules -->
