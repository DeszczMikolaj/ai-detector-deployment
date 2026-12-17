package detector.admin.application.view;

import java.time.OffsetDateTime;
import java.util.Objects;

/** Wiersz rejestru modeli (A9); metryki {@code null}, gdy model nie ma raportu ewaluacji. */
public record ModelRow(String version, ModelStatus status, OffsetDateTime createdAt, OffsetDateTime championFrom,
                       OffsetDateTime championTo, Double rocAuc, Double fprAtAiMin, String featureSchemaVersion,
                       String spacyModel, Long runId) {

    public ModelRow {
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(status, "status");
    }
}
