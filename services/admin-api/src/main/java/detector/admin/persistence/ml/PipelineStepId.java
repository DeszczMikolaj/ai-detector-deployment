package detector.admin.persistence.ml;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.io.Serializable;

/** Klucz złożony: uruchomienie i etap. */
@Embeddable
public record PipelineStepId(
        @Column(name = "run_id")
        Long runId,
        @Enumerated(EnumType.STRING)
        @Column(name = "step_code")
        StepCode stepCode) implements Serializable {
}
