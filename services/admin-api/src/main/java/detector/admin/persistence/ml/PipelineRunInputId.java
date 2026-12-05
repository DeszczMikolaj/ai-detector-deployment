package detector.admin.persistence.ml;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;

/** Klucz złożony: uruchomienie i próbka wejścia. */
@Embeddable
public record PipelineRunInputId(
        @Column(name = "run_id")
        Long runId,
        @Column(name = "sample_id")
        Long sampleId) implements Serializable {
}
