package detector.admin.application.view;

/** Porównanie jednej metryki championa i challengera. */
public record MetricComparison(String metric, double champion, double challenger, double delta, Double ciLow,
                               Double ciHigh) {
}
