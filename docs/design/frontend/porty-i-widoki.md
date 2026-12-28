# admin-ui — porty aplikacyjne i rekordy widoków

- **Źródło:** Confluence FE-12 (rozdz. 4 i 9) i FE-07 (sekcja 7.6), stan na 1.12.2026; projekt prototypu etapu IV, rys. 6. Uzupełnienia i poprawki P03 (14.12.2026) — sekcja „Zmiany w P03”.
- **Zadanie:** P03 (harmonogram etapu V). Realizacja portów: moduł `application` (M. Deszcz; `ModelPort` i `CatalogPort` od P09 — P. Stangret).
- **Zasada:** admin-ui (kontrolery, szablony JTE) zależy wyłącznie od tych portów i rekordów. Żadnych encji JPA, repozytoriów ani klientów AWS w warstwie `web` (ADR-0011, ADR-0022).

## Rozmieszczenie w kodzie

Pakiet bazowy z szkieletu admin-api (M01, PR #32): `detector.admin` (Spring Boot 4.1.2, Java 21, Maven, JTE 3.2.4). Potwierdzone przez M. Deszcza w review PR #29.

| Pakiet | Zawartość |
| --- | --- |
| `detector.admin.application.port` | porty admin-ui (obok istniejących portów AWS: `BatchJobPort`, `ArtifactStorePort`, `ChampionAliasPort`, `InferenceReleasePort`, `InstanceControlPort`…), polecenia (`NewSample`, `StartRun`, `RejectDecision`, `Upload`, `BulkAction`), filtry, `Pageable`, `ConflictException`, `ValidationException`, `NotFoundException` |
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
  void reject(long id, RejectDecision decision);  // powód z listy; komentarz wymagany dla OTHER (422)
  BulkResult bulk(BulkAction action, List<Long> ids);
}
interface RunPort {
  NewRunForm newRunForm();                 // warunki, generatory, szablony, szacunek, klucz idempotencji
  long start(StartRun cmd, UUID key);      // 409 RUN_ACTIVE; ten sam klucz + te same dane => ten sam id
  Optional<RunStatusView> status(long id, long sinceVersion);  // empty => 204
  List<BatchJobRow> jobs(JobFilter f);
  void cancel(long id);
  void retryFailedChunks(long id);
}
interface ModelPort {
  List<ModelRow> list();
  ModelDetail detail(String version);      // EvaluationReport, bramki, promotable
  long promote(String version, String expectedChampion, String confirmVersion, UUID key);  // 422 confirmVersion, 409 CHAMPION_CHANGED
  long rollback(String targetVersion, UUID key);
  void reject(String version, String reason, UUID key);
  PromotionStatusView promotion(long id);
}
interface OverviewPort { Optional<OverviewView> overview(long sinceVersion); }
interface CatalogPort  { List<LlmCatalogEntry> generators(); }
interface AuditPort    { PageOf<AuditEntry> audit(AuditFilter f, Pageable p); }
```

`ConflictException` → 409 (z kodem: `RUN_ACTIVE`, `CHAMPION_CHANGED`, `IDEMPOTENCY_KEY_REUSED`, `INVALID_STATE`), `ValidationException` → 422 (lista naruszeń: pole, kod komunikatu, opcjonalny link), `NotFoundException` → 404 (mapowanie w web-errors). `Optional.empty()` w metodach z `sinceVersion` oznacza brak zmian → 204; `sinceVersion = 0` zawsze zwraca stan. Pełne kontrakty błędów — Javadoc portów.

## Polecenia, filtry i wyjątki (P03)

Typy wymienione w portach zdefiniował P03 według widoków A2–A12 (FE-05) i rozdz. 5 etapu IV — minimalnie, tylko pola potrzebne widokom. Walidacja jest w konstruktorach: błąd to `ValidationException` z polem i kodem, a komunikat wyjątku nigdy nie zawiera wartości pola.

```java
record Pageable(int page, int size, String sort) {}      // page ≥ 0, size 1–100, sort "pole[,asc|desc]"; biała lista pól w porcie
record SampleFilter(SampleStatus status, SampleType type, String domain) {}   // null = bez filtra; bez szukania po treści
record NewSample(String text, String domain, String license, String sourceRef, String note) {}
        // tylko HUMAN; text 1–20 000 znaków (jak kontrakt oceny); domain ^[a-z][a-z0-9_]*$; pozostałe ≤ 500
record Upload(String filename, String contentType, long sizeBytes, Content content) {}  // ≤ 5 MB; ≤ 1000 rekordów sprawdza port
record RejectDecision(RejectionReason reason, String comment) {}   // comment wymagany dla OTHER, ≤ 500
sealed interface BulkAction { Approve; Reject(RejectDecision decision) }   // 1–100 identyfikatorów
record StartRun(long generatorId, String templateId, int templateVersion, JobQueue queue) {}
record JobFilter(Long runId, JobKind kind, BatchState state) {}
record AuditFilter(String actor, String action, LocalDate from, LocalDate to) {}   // from ≤ to
```

`Pageable` to własny rekord, nie typ Spring Data, żeby porty nie zależały od warstwy danych. Sortowanie dozwolone: próbki `createdAt`, `id`, `tokenCount`; audyt `at`. `NewSample.toString()` i `SampleDetail.toString()` pomijają tekst próbki (ADR-0006). `StartRun.queue` używa istniejącego `JobQueue` (porty AWS) zamiast nowego wyliczenia.

## Rekordy widoków

```java
// labelPl: etykieta cechy ze słownika FE-08 wybieranego wg feature_schema_version
record ChampionCard(String version, OffsetDateTime promotedAt, double rocAuc, double fprAtAiMin, Double aiMin,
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
record Rejection(RejectionReason reason, String comment, String by, OffsetDateTime at) {}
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
record PromotionStatusView(long id, PromotionKind kind, String fromVersion, String toVersion, PromotionStatus status,
                           boolean terminal, Integer lambdaVersion, Optional<String> error, OffsetDateTime startedAt,
                           Optional<OffsetDateTime> finishedAt) {}
        // wiersz ml.model_promotion; fromVersion null tylko dla IMPORT; lambdaVersion null, dopóki release-client jej nie zwróci

record DriftWeek(LocalDate weekStart, String modelVersion, long requests, double oodRate, List<Long> histogram10,
                 List<FeatureCount> topOodFeatures) {}
record FeatureCount(String feature, String labelPl, long count) {}
record LlmCatalogEntry(long id, String family, String version, String quantization, long sizeBytes, String sha256,
                       String license, String hfRevision, boolean active, long samplesGenerated) {}
record AuditEntry(OffsetDateTime at, String actor, String action, String target, String details) {}

// wyniki zdefiniowane w P03
record ModelDetail(ModelRow model, Optional<EvaluationReport> evaluation, boolean promotable, boolean rollbackTarget) {}
        // promotable tylko dla CHALLENGER z raportem promotable = true; rollbackTarget tylko dla ARCHIVED
record ImportReport(String filename, int records, List<Long> createdIds, List<ImportIssue> issues) {}
record ImportIssue(int record, String field, String code, Long existingSampleId) {}   // records = przyjęte + odrzucone; field = null, gdy rekord nie jest obiektem JSON
record BulkResult(List<Long> succeeded, List<Failure> failed) {}
record Failure(long id, String code) {}                                  // np. NOT_PENDING, NOT_FOUND
```

Uwagi do implementacji:

- `AlertItem.href` i `ValidationException.Violation.href` to bezwzględne ścieżki panelu z prefiksem `/admin` (np. `/admin/runs/3/jobs`, `/admin/samples/4`) albo `null`. Widok przeglądu (P05) robi link tylko ze ścieżki `/admin…` bez `//`, schematu i odwrotnego ukośnika; każdy inny adres zostaje tekstem (obrona przed `javascript:` i linkiem na inny host).
- **Wersja modelu** (`ModelRow.version`, `ChampionCard.version`, `EvaluationReport.*Version`, argumenty `ModelPort`) ma format rejestru `^v[1-9][0-9]*(\.[1-9][0-9]*)?$` (CHECK w `ml.model_registry`, schemat R02), np. `v2`, `v1.1`. Widok pokazuje ją bez zmian (nie dokleja `v`), a `confirmVersion` porównuje dokładnie ten napis (decyzja z 16.12).
- `ChampionCard.aiMin` może być `null` (decyzja z 16.12) — widok pokazuje kreskę „—”. Pozostałe metryki karty są wymagane.
- **Kody alertów przeglądu** (`AlertItem.code`): `NO_CHAMPION`, `CHAMPION_REPORT_MISSING`, `PENDING_SAMPLES`, `AWAITING_DECISION`, `FAILED_CHUNKS`, `RUNNABLE_TOO_LONG`, `ALIAS_MISMATCH` (atrapy P03 i adapter R03 #89). Tytuł alertu pochodzi z katalogu komunikatów (`alert.code.<KOD>`), `message` z portu jest opisem pod tytułem. Kod spoza listy nie psuje widoku: neutralny tytuł „Alert bez opisu w panelu”, surowy kod w `<code>` i opis z portu.
- `DriftWeek` i `FeatureCount` zostają w typach (karta przeglądu), ale monitoring driftu jest poza prototypem (U-17): atrapa i realizacja zwracają `Optional.empty()`.
- `histogram10` to `List<Long>` (liczności, jak `integer[10]` w `ml.drift_week`), dokładnie 10 przedziałów — decyzja P03; `double[]` nie miało semantyki wartości.
- Rekordy z kolekcjami kopiują je w konstruktorze kompaktowym (`List.copyOf`, `Map.copyOf`), żeby były niezmienne. Pola `Optional` nigdy nie są `null`.
- `RunStatusView.terminal` i `PromotionStatusView.terminal` muszą się zgadzać z `RunStatus.terminal()` / `PromotionStatus.terminal()` — konstruktor odrzuca niespójny rekord.
- `PromotionStatusView` powtarza ograniczenia `ml.model_promotion` (schemat R02): `finishedAt` obecne dokładnie w stanie końcowym i nie wcześniej niż `startedAt`, `FAILED` ma `error`, `IMPORT` nie ma `fromVersion`, `fromVersion ≠ toVersion`, `lambdaVersion > 0`.
- **Postęp procedury wydania (P06):** release-client (`InferenceReleasePort`) zwraca wynik albo wyjątek dopiero po całej procedurze, więc panel nie zna bieżącego kroku. Widok pokazuje nieokreśloną linię oczekiwania, czas od `startedAt` i statyczny opis etapów z ADR-0023 pkt 4 (utworzenie wersji → test dymny → przełączenie aliasu) **bez wskazywania bieżącego** — zasada „uczciwego ruchu” (`system-projektowy.md`). Po `FAILED` widok pokazuje `error` (komunikat mówi, gdzie procedura stanęła) i „champion bez zmian”.
- Reguły ArchUnit (`ArchitectureTest`): `view` zależy tylko od JDK; `port` bez Spring Web, JPA, Spring Data, Hibernate i AWS SDK; `web` bez encji, repozytoriów i `detector.admin.aws`; atrapy (`fake`) zna tylko profil `fake`.

## Wyliczenia (z poprawkami FE-12 rozdz. 9)

| Wyliczenie | Wartości |
| --- | --- |
| `RunStatus` | `QUEUED`, `VALIDATING`, `GENERATING`, `EXTRACTING`, `TRAINING`, `EVALUATING`, `AWAITING_DECISION`, `PROMOTING`; końcowe: `PROMOTED`, `REJECTED`, `FAILED`, `CANCELLED` (potwierdzić z kontraktami pipeline R01) |
| `BatchState` | `SUBMITTED`, `PENDING`, `RUNNABLE`, `STARTING`, `RUNNING`, `SUCCEEDED`, `FAILED` |
| `SampleStatus` | `PENDING`, `VALIDATED`, `REJECTED` (bez `USED_IN_TRAINING` — schemat bazy cz. 2/3) |
| `SampleType` | `HUMAN`, `AI` (`core.sample.label`) |
| `CheckCode` | `TOKEN_RANGE`, `LANGUAGE_PL`, `ENCODING`, `EXACT_DUPLICATE`, `TEST_SET_DUPLICATE`, `LICENSE_DECLARED`, `MANUAL_REVIEW` (schemat R02, `core.sample_check`) |
| `CheckStatus` | `PASSED`, `FAILED`, `WARNING`, `PENDING` |
| `CheckSource` | `AUTO`, `MANUAL` |
| `PromotionStatus` | `RUNNING`; końcowe: `DONE`, `FAILED` (`ml.model_promotion.status`, schemat R02) |
| `PromotionKind` | `PROMOTE`, `ROLLBACK`, `IMPORT` (`ml.model_promotion.kind`, schemat R02) |
| `ModelStatus` | `CHAMPION`, `CHALLENGER`, `ARCHIVED`, `REJECTED` |
| `JobKind` | `VALIDATE`, `GENERATE`, `EXTRACT`, `TRAIN`, `EVALUATE` |
| `StepCode` | `VALIDATE`, `GENERATE`, `EXTRACT`, `TRAIN`, `EVALUATE`, `DECIDE` |
| `StepState` | `DONE`, `RUNNING`, `FAILED`, `PENDING`, `SKIPPED` |
| `Severity` | `INFO`, `WARNING`, `ERROR` |
| `SliceType` | `DOMAIN`, `GENERATOR` |
| `RejectionReason` | `DUPLICATE`, `NOT_POLISH`, `LOOKS_AI`, `LOW_QUALITY`, `LICENSE`, `TOKEN_RANGE`, `ENCODING`, `OTHER` (schemat R02, `core.sample.rejection_reason`; `OTHER` wymaga komentarza) |

Etykiety polskie wyliczeń są w katalogu komunikatów, nie w typach. Wartości wyliczeń w bazie są małymi literami (`human`, `pending`…) — mapowanie należy do realizacji portów (R03, P09).

## Polling z wersją stanu

Metody z `sinceVersion` zwracają `Optional.empty()`, gdy wersja stanu się nie zmieniła. Kontroler odpowiada wtedy 204; przy zmianie 200 z fragmentem; po stanie końcowym (`terminal = true`) 286, żeby htmx zakończył polling. Interwały: promocja 2 s, uruchomienie 3 s, zadania 5 s, przegląd i kolejka 10 s. Odpowiedzi fragmentów mają `Vary: HX-Request`.

## Zmiany w P03

| Zmiana | Było (FE-12, 1.12) | Jest | Powód |
| --- | --- | --- | --- |
| `CheckCode` | `MIN_TOKENS`, bez `ENCODING` | `TOKEN_RANGE`, `ENCODING` | CHECK w `core.sample_check` (PR #61, R02) — schemat bazy wymusza listę; do potwierdzenia przez R. Rubaszka w review |
| powód odrzucenia próbki | `String reason, String note` | `RejectDecision(RejectionReason, comment)` | zamknięta lista w `core.sample.rejection_reason` (PR #61); komentarz wymagany dla `OTHER` |
| `Rejection.reasonCode` | `String` | `RejectionReason reason` | jw. |
| `DriftWeek.histogram10` | `double[]` | `List<Long>` | liczności `integer[10]` w bazie, semantyka wartości rekordu |
| `NotFoundException` | brak | 404 | `detail(id)` dla nieistniejącego obiektu |
| `ChampionCard.aiMin` | `double` | `Double` (może być `null`) | decyzja z 16.12: raport championa bez progu kategorii nie blokuje karty; widok pokazuje „—” |
| format wersji modelu | atrapy `"1"`, `"2"`, widok doklejał `v` | `v1`, `v2` (format rejestru) | CHECK `ml.model_registry.model_version` (R02), decyzja z 16.12 |
| `PromotionStep` → `PromotionStatus` + `PromotionKind` | `PromotionStep` (`CREATING_VERSION`, `SMOKE_TEST`, `SWITCHING_ALIAS`, `DONE`, `FAILED`) | `PromotionStatus` (`RUNNING`, `DONE`, `FAILED`), `PromotionKind`; `PromotionStatusView` z `kind`, `startedAt`, `finishedAt` | review M. Deszcza w PR #61 (05.12): release-client nie raportuje kroków pośrednich, kolumna `step` usunięta ze schematu R02; decyzja D1 z 14.12. Prośba o kolumnę `step` wycofana. Kroki ADR-0023 pkt 4 zostają opisem procedury, nie stanem w panelu |
