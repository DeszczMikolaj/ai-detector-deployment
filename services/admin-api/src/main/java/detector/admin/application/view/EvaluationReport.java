package detector.admin.application.view;

import java.util.List;
import java.util.Objects;

/**
 * Raport champion vs challenger (A10, ADR-0012). Wartości liczy pipeline (G1–G6); panel ich nie przelicza i nie
 * zna progów — {@code promotable} i {@link GateResult#passed()} przychodzą gotowe.
 */
public record EvaluationReport(String championVersion, String challengerVersion, String testSet, int testSetSize,
                               List<GateResult> gates, boolean promotable, List<MetricComparison> metrics,
                               List<SliceComparison> slices, Calibration calibration, List<ConfusionMatrix> confusion,
                               List<GlobalImportance> importance, DatasetSummary dataset) {

    public EvaluationReport {
        Objects.requireNonNull(challengerVersion, "challengerVersion");
        Objects.requireNonNull(calibration, "calibration");
        Objects.requireNonNull(dataset, "dataset");
        gates = List.copyOf(gates);
        metrics = List.copyOf(metrics);
        slices = List.copyOf(slices);
        confusion = List.copyOf(confusion);
        importance = List.copyOf(importance);
    }
}
