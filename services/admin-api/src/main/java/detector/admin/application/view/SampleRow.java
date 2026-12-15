package detector.admin.application.view;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;

/**
 * Wiersz kolejki próbek (A3). Bez tekstu próbki — tekst jest tylko w {@link SampleDetail}.
 *
 * @param tokenCount      liczba tokenów albo {@code null} przed policzeniem
 * @param tokenCountExact {@code true} dopiero po etapie VALIDATE (wcześniej szacunek)
 */
public record SampleRow(long id, SampleType type, SampleStatus status, List<CheckResult> checks, String domain,
                        String license, Integer tokenCount, boolean tokenCountExact, OffsetDateTime createdAt,
                        String createdBy) {

    public SampleRow {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
        checks = List.copyOf(checks);
    }
}
