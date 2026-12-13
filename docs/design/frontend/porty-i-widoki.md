# admin-ui — porty aplikacyjne i rekordy widoków

- **Źródło:** Confluence FE-12 (rozdz. 4 i 9) i FE-07 (sekcja 7.6), stan na 1.12.2026; projekt prototypu etapu IV, rys. 6.
- **Zadanie:** P03 (harmonogram etapu V). Realizacja portów: moduł `application` (M. Deszcz; `ModelPort` i `CatalogPort` od P09 — P. Stangret).
- **Zasada:** admin-ui (kontrolery, szablony JTE) zależy wyłącznie od tych portów i rekordów. Żadnych encji JPA, repozytoriów ani klientów AWS w warstwie `web` (ADR-0011, ADR-0022).

## Rozmieszczenie w kodzie

Pakiet bazowy z szkieletu admin-api (M01, PR #32): `detector.admin` (Spring Boot 4.1.2, Java 21, Maven, JTE 3.2.4). Potwierdzone przez M. Deszcza w review PR #29.

| Pakiet | Zawartość |
| --- | --- |
| `detector.admin.application.port` | porty admin-ui (obok istniejących portów AWS: `BatchJobPort`, `ArtifactStorePort`, `ChampionAliasPort`, `InferenceReleasePort`, `InstanceControlPort`…), polecenia (`NewSample`, `StartRun`, filtry), `ConflictException`, `ValidationException` |
| `detector.admin.application.view` | rekordy widoków i wyliczenia (typy parametrów szablonów JTE) |
| `detector.admin.application.fake` | atrapy portów admin-ui z profilem `fake` (dane demonstracyjne, bez bazy i bez AWS) |
| `detector.admin.web` | kontrolery, `@ControllerAdvice` (web-errors), obsługa htmx (obok istniejącego `StatusController`) |

Rekordy w FE-07 były w pakiecie `…admin.web.view`. Są w `application`, bo zwraca je `application`, a `web` tylko je renderuje (kierunek zależności `web → application`). Warstwa `web` nie zna encji JPA (`detector.admin` → R02/R03 Roberta) ani adapterów AWS (`detector.admin.aws`).

Nazwy portów admin-ui nie mogą kolidować z portami AWS: porty AWS opisują systemy zewnętrzne (Batch, S3, Lambda, EC2), porty admin-ui — przypadki użycia panelu (`SamplePort`, `RunPort`, `ModelPort`, `OverviewPort`, `CatalogPort`, `AuditPort`). Realizacje portów admin-ui korzystają z portów AWS, nigdy odwrotnie.

## Porty

```java
interface SamplePort {
  PageOf<SampleRow> page(SampleFilter f, Pageable p);
  SampleDetail detail(long id);
  long add(NewSample cmd);                 // 422 przy duplikacie (link do istniejącej próbki)
  ImportReport importFile(Upload file);    // ≤ 5 MB, ≤ 1000 rekordów
  void approve(long id);
  void reject(long id, String reason, String note);
  BulkResult bulk(BulkAction action, List<Long> ids);
}
interface RunPort {
  NewRunForm newRunForm();                 // warunki, generatory, szablony, szacunek, klucz idempotencji
  long start(StartRun cmd, UUID key);      // ConflictException (409), gdy trwa inne uruchomienie
  Optional<RunStatusView> status(long id, long sinceVersion);  // empty => 204
  List<BatchJobRow> jobs(JobFilter f);
  void cancel(long id);
  void retryFailedChunks(long id);
}
interface ModelPort {
  List<ModelRow> list();
  ModelDetail detail(String version);      // EvaluationReport, bramki, promotable
  long promote(String version, String expectedChampion, String confirmVersion, UUID key);
  long rollback(String targetVersion, UUID key);
  void reject(String version, String reason, UUID key);
  PromotionStatusView promotion(long id);
}
interface OverviewPort { Optional<OverviewView> overview(long sinceVersion); }
interface CatalogPort  { List<LlmCatalogEntry> generators(); }
interface AuditPort    { PageOf<AuditEntry> audit(AuditFilter f, Pageable p); }
```

`ConflictException` → 409, `ValidationException` → 422 (mapowanie w web-errors). `Optional.empty()` w metodach z `sinceVersion` oznacza brak zmian → 204.

Typy wymienione w portach, a niezdefiniowane poniżej (`SampleFilter`, `NewSample`, `Upload`, `ImportReport`, `BulkAction`, `BulkResult`, `StartRun`, `JobFilter`, `ModelDetail`, `AuditFilter`, `Pageable`), definiuje P03 według widoków A2–A12 (FE-05) i rozdz. 5 etapu IV. `Pageable` — własny rekord (`page`, `size`, `sort`), nie typ Spring Data, żeby porty nie zależały od warstwy danych.

## Rekordy widoków

```java
// labelPl: etykieta cechy ze słownika FE-08 wybieranego wg feature_schema_version
record ChampionCard(String version, OffsetDateTime promotedAt, double rocAuc, double fprAtAiMin, double aiMin,
                    String testSet, String featureSchemaVersion, String spacyModel) {}
record SamplesProgress(int validatedUnused, int requiredN, int pendingReview) {}
record ActiveRunSummary(long runId, RunStatus status, String stepLabel, Integer done, Integer total,
                        String queue, OffsetDateTime startedAt) {}
record AlertItem(Severity severity, String code, String message, OffsetDateTime since, String href) {}
record OverviewView(long version, Optional<ChampionCard> champion, SamplesProgress samples,
                    Optional<ActiveRunSummary> run, Optional<DriftWeek> week, Optional<DriftWeek> previousWeek,
                    List<AlertItem> alerts, List<AuditEntry> recent) {}

record SampleRow(long id, SampleType type, SampleStatus status, List<CheckResult> checks, String domain,
                 String license, Integer tokenCount, boolean tokenCountExact, OffsetDateTime createdAt, String createdBy) {}
record CheckResult(CheckCode code, CheckStatus status, CheckSource source, String detail) {}
record SampleDetail(SampleRow row, String sourceRef, String note, String text, String textHash,
                    Optional<Rejection> rejection, Optional<LineageRow> origin, List<LineageRow> derived) {}
record Rejection(String reasonCode, String comment, String by, OffsetDateTime at) {}
record LineageRow(long sampleId, String generator, String mode, String templateVersion, Map<String, Object> params) {}
record PageOf<T>(List<T> items, int page, int size, long total, String sort) {}

record RunStatusView(long id, long version, RunStatus status, boolean terminal, List<RunStep> steps,
                     String generator, String mode, String templateVersion, String queue,
                     OffsetDateTime createdAt, String createdBy, Optional<String> failure) {}
record RunStep(StepCode code, String label, StepState state, OffsetDateTime startedAt, OffsetDateTime finishedAt,
               Integer progressDone, Integer progressTotal) {}
record BatchJobRow(String awsJobId, JobKind kind, String queue, BatchState state, int attempt, Integer chunkIndex,
                   Integer chunkTotal, OffsetDateTime createdAt, OffsetDateTime startedAt, OffsetDateTime stoppedAt,
                   String statusReason, boolean runnableTooLong, String logsHref) {}
record NewRunForm(List<Precondition> preconditions, List<LlmCatalogEntry> generators,
                  List<PromptTemplateOption> templates, int samplesToUse, int chunkSize, String estimate,
                  String idempotencyKey) {}
record Precondition(String code, String label, boolean met, String detail) {}
record PromptTemplateOption(String id, int version, String mode, String label, String paramsSummary) {}

record ModelRow(String version, ModelStatus status, OffsetDateTime createdAt, OffsetDateTime championFrom,
                OffsetDateTime championTo, Double rocAuc, Double fprAtAiMin, String featureSchemaVersion,
                String spacyModel, Long runId) {}
record EvaluationReport(String championVersion, String challengerVersion, String testSet, int testSetSize,
                        List<GateResult> gates, boolean promotable, List<MetricComparison> metrics,
                        List<SliceComparison> slices, Calibration calibration, List<ConfusionMatrix> confusion,
                        List<GlobalImportance> importance, DatasetSummary dataset) {}
record GateResult(String code, String label, String rule, Double championValue, Double challengerValue,
                  Double delta, Double ciLow, Double ciHigh, boolean passed, boolean blocking, String detail) {}
record MetricComparison(String metric, double champion, double challenger, double delta, Double ciLow, Double ciHigh) {}
record SliceComparison(SliceType type, String value, int n, double championRocAuc, double challengerRocAuc,
                       double delta, boolean passed) {}
record Calibration(List<CalibrationBin> champion, List<CalibrationBin> challenger, double eceChampion,
                   double eceChallenger) {}
record CalibrationBin(double from, double to, double meanPredicted, double observedRate, int n) {}
record ConfusionMatrix(String modelVersion, double threshold, int tn, int fp, int fn, int tp) {}
record GlobalImportance(String feature, String labelPl, double meanAbsShapChampion, double meanAbsShapChallenger,
                        int rankChampion, int rankChallenger) {}
record DatasetSummary(int samplesTotal, int samplesHuman, int samplesAi, List<GeneratorShare> generators,
                      String testSet, int testSetSize, String manifestUri) {}
record GeneratorShare(String generator, double share) {}
record PromotionStatusView(long id, String fromVersion, String toVersion, PromotionStep step, boolean terminal,
                           Integer lambdaVersion, Optional<String> error) {}  // lambdaVersion: null, dopóki wersja nie powstanie

record DriftWeek(LocalDate weekStart, String modelVersion, long requests, double oodRate, double[] histogram10,
                 List<FeatureCount> topOodFeatures) {}
record FeatureCount(String feature, String labelPl, long count) {}
record LlmCatalogEntry(long id, String family, String version, String quantization, long sizeBytes, String sha256,
                       String license, String hfRevision, boolean active, long samplesGenerated) {}
record AuditEntry(OffsetDateTime at, String actor, String action, String target, String details) {}
```

Uwagi do implementacji:

- `DriftWeek` i `FeatureCount` zostają w typach (karta przeglądu), ale monitoring driftu jest poza prototypem (U-17): atrapa i realizacja zwracają `Optional.empty()`.
- `double[]` w rekordzie nie ma semantyki wartości (`equals` po referencji). Dopuszczalne `List<Long>` dla `histogram10` — decyzja w PR P03.
- Rekordy z kolekcjami kopiują je w konstruktorze kompaktowym (`List.copyOf`), żeby były niezmienne.

## Wyliczenia (z poprawkami FE-12 rozdz. 9)

| Wyliczenie | Wartości |
| --- | --- |
| `RunStatus` | `QUEUED`, `VALIDATING`, `GENERATING`, `EXTRACTING`, `TRAINING`, `EVALUATING`, `AWAITING_DECISION`, `PROMOTING`; końcowe: `PROMOTED`, `REJECTED`, `FAILED`, `CANCELLED` (potwierdzić z kontraktami pipeline R01) |
| `BatchState` | `SUBMITTED`, `PENDING`, `RUNNABLE`, `STARTING`, `RUNNING`, `SUCCEEDED`, `FAILED` |
| `SampleStatus` | `PENDING`, `VALIDATED`, `REJECTED` (bez `USED_IN_TRAINING` — schemat bazy cz. 2/3) |
| `SampleType` | `HUMAN`, `AI` (`core.sample.label`) |
| `CheckCode` | `MIN_TOKENS`, `LANGUAGE_PL`, `EXACT_DUPLICATE`, `TEST_SET_DUPLICATE`, `LICENSE_DECLARED`, `MANUAL_REVIEW` |
| `CheckStatus` | `PASSED`, `FAILED`, `WARNING`, `PENDING` |
| `CheckSource` | `AUTO`, `MANUAL` |
| `PromotionStep` | `CREATING_VERSION`, `SMOKE_TEST`, `SWITCHING_ALIAS`, `DONE`, `FAILED` (ADR-0012, ADR-0023) |
| `ModelStatus` | `CHAMPION`, `CHALLENGER`, `ARCHIVED`, `REJECTED` |
| `JobKind` | `VALIDATE`, `GENERATE`, `EXTRACT`, `TRAIN`, `EVALUATE` |
| `StepCode` | `VALIDATE`, `GENERATE`, `EXTRACT`, `TRAIN`, `EVALUATE`, `DECIDE` |
| `StepState` | `DONE`, `RUNNING`, `FAILED`, `PENDING`, `SKIPPED` |
| `Severity` | `INFO`, `WARNING`, `ERROR` |
| `SliceType` | `DOMAIN`, `GENERATOR` |

Etykiety polskie wyliczeń są w katalogu komunikatów, nie w typach.

## Polling z wersją stanu

Metody z `sinceVersion` zwracają `Optional.empty()`, gdy wersja stanu się nie zmieniła. Kontroler odpowiada wtedy 204; przy zmianie 200 z fragmentem; po stanie końcowym (`terminal = true`) 286, żeby htmx zakończył polling. Interwały: promocja 2 s, uruchomienie 3 s, zadania 5 s, przegląd i kolejka 10 s. Odpowiedzi fragmentów mają `Vary: HX-Request`.
