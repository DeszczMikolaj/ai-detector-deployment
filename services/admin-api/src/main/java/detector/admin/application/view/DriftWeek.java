package detector.admin.application.view;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Tydzień ruchu produkcyjnego (karta przeglądu). Monitoring driftu jest poza prototypem (U-17): atrapa i realizacja
 * zwracają {@code Optional.empty()}.
 *
 * @param histogram10 liczności ocen w 10 przedziałach [0; 0,1) … [0,9; 1] ({@code ml.drift_week.prediction_histogram})
 */
public record DriftWeek(LocalDate weekStart, String modelVersion, long requests, double oodRate,
                        List<Long> histogram10, List<FeatureCount> topOodFeatures) {

    public static final int BINS = 10;

    public DriftWeek {
        Objects.requireNonNull(weekStart, "weekStart");
        histogram10 = List.copyOf(histogram10);
        topOodFeatures = List.copyOf(topOodFeatures);
        if (histogram10.size() != BINS) {
            throw new IllegalArgumentException("histogram10 musi mieć " + BINS + " przedziałów");
        }
    }
}
