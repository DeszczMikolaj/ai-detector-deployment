package detector.admin.persistence.obs;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.time.LocalDate;

/** Klucz złożony: wersja modelu i poniedziałek tygodnia. */
@Embeddable
public record DriftWeeklySummaryId(
        @Column(name = "model_version")
        String modelVersion,
        @Column(name = "week_start")
        LocalDate weekStart) implements Serializable {
}
