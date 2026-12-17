package detector.admin.application.view;

import java.time.OffsetDateTime;
import java.util.Objects;

/** Krok uruchomienia; {@code label} — etykieta gotowa do wyświetlenia, postęp {@code null}, gdy nie dotyczy. */
public record RunStep(StepCode code, String label, StepState state, OffsetDateTime startedAt,
                      OffsetDateTime finishedAt, Integer progressDone, Integer progressTotal) {

    public RunStep {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(state, "state");
    }
}
