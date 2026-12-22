package detector.admin.application.view;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Poprawne egzemplarze rekordów widoków do testów (stałe daty, bez zegara systemowego). */
public final class ViewFixtures {

    public static final OffsetDateTime T0 = OffsetDateTime.of(2026, 12, 14, 9, 0, 0, 0, ZoneOffset.ofHours(1));

    private ViewFixtures() {
    }

    public static CheckResult check(CheckCode code, CheckStatus status) {
        return new CheckResult(code, status, CheckSource.AUTO, null);
    }

    public static SampleRow sampleRow(long id, SampleStatus status) {
        return new SampleRow(id, SampleType.HUMAN, status, List.of(check(CheckCode.LANGUAGE_PL, CheckStatus.PASSED)),
                "publicystyka", "CC-BY-4.0", 312, false, T0, "admin");
    }

    public static AuditEntry audit(String action) {
        return new AuditEntry(T0, "admin", action, "sample:1", null);
    }

    public static DriftWeek driftWeek() {
        return new DriftWeek(LocalDate.of(2026, 12, 7), "2", 1200, 0.04,
                List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L), List.of(new FeatureCount("ttr", "Bogactwo słownictwa", 7)));
    }

    public static EvaluationReport report(boolean promotable) {
        var gate = new GateResult("G1", "ROC-AUC nie gorsze", "Δ ≥ −0,005", 0.91, 0.93, 0.02, 0.01, 0.03,
                promotable, true, null);
        var bins = List.of(new CalibrationBin(0, 0.5, 0.2, 0.25, 50), new CalibrationBin(0.5, 1, 0.8, 0.75, 50));
        var dataset = new DatasetSummary(1000, 500, 500, List.of(new GeneratorShare("bielik-11b", 1.0)),
                "test-v1", 400, "s3://example-bucket/datasets/3/manifest.json");
        return new EvaluationReport("1", "2", "test-v1", 400, List.of(gate), promotable,
                List.of(new MetricComparison("roc_auc", 0.91, 0.93, 0.02, 0.01, 0.03)),
                List.of(new SliceComparison(SliceType.DOMAIN, "publicystyka", 120, 0.9, 0.92, 0.02, true)),
                new Calibration(bins, bins, 0.03, 0.02),
                List.of(new ConfusionMatrix("2", 0.5, 180, 20, 15, 185)),
                List.of(new GlobalImportance("ttr", "Bogactwo słownictwa", 0.12, 0.15, 2, 1)), dataset);
    }

    public static ModelRow model(String version, ModelStatus status) {
        return new ModelRow(version, status, T0, null, null, 0.93, 0.04, "1", "pl_core_news_md-3.8.0", 7L);
    }

    public static OverviewView overview(long version) {
        var champion = new ChampionCard("1", T0, 0.91, 0.05, 0.5, "test-v1", "1", "pl_core_news_md-3.8.0");
        var run = new ActiveRunSummary(7, RunStatus.GENERATING, "Generacja", 2, 5, "spot", T0);
        return new OverviewView(version, Optional.of(champion), new SamplesProgress(120, 100, 4), Optional.of(run),
                Optional.of(driftWeek()), Optional.empty(),
                List.of(new AlertItem(Severity.WARNING, "SPOT_CAPACITY", "Brak pojemności Spot", T0, "/runs/7")),
                List.of(audit("SAMPLE_APPROVED")));
    }

    public static RunStatusView run(long version, RunStatus status) {
        var step = new RunStep(StepCode.GENERATE, "Generacja", StepState.RUNNING, T0, null, 2, 5);
        return new RunStatusView(7, version, status, status.terminal(), List.of(step), "bielik-11b", "rewrite",
                "3", "spot", T0, "admin", Optional.empty());
    }

    public static Map<String, Object> params() {
        return Map.of("temperature", 0.7, "seed", 42);
    }
}
