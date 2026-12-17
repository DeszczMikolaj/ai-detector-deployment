package detector.admin.application.view;

import java.time.OffsetDateTime;
import java.util.Objects;

/** Skrót trwającego uruchomienia na przeglądzie; {@code done}/{@code total} — postęp bieżącego kroku albo {@code null}. */
public record ActiveRunSummary(long runId, RunStatus status, String stepLabel, Integer done, Integer total,
                               String queue, OffsetDateTime startedAt) {

    public ActiveRunSummary {
        Objects.requireNonNull(status, "status");
    }
}
